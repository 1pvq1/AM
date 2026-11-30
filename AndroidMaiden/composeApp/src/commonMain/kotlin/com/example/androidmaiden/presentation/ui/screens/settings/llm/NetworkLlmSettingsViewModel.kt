package com.example.androidmaiden.presentation.ui.screens.settings.llm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.androidmaiden.data.network.ModelConfig
import com.example.androidmaiden.data.repository.SettingsRepository
import com.example.androidmaiden.domain.service.ConnectionCheckResult
import com.example.androidmaiden.domain.service.ConnectionCheckResult.FailureKind
import com.example.androidmaiden.domain.service.ConnectionDiagnostics
import com.example.androidmaiden.domain.service.LlmService
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString

class NetworkLlmSettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val llmService: LlmService,
    private val diagnostics: ConnectionDiagnostics
) : ViewModel() {

    private val _uiState = MutableStateFlow(AdvancedLlmSettingsUiState())
    val uiState = _uiState.asStateFlow()

    private val json = Json { ignoreUnknownKeys = true }

    init {
        // Collect all settings from repository
        settingsRepository.localLlmAddress.onEach { v -> _uiState.update { it.copy(localLlmAddress = v) } }.launchIn(viewModelScope)
        settingsRepository.localApiKey.onEach { v -> _uiState.update { it.copy(localApiKey = v) } }.launchIn(viewModelScope)
        settingsRepository.geminiApiKey.onEach { v -> _uiState.update { it.copy(geminiApiKey = v) } }.launchIn(viewModelScope)
        settingsRepository.openaiApiKey.onEach { v -> _uiState.update { it.copy(openaiApiKey = v) } }.launchIn(viewModelScope)
        settingsRepository.customProviderUrl.onEach { v -> _uiState.update { it.copy(customProviderUrl = v) } }.launchIn(viewModelScope)
        settingsRepository.customProviderApiKey.onEach { v -> _uiState.update { it.copy(customProviderApiKey = v) } }.launchIn(viewModelScope)
    }

    fun onLocalLlmAddressChange(address: String) {
        viewModelScope.launch {
            settingsRepository.saveLocalLlmAddress(address)
        }
    }

    fun onLocalApiKeyChange(key: String) {
        viewModelScope.launch {
            settingsRepository.saveLocalApiKey(key)
        }
    }

    fun checkLocalLlmConnection() {
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingLocalLlm = true, localLlmStatus = "", localHelpText = "") }
            try {
                val (address, key) = _uiState.value.let { it.localLlmAddress to it.localApiKey }
                when (val result = diagnostics.checkLocal(address, key)) {
                    is ConnectionCheckResult.Response -> {
                        _uiState.update { it.copy(localLlmStatus = "Successfully connected. Status: ${result.status}") }
                        fetchAvailableModels()
                    }
                    is ConnectionCheckResult.Failure -> {
                        val (status, help) = when (result.kind) {
                            FailureKind.CLEARTEXT_BLOCKED ->
                                "Security Policy Blocked" to "Android blocks cleartext (HTTP) by default for security. Ensure your local server is using HTTPS or check our guide for local networking."
                            FailureKind.CONNECTION_REFUSED ->
                                "Connection Refused" to "Ensure LM Studio is running and 'Server' is active. Also check that your computer's firewall isn't blocking incoming connections on this port."
                            FailureKind.OTHER ->
                                "Connection Failed" to (result.detail ?: "Unknown error occurred while connecting.")
                        }
                        _uiState.update { it.copy(localLlmStatus = status, localHelpText = help) }
                    }
                }
            } finally {
                _uiState.update { it.copy(isCheckingLocalLlm = false) }
            }
        }
    }

    fun fetchAvailableModels() {
        viewModelScope.launch {
            _uiState.update { it.copy(isFetchingModels = true) }
            val providerId = settingsRepository.selectedProviderId.first()
            val rawModels = llmService.getAvailableModels()
            val currentConfigs = _uiState.value.discoveredModels.toMutableList()

            // Merge new models with existing configurations
            val updatedConfigs = rawModels.mapIndexed { index, modelId ->
                currentConfigs.find { it.id == modelId && it.providerId == providerId }
                    ?: ModelConfig(id = modelId, providerId = providerId, order = index)
            }

            saveModelConfigs(updatedConfigs)
            _uiState.update { it.copy(isFetchingModels = false) }
        }
    }

    fun toggleModelEnabled(modelId: String) {
        viewModelScope.launch {
            val providerId = settingsRepository.selectedProviderId.first()
            val updated = _uiState.value.discoveredModels.map {
                if (it.id == modelId && it.providerId == providerId) it.copy(isEnabled = !it.isEnabled) else it
            }
            saveModelConfigs(updated)
        }
    }

    fun updateModelOrder(fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            val list = _uiState.value.discoveredModels.toMutableList()
            if (fromIndex in list.indices && toIndex in list.indices) {
                val item = list.removeAt(fromIndex)
                list.add(toIndex, item)
                // Update order values
                val updated = list.mapIndexed { index, config -> config.copy(order = index) }
                saveModelConfigs(updated)
            }
        }
    }

    private suspend fun saveModelConfigs(configs: List<ModelConfig>) {
        val jsonString = json.encodeToString(configs)
        settingsRepository.saveModelConfigsJson(jsonString)
    }

    fun onGeminiApiKeyChange(key: String) {
        viewModelScope.launch { settingsRepository.saveGeminiApiKey(key) }
    }

    fun onOpenAiApiKeyChange(key: String) {
        viewModelScope.launch { settingsRepository.saveOpenAiApiKey(key) }
    }

    fun onCustomProviderUrlChange(url: String) {
        viewModelScope.launch { settingsRepository.saveCustomProviderUrl(url) }
    }

    fun onCustomProviderApiKeyChange(key: String) {
        viewModelScope.launch { settingsRepository.saveCustomProviderApiKey(key) }
    }

    fun onOnlineCheckUrlChange(url: String) {
        _uiState.update { it.copy(onlineCheckUrl = url) }
    }

    fun checkOnlineConnection() {
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingOnline = true, onlineCheckStatus = "") }
            try {
                val status = when (val result = diagnostics.checkOnline(_uiState.value.onlineCheckUrl)) {
                    is ConnectionCheckResult.Response -> "Online Connection OK. Status: ${result.status}"
                    is ConnectionCheckResult.Failure -> "Online Connection Failed: ${result.detail}"
                }
                _uiState.update { it.copy(onlineCheckStatus = status) }
            } finally {
                _uiState.update { it.copy(isCheckingOnline = false) }
            }
        }
    }
}
