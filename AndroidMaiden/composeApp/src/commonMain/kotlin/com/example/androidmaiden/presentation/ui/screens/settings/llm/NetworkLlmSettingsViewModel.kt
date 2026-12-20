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

    private val cloudJobs = mutableMapOf<String, Job>()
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
                localLlmStatus = "", discoveredModels = emptyList(), modelRefreshFailed = false, probes = it.probes - NetworkProbe.LOCAL) }
        }.launchIn(viewModelScope)
        settingsRepository.selectedProviderId.onEach { id -> _uiState.update { it.copy(provider = id) } }.launchIn(viewModelScope)
        settingsRepository.selectedModel.onEach { name -> _uiState.update { it.copy(selected = name) } }.launchIn(viewModelScope)
        settingsRepository.providerDefaults.onEach { values -> _uiState.update { it.copy(defaults = values) } }.launchIn(viewModelScope)
        fun bind(id: String, values: Flow<String>, change: AdvancedLlmSettingsUiState.(String) -> AdvancedLlmSettingsUiState) {
            values.distinctUntilChanged().onEach { value ->
                cloudJobs.remove(id)?.cancel()
                _uiState.update { it.change(value).copy(checks = it.checks - id, options = it.options - id) }
            }.launchIn(viewModelScope)
        }
        bind("gemini", settingsRepository.geminiApiKey) { copy(geminiApiKey = it) }
        bind("openai", settingsRepository.openaiApiKey) { copy(openaiApiKey = it) }
        bind("custom", settingsRepository.customProviderUrl) { copy(customProviderUrl = it) }
        bind("custom", settingsRepository.customProviderApiKey) { copy(customProviderApiKey = it) }
    }

    fun chooseModel(id: String, model: String) {
        viewModelScope.launch { settingsRepository.saveProviderDefault(id, model) }
    }

    fun checkProvider(id: String) {
        if (id == "local") return checkLocalLlmConnection()
        val snapshot = uiState.value
        if (cloudJobs[id]?.isActive == true) return
        _uiState.update { it.copy(checks = it.checks + (id to ProbeState.Checking)) }
        cloudJobs[id] = viewModelScope.launch {
            val start = TimeSource.Monotonic.markNow()
            val result = try {
                withTimeoutOrNull(10000L) {
                    diagnostics.checkModels(id, snapshot.customProviderUrl, snapshot.keyFor(id))
                } ?: ConnectionCheckResult.Failure(FailureKind.TIMEOUT, null)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { ConnectionCheckResult.Failure(FailureKind.OTHER, null) }
            ensureActive()
            val ms = start.elapsedNow().inWholeMilliseconds
            val status = when (result) {
                is ConnectionCheckResult.Response -> ProbeState.Http(result.status.substringBefore(' ').toIntOrNull() ?: 0, ms)
                is ConnectionCheckResult.Failure -> ProbeState.Failed(result.kind, ms)
            }
            val models = (result as? ConnectionCheckResult.Response)?.models.orEmpty()
            _uiState.update { it.copy(checks = it.checks + (id to status), options = it.options + (id to models)) }
        }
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
                if (success) {
                    val ids = (result as? ConnectionCheckResult.Response)?.models
                    if (ids == null) fetchAvailableModels() else publishLanModels(ids)
                }
            }
        }
    }

    private suspend fun publishLanModels(ids: List<String>) {
        val existing = settingsRepository.modelConfigsJson.first()?.let { raw ->
            runCatching { json.decodeFromString<List<ModelConfig>>(raw) }.getOrNull()
        }.orEmpty().filter { it.providerId == "local" }
        val known = existing.filter { it.id in ids }.sortedBy { it.order }
        val added = ids.distinct().filter { id -> known.none { it.id == id } }
        saveModelConfigs(known + added.mapIndexed { i, id -> ModelConfig(id, "local", order = known.size + i) })
    }

    fun fetchAvailableModels() {
        if (refresh?.isActive == true) return
        refresh = viewModelScope.launch {
            _uiState.update { it.copy(isFetchingModels = true, modelRefreshFailed = false) }
            try {
                val rawModels = llmService.getLanModels()
                ensureActive()
                if (rawModels.isEmpty()) _uiState.update { it.copy(modelRefreshFailed = true) }
                else publishLanModels(rawModels)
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
            val providerId = "local"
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
        val otherProviders = settingsRepository.modelConfigsJson.first()?.let { raw ->
            runCatching { json.decodeFromString<List<ModelConfig>>(raw) }.getOrNull()
        }.orEmpty().filterNot { it.providerId == "local" }
        val jsonString = json.encodeToString(otherProviders + configs)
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
