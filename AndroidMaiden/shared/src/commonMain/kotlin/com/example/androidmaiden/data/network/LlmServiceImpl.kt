package com.example.androidmaiden.data.network

import io.ktor.client.*
import kotlinx.coroutines.flow.*
import com.example.androidmaiden.data.repository.SettingsRepository
import com.example.androidmaiden.domain.character.CharacterToolSession
import com.example.androidmaiden.domain.model.ChatMessage
import com.example.androidmaiden.domain.repository.LocalModelRepository
import com.example.androidmaiden.domain.service.*

/**
 * Core implementation of LlmService.
 * Supports cloud LLM providers (Gemini, OpenAI) as well as on-device local models.
 */
class LlmServiceImpl(
    internal val client: HttpClient,
    private val settingsRepository: SettingsRepository,
    private val hostResolver: HostResolver,
    private val onDeviceInferenceEngine: OnDeviceInferenceEngine? = null,
    private val localModelRepository: LocalModelRepository? = null
) : LlmService {

    override fun generateContentStream(prompt: String, history: List<ChatMessage>): Flow<String> = flow {
        val providerId = settingsRepository.selectedProviderId.first()
        val address = settingsRepository.localLlmAddress.first()
        val modelId = settingsRepository.selectedModel.first() ?: "local-model"
        
        val apiKey = when (providerId) {
            "gemini" -> settingsRepository.geminiApiKey.first()
            "openai" -> settingsRepository.openaiApiKey.first()
            "custom" -> settingsRepository.customProviderApiKey.first()
            else -> ""
        }

        when (providerId) {
            "on_device", "local_file" -> {
                val engine = checkNotNull(onDeviceInferenceEngine) { "On-device inference is unavailable." }
                val repository = checkNotNull(localModelRepository) { "Local model storage is unavailable." }
                if (repository.activeModel.first() == null) repository.discoverLocalModels()
                val model = checkNotNull(repository.activeModel.first()) {
                    "Select a readable model in Advanced LLM Settings and rescan if it moved."
                }
                emitAll(engine.generateResponseStream(model, prompt, history))
            }
            "local" -> {
                val resolvedAddress = hostResolver.resolve(address)
                val localKey = settingsRepository.localApiKey.first()
                emitAll(generateOpenAiStream(prompt, history, resolvedAddress, modelId, localKey))
            }
            else -> {
                emitAll(generateGeminiStream(prompt, history, apiKey))
            }
        }
    }

    override fun generateTurn(
        prompt: String,
        history: List<ChatMessage>,
        tools: CharacterToolSession
    ): Flow<LlmTurnEvent> = flow {
        if (settingsRepository.selectedProviderId.first() != "local" || tools.offeredIntents.isEmpty()) {
            emitAll(generateContentStream(prompt, history).map { LlmTurnEvent.TextDelta(it) })
        } else {
            val address = hostResolver.resolve(settingsRepository.localLlmAddress.first())
            val model = settingsRepository.selectedModel.first() ?: "local-model"
            val key = settingsRepository.localApiKey.first()
            emitAll(streamOpenAiTurn(prompt, history, address, model, key, tools))
        }
    }

    override fun supportsChatProvider(providerId: String): Boolean = when (providerId) {
        "local" -> true
        "on_device", "local_file" -> onDeviceInferenceEngine?.providesModelResponses == true
        else -> false
    }

    override fun supportsAvatarActions(providerId: String): Boolean = when (providerId) {
        "local" -> true
        "on_device", "local_file" -> supportsChatProvider(providerId) && onDeviceInferenceEngine?.supportsTurnInstructions == true
        else -> false
    }

    override fun streamTurn(request: LlmTurnRequest): Flow<LlmTurnEvent> = flow {
        val provider = request.providerId ?: settingsRepository.selectedProviderId.first()
        val modelId = request.modelId ?: settingsRepository.selectedModel.first() ?: "local-model"
        when (provider) {
            "local" -> {
                val endpoint = settingsRepository.localLlmAddress.first()
                check(request.confirmedAddress == null || request.confirmedAddress == endpoint) {
                    "Server changed. Review the attachment again."
                }
                val address = hostResolver.resolve(endpoint)
                val key = settingsRepository.localApiKey.first()
                val media = request.parts + request.history.flatMap { it.parts }
                require(media.none { it is ChatContentPart.Audio }) { "Audio is unavailable for this provider." }
                if (request.image != null || request.historyImages.isNotEmpty() || media.any { it is ChatContentPart.Image }) {
                    check(getLmStudioCapabilities(address, key, modelId).supportsImages) {
                        "Select a model that supports images or start a new context."
                    }
                }
                val guard = GenerationGuard()
                streamOpenAiTurn(
                    request.prompt, request.history, address, modelId, key, request.tools,
                    strict = true, usage = request.reportUsage, image = request.image, historyImages = request.historyImages,
                    maxReplyTokens = request.maxReplyTokens, parts = request.parts
                ).collect { event ->
                    if (event is LlmTurnEvent.TextDelta) guard.accept(event.text)
                    emit(event)
                }
            }
            "on_device", "local_file" -> {
                check(request.image == null && request.historyImages.isEmpty()) { "The on-device text engine cannot read images." }
                val engine = checkNotNull(onDeviceInferenceEngine) { "On-device inference is unavailable." }
                check(engine.providesModelResponses) { "This platform does not have an on-device chat engine." }
                val repository = checkNotNull(localModelRepository) { "Local model storage is unavailable." }
                val model = if (request.modelId == null) checkNotNull(repository.activeModel.first()) {
                    "Select an available on-device model."
                } else checkNotNull(repository.availableModels.first().find { it.id == request.modelId && it.isAvailable }) {
                    "Selected model is no longer available."
                }
                val tools = request.tools?.takeIf { engine.supportsTurnInstructions && it.offeredIntents.isNotEmpty() }
                val instruction = tools?.let { avatarActionInstruction(it.offeredIntents) }
                val guard = GenerationGuard()
                var terminal: LlmTurnEvent? = null
                val stream = engine.streamEvents(model, request, instruction).filter { event ->
                    check(terminal == null) { "Unexpected output after model completion." }
                    if (event is LlmTurnEvent.TextDelta) guard.accept(event.text)
                    if (event is LlmTurnEvent.Finished || event is LlmTurnEvent.Failed) {
                        terminal = event
                        false
                    } else true
                }
                if (tools == null) {
                    emitAll(stream)
                } else {
                    val cues = AvatarCueStream(tools)
                    stream.collect { chunk ->
                        if (chunk !is LlmTurnEvent.TextDelta) {
                            emit(chunk)
                            return@collect
                        }
                        val visible = cues.accept(chunk.text) { emit(it) }
                        if (visible.isNotEmpty()) emit(LlmTurnEvent.TextDelta(visible))
                    }
                    val tail = cues.finish { emit(it) }
                    if (tail.isNotEmpty()) emit(LlmTurnEvent.TextDelta(tail))
                }
                emit(terminal ?: LlmTurnEvent.Finished())
            }
            else -> error("This provider is unavailable. Select LM Studio or a supported on-device model.")
        }
    }

    override suspend fun audioEvidenceBudget(request: LlmTurnRequest): Int {
        if (request.providerId !in listOf("on_device", "local_file")) return super.audioEvidenceBudget(request)
        val model = localModelRepository?.availableModels?.first()?.find { it.id == request.modelId }
            ?: return super.audioEvidenceBudget(request)
        return onDeviceInferenceEngine?.audioEvidenceBudget(model, request) ?: super.audioEvidenceBudget(request)
    }

    override suspend fun modelCapabilities(modelId: String?): LlmModelCapabilities {
        val provider = settingsRepository.selectedProviderId.first()
        if (modelId == null) return LlmModelCapabilities()
        if (provider == "on_device" || provider == "local_file") {
            val model = localModelRepository?.availableModels?.first()?.find { it.id == modelId }
                ?: return LlmModelCapabilities()
            return onDeviceInferenceEngine?.capabilities(model) ?: LlmModelCapabilities()
        }
        if (provider != "local") return LlmModelCapabilities()
        return getLmStudioCapabilities(
            hostResolver.resolve(settingsRepository.localLlmAddress.first()), settingsRepository.localApiKey.first(), modelId
        )
    }

    override suspend fun validate(): Boolean {
        val providerId = settingsRepository.selectedProviderId.first()
        val address = settingsRepository.localLlmAddress.first()
        
        val apiKey = when (providerId) {
            "gemini" -> settingsRepository.geminiApiKey.first()
            "openai" -> settingsRepository.openaiApiKey.first()
            "custom" -> settingsRepository.customProviderApiKey.first()
            else -> ""
        }
        
        return when (providerId) {
            "on_device", "local_file" -> {
                onDeviceInferenceEngine != null && localModelRepository?.activeModel?.first()?.isAvailable == true
            }
            "local" -> {
                val resolvedAddress = hostResolver.resolve(address)
                val localKey = settingsRepository.localApiKey.first()
                validateOpenAi(resolvedAddress, localKey)
            }
            else -> {
                validateGemini(apiKey)
            }
        }
    }

    override suspend fun getLanModels() = getOpenAiModels(
        hostResolver.resolve(settingsRepository.localLlmAddress.first()), settingsRepository.localApiKey.first()
    )

    override suspend fun getAvailableModels(): List<String> {
        val providerId = settingsRepository.selectedProviderId.first()
        val address = settingsRepository.localLlmAddress.first()
        
        return when (providerId) {
            "on_device", "local_file" -> {
                localModelRepository?.availableModels?.first()?.map { it.name } ?: emptyList()
            }
            "local" -> {
                val resolvedAddress = hostResolver.resolve(address)
                val localKey = settingsRepository.localApiKey.first()
                getOpenAiModels(resolvedAddress, localKey)
            }
            else -> {
                getGeminiModels()
            }
        }
    }
}
