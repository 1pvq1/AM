package com.example.androidmaiden.domain.character

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private const val PERFORM_ACTION = "perform_character_action"
internal const val MAX_CHARACTER_ARGUMENT_LENGTH = 16_384

@Serializable
enum class CharacterIntent(val tag: ActionTag) {
    @SerialName("wave") WAVE(ActionTag.WAVE),
    @SerialName("greet") GREET(ActionTag.GREETING),
    @SerialName("bow") BOW(ActionTag.BOW),
    @SerialName("react") REACT(ActionTag.REACTION)
}

@Serializable
sealed interface CharacterTool {
    @Serializable
    @SerialName(PERFORM_ACTION)
    data class PerformCharacterAction(
        val intent: CharacterIntent,
        val emotionTag: EmotionTag,
        val intensity: Float
    ) : CharacterTool
}

data class CharacterToolCall(val id: String, val name: String, val arguments: String)

@Serializable
enum class CharacterToolStatus {
    @SerialName("accepted") ACCEPTED,
    @SerialName("busy") BUSY,
    @SerialName("unsupported") UNSUPPORTED,
    @SerialName("invalid") INVALID,
    @SerialName("inactive") INACTIVE,
    @SerialName("turn_limit") TURN_LIMIT
}

@Serializable
data class CharacterToolResult(val status: CharacterToolStatus)

object CharacterAgentTools {
    fun supportedIntents(actions: List<BoundAction>): Set<CharacterIntent> =
        CharacterIntent.entries.filterTo(linkedSetOf()) { intent -> actions.any { intent.tag in it.variant.tags } }

    fun parameters(intents: Set<CharacterIntent>): JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("intent") {
                put("type", "string")
                putJsonArray("enum") { intents.forEach { add(Json.encodeToJsonElement(CharacterIntent.serializer(), it)) } }
            }
            putJsonObject("emotionTag") {
                put("type", "string")
                putJsonArray("enum") { EmotionTag.entries.forEach { add(Json.encodeToJsonElement(EmotionTag.serializer(), it)) } }
            }
            putJsonObject("intensity") {
                put("type", "number")
                put("minimum", 0)
                put("maximum", 1)
            }
        }
        putJsonArray("required") {
            listOf("intent", "emotionTag", "intensity").forEach { add(JsonPrimitive(it)) }
        }
        put("additionalProperties", false)
    }

    internal fun definition(intents: Set<CharacterIntent>): JsonObject = buildJsonObject {
        put("type", "function")
        putJsonObject("function") {
            put("name", PERFORM_ACTION)
            put("description", "Request a short visual reaction from the current character when relevant to the conversation.")
            put("parameters", parameters(intents))
        }
    }

    internal fun decode(call: CharacterToolCall): CharacterTool.PerformCharacterAction? {
        if (call.name != PERFORM_ACTION || call.arguments.length > MAX_CHARACTER_ARGUMENT_LENGTH) return null
        return try {
            val args = Json.parseToJsonElement(call.arguments).jsonObject
            val intensity = args["intensity"] as? JsonPrimitive
            if (args.keys != setOf("intent", "emotionTag", "intensity") || intensity == null || intensity.isString) return null
            val tool = Json.decodeFromJsonElement(
                CharacterTool.serializer(),
                JsonObject(args + ("type" to JsonPrimitive(call.name)))
            ) as? CharacterTool.PerformCharacterAction
            tool?.takeIf { it.intensity.isFinite() && it.intensity in 0f..1f }
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}

/** One scoped dispatcher per reply. It has access only to the visible character controller. */
class CharacterToolSession(
    val offeredIntents: Set<CharacterIntent>,
    private val controller: CharacterCanvasController,
    private val activeBackend: () -> CharacterBackend?
) {
    private val lock = Mutex()
    private val results = mutableMapOf<String, CharacterToolResult>()
    private var accepted = false

    suspend fun dispatch(call: CharacterToolCall): CharacterToolResult = lock.withLock {
        results[call.id]?.let { return it }
        val outcome = when {
            call.id.isBlank() -> CharacterToolStatus.INVALID
            call.name != PERFORM_ACTION -> CharacterToolStatus.UNSUPPORTED
            else -> CharacterAgentTools.decode(call)?.let { resolve(it) } ?: CharacterToolStatus.INVALID
        }
        CharacterToolResult(outcome).also { results[call.id] = it }
    }

    internal suspend fun dispatchCue(intent: CharacterIntent): CharacterToolResult = lock.withLock {
        val emotion = if (intent == CharacterIntent.GREET || intent == CharacterIntent.WAVE) EmotionTag.WARM
            else EmotionTag.NEUTRAL
        CharacterToolResult(resolve(CharacterTool.PerformCharacterAction(intent, emotion, 1f)))
    }

    private suspend fun resolve(tool: CharacterTool.PerformCharacterAction): CharacterToolStatus {
        val backend = activeBackend() ?: return CharacterToolStatus.INACTIVE
        if (tool.intent !in offeredIntents) return CharacterToolStatus.UNSUPPORTED
        if (accepted) return CharacterToolStatus.TURN_LIMIT
        val outcome = when (controller.submit(CharacterInput.Agent(backend, tool.intent.tag, tool.emotionTag, tool.intensity))) {
            CharacterInputResult.ACCEPTED -> CharacterToolStatus.ACCEPTED
            CharacterInputResult.BUSY -> CharacterToolStatus.BUSY
            CharacterInputResult.UNSUPPORTED -> CharacterToolStatus.UNSUPPORTED
            CharacterInputResult.INVALID -> CharacterToolStatus.INVALID
            CharacterInputResult.INACTIVE -> CharacterToolStatus.INACTIVE
        }
        if (outcome == CharacterToolStatus.ACCEPTED) accepted = true
        return outcome
    }
}
