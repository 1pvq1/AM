package com.example.androidmaiden.data.network

import com.example.androidmaiden.domain.character.CharacterAgentTools
import com.example.androidmaiden.domain.character.CharacterToolCall
import com.example.androidmaiden.domain.character.CharacterToolSession
import com.example.androidmaiden.domain.character.MAX_CHARACTER_ARGUMENT_LENGTH
import com.example.androidmaiden.domain.model.ChatMessage
import com.example.androidmaiden.domain.model.ChatImage
import com.example.androidmaiden.domain.model.Sender
import com.example.androidmaiden.domain.service.ChatContentPart
import com.example.androidmaiden.domain.service.LlmTurnEvent
import com.example.androidmaiden.domain.service.LlmUsage
import com.example.androidmaiden.domain.service.LlmModelCapabilities
import io.ktor.client.plugins.timeout
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.utils.io.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.serialization.json.*
import kotlin.io.encoding.Base64

private val json = Json { ignoreUnknownKeys = true }
private const val MAX_TOOL_CALLS = 8
private const val MAX_EVENT_LENGTH = 1_048_576

internal fun LlmServiceImpl.generateOpenAiStream(
    prompt: String,
    history: List<ChatMessage>,
    baseUrl: String,
    modelId: String,
    apiKey: String? = null
): Flow<String> = streamOpenAiTurn(prompt, history, baseUrl, modelId, apiKey)
    .mapNotNull { (it as? LlmTurnEvent.TextDelta)?.text }
    .catch { error ->
        if (error is CancellationException) throw error
        emit(if (error is OpenAiHttpFailure) {
            "Error from local LLM (${error.status.value}): ${error.status.description}"
        } else {
            "Error connecting to local LLM: ${error.message}\nCheck if LM Studio is running and the address is correct."
        })
    }

internal fun LlmServiceImpl.streamOpenAiTurn(
    prompt: String,
    history: List<ChatMessage>,
    baseUrl: String,
    modelId: String,
    apiKey: String?,
    tools: CharacterToolSession? = null,
    strict: Boolean = false,
    usage: Boolean = false,
    image: ChatImage? = null,
    historyImages: Map<Long, ChatImage> = emptyMap(),
    maxReplyTokens: Int? = null,
    parts: List<ChatContentPart> = emptyList()
): Flow<LlmTurnEvent> = channelFlow {
    try {
        val url = "${baseUrl.trimEnd('/')}/chat/completions"
        val messages = history.filter { it.sender != Sender.CONTEXT_BOUNDARY }.map { message ->
            openAiMessage(if (message.sender == Sender.USER) "user" else "assistant", message.message, historyImages[message.id], message.parts)
        } + openAiMessage("user", prompt, image, parts)
        val definitions = tools?.let { listOf(CharacterAgentTools.definition(it.offeredIntents)) }

        suspend fun round(request: OpenAiChatRequest, allowCue: Boolean) = client.preparePost(url) {
            contentType(ContentType.Application.Json)
            if (!apiKey.isNullOrBlank()) bearerAuth(apiKey)
            setBody(json.encodeToString(OpenAiChatRequest.serializer(), request))
        }.execute { response ->
            if (!response.status.isSuccess()) {
                val compatibilityFailure = response.status.value in listOf(400, 422, 501)
                val details = if (request.tools != null && compatibilityFailure) {
                    response.bodyAsText().take(8192)
                } else ""
                throw OpenAiHttpFailure(response.status, rejectsTools(details), compatibilityFailure && request.streamOptions != null)
            }
            val cues = tools?.let { AvatarCueStream(it, allowCue) }
            val result = response.bodyAsChannel().readRound(collectTools = request.tools != null) { delta ->
                val visible = cues?.accept(delta) { send(it) } ?: delta
                if (visible.isNotEmpty()) send(LlmTurnEvent.TextDelta(visible))
                visible
            }
            if (cues == null || strict && !result.complete) result else {
                val tail = cues.finish { send(it) }
                if (tail.isNotEmpty()) send(LlmTurnEvent.TextDelta(tail))
                result.copy(text = result.text + tail)
            }
        }

        suspend fun compatibleRound(messages: List<OpenAiMessage>, allowTools: Boolean): OpenAiRound {
            var request = OpenAiChatRequest(
                modelId, messages, stream = true, tools = definitions.takeIf { allowTools },
                streamOptions = OpenAiStreamOptions(includeUsage = true).takeIf { usage },
                maxTokens = maxReplyTokens
            )
            while (true) {
                try {
                    val instruction = tools?.let {
                        if (allowTools) avatarActionInstruction(it.offeredIntents, nativeTools = request.tools != null)
                        else "Continue the reply in natural language. The avatar action is already handled."
                    }
                    val prompted = if (instruction == null) request else request.copy(
                        messages = listOf(openAiMessage("system", instruction, null)) + messages
                    )
                    return round(prompted, allowCue = allowTools).also {
                        check(!strict || it.complete) { "The model connection closed before the reply finished." }
                    }
                } catch (failure: OpenAiHttpFailure) {
                    request = when {
                        failure.toolsRejected && request.tools != null -> request.copy(tools = null)
                        failure.canRetryWithoutUsage && request.streamOptions != null -> request.copy(streamOptions = null)
                        else -> throw failure
                    }
                }
            }
        }

        val first = compatibleRound(messages, allowTools = true)
        if (tools == null || first.calls.isEmpty()) {
            if (strict) send(LlmTurnEvent.Finished(first.usage, first.outputLimitReached))
            return@channelFlow
        }

        val results = first.calls.map { call ->
            currentCoroutineContext().ensureActive()
            val result = tools.dispatch(CharacterToolCall(call.id, call.function.name, call.function.arguments))
            send(LlmTurnEvent.ToolFinished(call.id, result))
            OpenAiMessage("tool", JsonPrimitive(json.encodeToString(result)), toolCallId = call.id)
        }
        val assistant = OpenAiMessage("assistant", first.text.takeIf(String::isNotEmpty)?.let(::JsonPrimitive), toolCalls = first.calls)
        val last = compatibleRound(messages + assistant + results, allowTools = false)
        if (strict) send(LlmTurnEvent.Finished(last.usage, last.outputLimitReached))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        if (!strict) throw error
        send(LlmTurnEvent.Failed(error.message ?: "The connection to the model failed."))
    }
}

private class OpenAiHttpFailure(
    val status: HttpStatusCode, val toolsRejected: Boolean, val canRetryWithoutUsage: Boolean
) : Exception("Model request failed (HTTP ${status.value}).")

private fun openAiMessage(
    role: String, text: String, image: ChatImage?, parts: List<ChatContentPart> = emptyList()
): OpenAiMessage {
    val ordered = if (parts.isNotEmpty()) parts + ChatContentPart.Text(text)
        else listOfNotNull(ChatContentPart.Text(text), image?.let { ChatContentPart.Image(it) })
    require(ordered.none { it is ChatContentPart.Audio }) { "Audio is unavailable for this provider." }
    val images = ordered.count { it is ChatContentPart.Image }
    require(images <= 1) { "Only one image per message is supported." }
    if (images == 0) return OpenAiMessage(role, JsonPrimitive(
        ordered.joinToString("\n") { (it as ChatContentPart.Text).value }
    ))
    return OpenAiMessage(role, buildJsonArray {
        for (part in ordered) when (part) {
            is ChatContentPart.Text -> if (part.value.isNotBlank()) add(buildJsonObject {
                put("type", "text")
                put("text", part.value)
            })
            is ChatContentPart.Image -> add(buildJsonObject {
                val media = part.value
                put("type", "image_url")
                putJsonObject("image_url") {
                    put("url", "data:${media.mimeType};base64,${Base64.encode(media.bytes)}")
                }
            })
            is ChatContentPart.Audio -> error("Audio is unavailable for this provider.")
        }
    })
}

private fun rejectsTools(details: String): Boolean {
    val error = runCatching { json.parseToJsonElement(details).jsonObject["error"]?.jsonObject }.getOrNull()
    val parameter = error?.get("param")?.let { runCatching { it.jsonPrimitive.content }.getOrNull() }
    if (parameter == "tools") return true
    val text = details.lowercase()
    return (text.contains("tool") || text.contains("function calling")) &&
        listOf("not supported", "unsupported", "does not support", "doesn't support", "unknown field")
            .any(text::contains)
}

private data class OpenAiRound(
    val text: String, val calls: List<OpenAiToolCall>, val complete: Boolean,
    val usage: LlmUsage?, val outputLimitReached: Boolean
)

private suspend fun ByteReadChannel.readRound(
    collectTools: Boolean,
    forwardText: suspend (String) -> String
): OpenAiRound {
    val text = StringBuilder()
    val event = StringBuilder()
    val fragments = mutableMapOf<Int, ToolFragments>()
    var responseCalls: List<OpenAiToolCall>? = null
    var complete = false
    var usage: OpenAiUsage? = null
    var stats: OpenAiStats? = null
    var outputLimitReached = false

    suspend fun readEvent(payload: String) {
        if (payload == "[DONE]") {
            complete = true
            return
        }
        val parsed = runCatching { json.decodeFromString<OpenAiResponse>(payload) }.getOrNull() ?: return
        check(parsed.error == null || parsed.error == JsonNull) { "The model reported an error while streaming." }
        usage = parsed.usage ?: usage
        stats = parsed.stats ?: stats
        val choice = parsed.choices.firstOrNull { it.index == 0 } ?: return
        val delta = choice.delta?.content ?: (choice.message?.content as? JsonPrimitive)?.contentOrNull
        if (choice.finishReason != null || choice.message != null) complete = true
        if (choice.finishReason == "length") outputLimitReached = true
        if (delta != null) {
            val visible = forwardText(delta)
            if (collectTools) text.append(visible)
        }
        if (collectTools) {
            choice.message?.toolCalls?.let { responseCalls = it.take(MAX_TOOL_CALLS) }
            choice.delta?.toolCalls.orEmpty().forEach { call ->
                if (call.index in 0 until MAX_TOOL_CALLS) {
                    fragments.getOrPut(call.index, ::ToolFragments).append(call)
                }
            }
        }
    }

    while (true) {
        val line = readUTF8Line(MAX_EVENT_LENGTH) ?: break
        if (line.isBlank()) {
            if (event.isNotEmpty()) {
                readEvent(event.toString())
                event.clear()
            }
        } else if (line.startsWith("data:")) {
            val data = line.substringAfter(':').trimStart()
            if (event.isNotEmpty() && (event.first() == '{' && event.last() == '}' || data == "[DONE]")) {
                // Some compatible servers send one event per line without an empty separator.
                readEvent(event.toString())
                event.clear()
            }
            require(event.length + data.length < MAX_EVENT_LENGTH) { "LM Studio response event is too large." }
            if (event.isNotEmpty()) event.append('\n')
            event.append(data)
            if (data == "[DONE]") {
                readEvent(event.toString())
                event.clear()
                break
            }
        } else if (event.isEmpty() && line.trimStart().startsWith("{")) {
            // A compatible endpoint may send one ordinary JSON response.
            val body = StringBuilder(line)
            while (true) {
                val next = readUTF8Line(MAX_EVENT_LENGTH) ?: break
                require(body.length + next.length < MAX_EVENT_LENGTH) { "LM Studio response is too large." }
                body.append('\n').append(next)
            }
            readEvent(body.toString())
            break
        }
    }
    if (event.isNotEmpty()) readEvent(event.toString())

    val calls = if (complete && collectTools) {
        (responseCalls ?: fragments.entries.sortedBy { it.key }.mapNotNull { it.value.complete() })
            .filter { it.id.isNotBlank() && it.type == "function" }
            .distinctBy { it.id }
    } else emptyList()
    val metrics = if (usage == null && stats == null) null else LlmUsage(
        promptTokens = usage?.promptTokens,
        completionTokens = usage?.completionTokens,
        cachedTokens = usage?.promptDetails?.cachedTokens,
        inferenceSeconds = stats?.generationSeconds,
        tokensPerSecond = stats?.tokensPerSecond
    )
    return OpenAiRound(text.toString(), calls, complete, metrics, outputLimitReached)
}

private class ToolFragments {
    private val id = StringBuilder()
    private val name = StringBuilder()
    private val arguments = StringBuilder()
    private var tooLong = false

    fun append(delta: OpenAiToolDelta) {
        if (tooLong) return
        delta.id?.takeIf { it != id.toString() }?.let(id::append)
        delta.function?.name?.takeIf { it != name.toString() }?.let(name::append)
        delta.function?.arguments?.let(arguments::append)
        if (arguments.length > MAX_CHARACTER_ARGUMENT_LENGTH || name.length > 128 || id.length > 256) {
            tooLong = true
            arguments.clear()
        }
    }

    fun complete(): OpenAiToolCall? = if (id.length !in 1..256 || name.length !in 1..128) null else {
        OpenAiToolCall(id.toString(), "function", OpenAiFunction(name.toString(), arguments.toString()))
    }
}

/**
 * Validates connection to an OpenAI-compatible host.
 */
internal suspend fun LlmServiceImpl.validateOpenAi(baseUrl: String, apiKey: String? = null): Boolean {
    return try {
        val cleanedBaseUrl = baseUrl.trimEnd('/')
        val response = client.get("$cleanedBaseUrl/models") {
            if (!apiKey.isNullOrBlank()) {
                header("Authorization", "Bearer $apiKey")
            }
        }
        response.status == HttpStatusCode.OK
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }
}

/**
 * Fetches available models from an OpenAI-compatible host.
 */
internal suspend fun LlmServiceImpl.getOpenAiModels(baseUrl: String, apiKey: String? = null): List<String> {
    return try {
        val cleanedBaseUrl = baseUrl.trimEnd('/')
        val response = client.get("$cleanedBaseUrl/models") {
            if (!apiKey.isNullOrBlank()) {
                header("Authorization", "Bearer $apiKey")
            }
        }
        if (response.status == HttpStatusCode.OK) {
            val modelList = json.decodeFromString<OpenAiModelList>(response.bodyAsText())
            modelList.data.map { it.id }
        } else {
            emptyList()
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        emptyList()
    }
}

/** Use the native model list to verify capabilities of the exact selected model. */
internal suspend fun LlmServiceImpl.getLmStudioCapabilities(
    baseUrl: String, apiKey: String?, modelId: String
): LlmModelCapabilities = try {
    val endpoint = Url(baseUrl)
    val url = URLBuilder(endpoint).apply {
        encodedPath = encodedPath.trimEnd('/').removeSuffix("/v1") + "/api/v1/models"
        parameters.clear()
    }.build()
    val response = client.get(url) {
        if (!apiKey.isNullOrBlank()) bearerAuth(apiKey)
        timeout { requestTimeoutMillis = 2_000 }
    }
    val model = if (!response.status.isSuccess()) null else {
        json.parseToJsonElement(response.bodyAsText()).jsonObject["models"]?.jsonArray
            ?.map { it.jsonObject }?.firstOrNull { metadata ->
                metadata["key"]?.jsonPrimitive?.content == modelId ||
                    metadata["variants"]?.jsonArray.orEmpty().any { it.jsonPrimitive.content == modelId } ||
                    metadata["loaded_instances"]?.jsonArray.orEmpty().any {
                        it.jsonObject["id"]?.jsonPrimitive?.content == modelId
                    }
            }
    }
    val instances = model?.get("loaded_instances")?.jsonArray.orEmpty()
    val loaded = instances.firstOrNull { it.jsonObject["id"]?.jsonPrimitive?.content == modelId } ?: instances.singleOrNull()
    LlmModelCapabilities(
        supportsImages = model?.get("capabilities")?.jsonObject?.get("vision")?.jsonPrimitive?.booleanOrNull == true,
        contextLimit = loaded?.jsonObject?.get("config")?.jsonObject?.get("context_length")?.jsonPrimitive?.intOrNull
    )
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    LlmModelCapabilities()
}
