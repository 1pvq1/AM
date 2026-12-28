package com.example.androidmaiden.domain.service

import com.example.androidmaiden.domain.model.ChatMessage
import com.example.androidmaiden.domain.model.LocalAiModel
import kotlinx.coroutines.flow.*

/**
 * Interface representing an on-device LLM inference engine.
 * Abstracts low-level runtime engines (e.g., MediaPipe LLM Inference, TFLite) in platform-neutral domain code.
 */
interface OnDeviceInferenceEngine {
    suspend fun audioEvidenceBudget(model: LocalAiModel, request: LlmTurnRequest): Int = 1200

    suspend fun capabilities(model: LocalAiModel): LlmModelCapabilities {
        val inputs = inputs(model)
        return LlmModelCapabilities(inputs.images > 0, inputs = inputs)
    }

    suspend fun inputs(model: LocalAiModel): ModelInputCapabilities = ModelInputCapabilities()

    /** Request-scoped events. LlmService supplies the terminal outcome. */
    fun streamEvents(model: LocalAiModel, request: LlmTurnRequest, instruction: String?): Flow<LlmTurnEvent> =
        streamContent(model, request, instruction).map { LlmTurnEvent.TextDelta(it) }

    fun streamContent(model: LocalAiModel, request: LlmTurnRequest, instruction: String?): Flow<String> {
        require(request.parts.isEmpty() && request.history.none { it.parts.isNotEmpty() })
        return generateResponseStream(model, request.prompt, request.history, instruction)
    }

    val providesModelResponses: Boolean get() = true
    val supportsTurnInstructions: Boolean get() = false


    /**
     * Initializes the engine with the specified local model.
     *
     * @param model Local model entity containing file path and configuration.
     * @return Result indicating successful initialization or execution failure.
     */
    suspend fun initialize(model: LocalAiModel): Result<Unit>

    /**
     * Sends a prompt and message history to the local model and streams response tokens chunk by chunk.
     *
     * @param prompt User prompt text.
     * @param history Chat message history context.
     * @return Flow emitting generated response string chunks.
     */
    fun generateResponseStream(prompt: String, history: List<ChatMessage> = emptyList()): Flow<String>

    /** Runs a request for the specified model. Stateful runtimes can load and stream atomically. */
    fun generateResponseStream(
        model: LocalAiModel,
        prompt: String,
        history: List<ChatMessage>,
        turnInstruction: String? = null
    ): Flow<String> = flow {
        if (!isReady()) initialize(model).getOrThrow()
        emitAll(generateResponseStream(prompt, history))
    }

    /**
     * Checks if the inference engine is currently initialized and ready to handle prompts.
     *
     * @return True if initialized, false otherwise.
     */
    fun isReady(): Boolean

    /**
     * Releases hardware resources and closes the active model session.
     */
    suspend fun close()
}
