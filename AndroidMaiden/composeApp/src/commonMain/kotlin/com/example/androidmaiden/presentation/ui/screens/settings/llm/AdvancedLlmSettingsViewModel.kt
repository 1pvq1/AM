package com.example.androidmaiden.presentation.ui.screens.settings.llm

import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import com.example.androidmaiden.data.repository.SettingsRepository
import com.example.androidmaiden.domain.service.ConnectionDiagnostics
import com.example.androidmaiden.domain.service.LlmService
import kotlinx.coroutines.flow.StateFlow

data class AdvancedLlmSettingsUiState(
    val provider: String = "gemini",
    val selected: String? = null,
    val deviceState: DeviceReadiness = DeviceReadiness.Unselected,
    val defaults: Map<String, String> = emptyMap(),
    val checks: Map<String, ProbeState> = emptyMap(),
    val options: Map<String, List<String>> = emptyMap(),
    val localLlmAddress: String = "http://127.0.0.1:1234",
    val localLlmStatus: String = "",
    val localApiKey: String = "",
    val modelRefreshFailed: Boolean = false,
    
    // Online Providers
    val geminiApiKey: String = "",
    val openaiApiKey: String = "",
    val customProviderUrl: String = "",
    val customProviderApiKey: String = "",
    
    // General Network Check
    val onlineCheckUrl: String = "https://www.google.com",
    val probes: Map<NetworkProbe, ProbeState> = emptyMap(),

    // Model Management
    val discoveredModels: List<com.example.androidmaiden.data.network.ModelConfig> = emptyList(),
    val isFetchingModels: Boolean = false
) {
    fun probe(target: NetworkProbe) = probes[target] ?: ProbeState.Idle
    val isCheckingLocalLlm get() = probe(NetworkProbe.LOCAL) == ProbeState.Checking
    val isCheckingOnline get() = probes.any { (target, state) -> target != NetworkProbe.LOCAL && state == ProbeState.Checking }
}

@Composable
expect fun rememberAdvancedLlmSettingsViewModel(): AdvancedLlmSettingsViewModel

expect class AdvancedLlmSettingsViewModel(
    settingsRepository: SettingsRepository,
    llmService: LlmService,
    diagnostics: ConnectionDiagnostics
) : ViewModel {
    val uiState: StateFlow<AdvancedLlmSettingsUiState>

    fun onLocalLlmAddressChange(address: String)
    fun onLocalApiKeyChange(key: String)
    fun checkProvider(id: String)
    fun chooseModel(id: String, model: String)
    fun checkLocalLlmConnection()

    fun onGeminiApiKeyChange(key: String)
    fun onOpenAiApiKeyChange(key: String)
    fun onCustomProviderUrlChange(url: String)
    fun onCustomProviderApiKeyChange(key: String)

    fun onOnlineCheckUrlChange(url: String)
    fun checkOnlineConnection()
    fun checkPreset(target: NetworkProbe?)

    fun fetchAvailableModels()
    fun toggleModelEnabled(modelId: String)
    fun updateModelOrder(fromIndex: Int, toIndex: Int)
}
