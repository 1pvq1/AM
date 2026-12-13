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
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlin.time.TimeSource
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString

class NetworkLlmSettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val llmService: LlmService,
    private val diagnostics: ConnectionDiagnostics
) : ViewModel() {

    private val _uiState = MutableStateFlow(AdvancedLlmSettingsUiState())
    val uiState = _uiState.asStateFlow()

    private val checks = mutableMapOf<NetworkProbe, Job>()
    private var refresh: Job? = null
    private val json = Json { ignoreUnknownKeys = true }

    init {
        // Collect all settings from repository
        combine(settingsRepository.localLlmAddress, settingsRepository.localApiKey) { address, key ->
            address to key
        }.distinctUntilChanged().onEach { (address, key) ->
            checks.remove(NetworkProbe.LOCAL)?.cancel()
            refresh?.cancel()
            _uiState.update { it.copy(localLlmAddress = address, localApiKey = key,
                localLlmStatus = "", modelRefreshFailed = false, probes = it.probes - NetworkProbe.LOCAL) }
        }.launchIn(viewModelScope)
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

    fun checkLocalLlmConnection() = startCheck(NetworkProbe.LOCAL)

    fun checkOnlineConnection() = startCheck(NetworkProbe.CUSTOM)

    /** Test All only includes public presets. Local credentials stay on the local check. */
    fun checkPreset(target: NetworkProbe?) {
        NetworkProbe.presets.filter { target == null || it == target }.forEach(::startCheck)
    }

    private fun startCheck(target: NetworkProbe) {
        if (checks[target]?.isActive == true) return
        val snapshot = uiState.value
        val local = target == NetworkProbe.LOCAL
        _uiState.update { it.copy(probes = it.probes + (target to ProbeState.Checking),
            localLlmStatus = if (local) "" else it.localLlmStatus,
            modelRefreshFailed = if (local) false else it.modelRefreshFailed) }
        checks[target] = viewModelScope.launch {
            val start = TimeSource.Monotonic.markNow()
            val result = try {
                withTimeoutOrNull(10_000L) {
                    when (target) {
                        NetworkProbe.LOCAL -> diagnostics.checkLocal(snapshot.localLlmAddress, snapshot.localApiKey)
                        NetworkProbe.CUSTOM -> diagnostics.checkOnline(snapshot.onlineCheckUrl)
                        else -> diagnostics.checkOnline("https://${target.host}/")
                    }
                } ?: ConnectionCheckResult.Failure(FailureKind.TIMEOUT, null)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ConnectionCheckResult.Failure(FailureKind.OTHER, null)
            }
            ensureActive()
            val millis = start.elapsedNow().inWholeMilliseconds
            val state = when (result) {
                is ConnectionCheckResult.Response -> result.status.substringBefore(' ').toIntOrNull()
                    ?.let { ProbeState.Http(it, millis) } ?: ProbeState.Failed(FailureKind.OTHER, millis)
                is ConnectionCheckResult.Failure -> ProbeState.Failed(result.kind, millis)
            }
            _uiState.update { it.copy(probes = it.probes + (target to state)) }
            if (local) {
                val success = state is ProbeState.Http && state.success
                _uiState.update { it.copy(localLlmStatus = (result as? ConnectionCheckResult.Response)?.status.orEmpty()) }
                if (success) fetchAvailableModels()
            }
        }
    }

    fun fetchAvailableModels() {
        if (refresh?.isActive == true) return
        refresh = viewModelScope.launch {
            _uiState.update { it.copy(isFetchingModels = true, modelRefreshFailed = false) }
            try {
                val providerId = settingsRepository.selectedProviderId.first()
                val rawModels = llmService.getAvailableModels()
                ensureActive()
                val current = uiState.value.discoveredModels
                val updated = rawModels.mapIndexed { index, id ->
                    current.find { it.id == id && it.providerId == providerId }
                        ?: ModelConfig(id = id, providerId = providerId, order = index)
                }
                saveModelConfigs(updated)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update { it.copy(modelRefreshFailed = true) }
            } finally {
                _uiState.update { it.copy(isFetchingModels = false) }
            }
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
        _uiState.update { it.copy(discoveredModels = configs) }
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
        if (url == uiState.value.onlineCheckUrl) return
        checks.remove(NetworkProbe.CUSTOM)?.cancel()
        _uiState.update { it.copy(onlineCheckUrl = url, probes = it.probes - NetworkProbe.CUSTOM) }
    }
}
