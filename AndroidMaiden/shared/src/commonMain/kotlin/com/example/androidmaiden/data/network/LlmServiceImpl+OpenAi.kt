package com.example.androidmaiden.data.network

import com.example.androidmaiden.domain.character.CharacterAgentTools
import com.example.androidmaiden.domain.character.CharacterToolCall
import com.example.androidmaiden.domain.character.CharacterToolSession
import com.example.androidmaiden.domain.character.MAX_CHARACTER_ARGUMENT_LENGTH
import com.example.androidmaiden.domain.model.ChatMessage
import com.example.androidmaiden.domain.model.Sender
import com.example.androidmaiden.domain.service.LlmTurnEvent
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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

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
    tools: CharacterToolSession? = null
): Flow<LlmTurnEvent> = channelFlow {
    val url = "${baseUrl.trimEnd('/')}/chat/completions"
    val messages = history.map { message ->
        OpenAiMessage(if (message.sender == Sender.USER) "user" else "assistant", message.message)
    } + OpenAiMessage("user", prompt)
    val definitions = tools?.let { listOf(CharacterAgentTools.definition(it.offeredIntents)) }

    suspend fun round(request: OpenAiChatRequest) = client.preparePost(url) {
        contentType(ContentType.Application.Json)
        if (!apiKey.isNullOrBlank()) bearerAuth(apiKey)
        setBody(json.encodeToString(OpenAiChatRequest.serializer(), request))
    }.execute { response ->
        if (!response.status.isSuccess()) {
            val details = if (request.tools != null && response.status.value in listOf(400, 422, 501)) {
                response.bodyAsText().take(8192)
            } else ""
            throw OpenAiHttpFailure(response.status, rejectsTools(details))
        }
        response.bodyAsChannel().readRound(collectTools = request.tools != null) { send(LlmTurnEvent.TextDelta(it)) }
    }

    val first = try {
        round(OpenAiChatRequest(modelId, messages, stream = true, tools = definitions))
    } catch (failure: OpenAiHttpFailure) {
        if (!failure.toolsRejected || definitions == null) throw failure
        round(OpenAiChatRequest(modelId, messages, stream = true))
    }
    if (tools == null || first.calls.isEmpty()) return@channelFlow

    val results = first.calls.map { call ->
        currentCoroutineContext().ensureActive()
        val result = tools.dispatch(CharacterToolCall(call.id, call.function.name, call.function.arguments))
        send(LlmTurnEvent.ToolFinished(call.id, result))
        OpenAiMessage("tool", json.encodeToString(result), toolCallId = call.id)
    }
    val assistant = OpenAiMessage("assistant", first.text.takeIf(String::isNotEmpty), toolCalls = first.calls)
    round(OpenAiChatRequest(modelId, messages + assistant + results, stream = true))
}

private class OpenAiHttpFailure(val status: HttpStatusCode, val toolsRejected: Boolean) : Exception(status.toString())

private fun rejectsTools(details: String): Boolean {
    val error = runCatching { json.parseToJsonElement(details).jsonObject["error"]?.jsonObject }.getOrNull()
    val parameter = error?.get("param")?.let { runCatching { it.jsonPrimitive.content }.getOrNull() }
    if (parameter == "tools") return true
    val text = details.lowercase()
    return (text.contains("tool") || text.contains("function calling")) &&
        listOf("not supported", "unsupported", "does not support", "doesn't support", "unknown field")
            .any(text::contains)
}

private data class OpenAiRound(val text: String, val calls: List<OpenAiToolCall>)

private suspend fun ByteReadChannel.readRound(collectTools: Boolean, emitText: suspend (String) -> Unit): OpenAiRound {
    val text = StringBuilder()
    val event = StringBuilder()
    val fragments = mutableMapOf<Int, ToolFragments>()
    var responseCalls: List<OpenAiToolCall>? = null
    var complete = false

    suspend fun readEvent(payload: String) {
        if (payload == "[DONE]") {
            complete = true
            return
        }
        val parsed = runCatching { json.decodeFromString<OpenAiResponse>(payload) }.getOrNull() ?: return
        val choice = parsed.choices.firstOrNull { it.index == 0 } ?: return
        val delta = choice.delta?.content ?: choice.message?.content
        if (delta != null) {
            if (collectTools) text.append(delta)
            emitText(delta)
        }
        if (collectTools) {
            choice.message?.toolCalls?.let { responseCalls = it.take(MAX_TOOL_CALLS) }
            choice.delta?.toolCalls.orEmpty().forEach { call ->
                if (call.index in 0 until MAX_TOOL_CALLS) {
                    fragments.getOrPut(call.index, ::ToolFragments).append(call)
                }
            }
            if (choice.finishReason == "tool_calls" || choice.finishReason == "stop" || choice.message != null) {
                complete = true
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
    return OpenAiRound(text.toString(), calls)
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
