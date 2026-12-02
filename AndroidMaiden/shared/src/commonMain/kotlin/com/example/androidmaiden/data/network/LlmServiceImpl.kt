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
