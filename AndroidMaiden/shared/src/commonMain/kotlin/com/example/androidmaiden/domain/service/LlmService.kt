package com.example.androidmaiden.domain.service

import com.example.androidmaiden.domain.character.CharacterToolResult
import com.example.androidmaiden.domain.character.CharacterToolSession
import com.example.androidmaiden.domain.model.ChatImage
import com.example.androidmaiden.domain.model.ChatMessage
import com.example.androidmaiden.domain.model.Sender
import com.example.androidmaiden.domain.model.ThinkingPreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

interface LlmService {
    /** Whether the adapter can produce chat replies on this platform. */
    fun supportsChatProvider(providerId: String): Boolean = true

    fun supportsAvatarActions(providerId: String): Boolean = providerId == "local" && supportsChatProvider(providerId)

    fun generateContentStream(prompt: String, history: List<ChatMessage>): Flow<String>

    fun generateTurn(prompt: String, history: List<ChatMessage>, tools: CharacterToolSession): Flow<LlmTurnEvent> =
        generateContentStream(prompt, history).map { LlmTurnEvent.TextDelta(it) }

    fun streamTurn(request: LlmTurnRequest): Flow<LlmTurnEvent> = flow {
        val tools = request.tools
        emitAll(if (tools == null) {
            generateContentStream(request.prompt, request.history).map { LlmTurnEvent.TextDelta(it) }
        } else {
            generateTurn(request.prompt, request.history, tools)
        })
        emit(LlmTurnEvent.Finished())
    }

    /** Conservative evidence budget in characters for combining window observations. */
    suspend fun audioEvidenceBudget(request: LlmTurnRequest): Int = 1200

    suspend fun modelCapabilities(modelId: String?): LlmModelCapabilities = LlmModelCapabilities()

    /** A provider can opt into trimming by counting the exact rendered prompt, including its own framing. */
    suspend fun countPromptTokens(request: LlmTurnRequest): Int? = null

    suspend fun getAvailableModels(): List<String>

    /** Refresh the LAN directory independently of the selected chat provider. */
    suspend fun getLanModels(): List<String> = getAvailableModels()
    suspend fun validate(): Boolean
}

data class LlmModelCapabilities(
    val supportsImages: Boolean = false,
    val contextLimit: Int? = null,
    val inputs: ModelInputCapabilities = ModelInputCapabilities(images = if (supportsImages) 1 else 0),
    val replyLimit: Int? = null,
    val thinking: ThinkingPreference? = null
)

data class LlmTurnRequest(
    val prompt: String,
    val history: List<ChatMessage>,
    val tools: CharacterToolSession? = null,
    val providerId: String? = null,
    val modelId: String? = null,
    val image: ChatImage? = null,
    val historyImages: Map<Long, ChatImage> = emptyMap(),
    val reportUsage: Boolean = false,
    val maxReplyTokens: Int? = null,
    val parts: List<ChatContentPart> = emptyList(),
    val thinkingOverrides: Map<String, ThinkingPreference> = emptyMap(),
    val confirmedModelId: String? = null,
    val confirmedAddress: String? = null
)

data class LlmUsage(
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
    val cachedTokens: Int? = null,
    val inferenceSeconds: Double? = null,
    val tokensPerSecond: Double? = null,
    val contextUsed: Int? = null,
    val capacity: Int? = null,
    val estimatedPrompt: Boolean = false,
    val estimatedCompletion: Boolean = false
)

enum class InferencePhase { LOADING, PROCESSING, THINKING, ASSEMBLING }

sealed interface LlmTurnEvent {
    data class Progress(
        val phase: InferencePhase,
        val modelName: String? = null,
        val contextLimit: Int? = null,
        val replyLimit: Int? = null
    ) : LlmTurnEvent
    data class TextDelta(val text: String) : LlmTurnEvent
    data class ToolFinished(val callId: String, val result: CharacterToolResult) : LlmTurnEvent
    data class Failed(val message: String) : LlmTurnEvent
    data class Finished(val usage: LlmUsage? = null, val outputLimitReached: Boolean = false) : LlmTurnEvent
}

data class LlmContext(val request: LlmTurnRequest, val trimmed: Boolean)

suspend fun LlmService.fitContext(request: LlmTurnRequest, contextLimit: Int?, replyReserve: Int): LlmContext {
    val available = contextLimit?.minus(replyReserve) ?: return LlmContext(request, false)
    var candidate = request
    while (true) {
        val count = countPromptTokens(candidate) ?: return LlmContext(request, false)
        if (count <= available) return LlmContext(candidate.copy(maxReplyTokens = replyReserve), candidate.history.size != request.history.size)
        val nextPrompt = candidate.history.indexOfFirst { it.sender == Sender.USER }
        val remaining = if (nextPrompt == 0) {
            candidate.history.drop(1).dropWhile { it.sender != Sender.USER }
        } else {
            candidate.history.drop(if (nextPrompt == -1) candidate.history.size else nextPrompt)
        }
        require(remaining.size < candidate.history.size) { "This message exceeds the model context limit." }
        val remainingIds = remaining.mapTo(hashSetOf()) { it.id }
        candidate = candidate.copy(history = remaining, historyImages = candidate.historyImages.filterKeys { it in remainingIds })
    }
}
