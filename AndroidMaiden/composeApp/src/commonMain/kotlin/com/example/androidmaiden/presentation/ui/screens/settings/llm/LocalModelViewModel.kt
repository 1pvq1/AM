package com.example.androidmaiden.presentation.ui.screens.settings.llm

import androidx.lifecycle.*
import com.example.androidmaiden.data.repository.*
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.models.*
import com.example.androidmaiden.domain.repository.*
import com.example.androidmaiden.domain.hardware.repository.*
import com.example.androidmaiden.domain.hardware.model.*
import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/**
 * Model discovery, configuration, and benchmark state for Advanced LLM Settings.
 *
 * @param availableModels Models found on the device.
 * @param activeModel Model selected for on-device inference.
 * @param grantedFolders User-granted model directories or SAF trees.
 * @param isScanning Whether model discovery or registration is in progress.
 * @param errorMessage Error from the last model registration or runtime action.
 */
data class LocalModelUiState(
    val availableModels: List<LocalAiModel> = emptyList(),
    val activeModel: LocalAiModel? = null,
    val grantedFolders: Set<String> = emptySet(),
    val isScanning: Boolean = false,
    val errorMessage: String? = null,
    val discoveryIssue: String? = null,
    val hasDesktopRuntime: Boolean = false,
    val canImportFile: Boolean = false,
    val profile: LocalModelProfile = LocalModelProfile(),
    val presets: List<PromptPreset> = emptyList(),
    val logicalProcessors: Int = 1,
    val runtimeStatus: LocalInferenceStatus = LocalInferenceStatus(),
    val runtimeCommand: RuntimeCommand? = null,
    val runtimeError: String? = null,
    val isBenchmarking: Boolean = false,
    val isSavingProfile: Boolean = false,
    val benchmark: CompletedLocalBenchmark? = null,
    val canDiscoverModels: Boolean = true
) {
    val runtimeBusy get() = runtimeCommand != null || isBenchmarking || isSavingProfile ||
        runtimeStatus.activity != LocalInferenceActivity.IDLE
    val canRun get() = !runtimeBusy && !isScanning && activeModel?.isAvailable == true
    val selectedLoaded get() = activeModel != null && runtimeStatus.backend != null && runtimeStatus.modelId == activeModel.id
}

enum class RuntimeCommand { LOAD, UNLOAD }

/** Manages local file registrations and runtime actions from the settings screen. */
class LocalModelViewModel(
    private val localModelRepository: LocalModelRepository? = null,
    private val controls: LocalInferenceControls? = null,
    private val picker: LocalModelFilePicker? = null,
    private val profiles: LocalModelProfiles,
    monitor: DesktopResourceMonitor? = null,
    val router: TierRouter? = null
) : ViewModel() {
    private val _uiState = MutableStateFlow(
        LocalModelUiState(
            hasDesktopRuntime = controls != null,
            canImportFile = picker != null,
            logicalProcessors = monitor?.logicalProcessors ?: 1,
            canDiscoverModels = localModelRepository != null
        )
    )
    val uiState: StateFlow<LocalModelUiState> = _uiState.asStateFlow()
    val resources = (monitor?.samples ?: emptyFlow()).stateIn(viewModelScope, SharingStarted.WhileSubscribed(0, 0), null)
    private var benchmarkJob: Job? = null

    init {
        observeRepositoryState()
        if (controls != null) {
            controls.status.onEach { status ->
                _uiState.update { it.copy(runtimeStatus = status) }
            }.launchIn(viewModelScope)
            controls.latestBenchmark.onEach { benchmark ->
                _uiState.update { it.copy(benchmark = benchmark) }
            }.launchIn(viewModelScope)
        }
        discoverModels()
    }

    /** Observes catalog updates without overwriting in-progress operations. */
    private fun observeRepositoryState() {
        val repo = localModelRepository
        if (repo != null) viewModelScope.launch {
            combine(
                repo.availableModels, repo.grantedFolderUris.map { folders ->
                    withContext(Dispatchers.IO) {
                        folders.mapTo(linkedSetOf()) { router?.library?.files?.locationLabel(it) ?: it }
                    }
                }, repo.discoveryIssue
            ) { models, folders, issue ->
                _uiState.update { it.copy(availableModels = models, grantedFolders = folders, discoveryIssue = issue) }
            }.collect()
        }
        combine(repo?.activeModel ?: flowOf(null), profiles.configuration, profiles.defaults) { model, config, default ->
            _uiState.update {
                it.copy(activeModel = model, profile = config.profiles[model?.id] ?: default, presets = config.presets,
                    runtimeError = if (model?.id == it.activeModel?.id) it.runtimeError else null)
            }
        }.launchIn(viewModelScope)
    }

    /** Rescans Gallery and previously granted model directories. */
    fun discoverModels() = scan { discoverLocalModels() }

    /** Adds a user-selected folder and restores its model registrations. */
    fun addGrantedFolder(treeUriString: String) = scan { addGrantedFolderUri(treeUriString) }

    /** Removes a granted folder from discovery. */
    fun removeGrantedFolder(treeUriString: String) = scan { removeGrantedFolderUri(treeUriString) }

    /** Registers the file picked by the user without copying it. */
    fun registerModelFromUri(uriString: String, sourceTag: String = "User Import") = scan {
        registerModelUri(uriString, sourceTag).getOrThrow()
    }

    /** Opens the platform model file chooser and persists the selection. */
    fun importModel() = scan {
        picker?.pickModel()?.let { registerModelUri(it).getOrThrow() }
    }

    /** Selects the model by identifier. */
    fun selectModel(modelId: String) {
        val model = uiState.value.availableModels.find { it.id == modelId }
        if (router != null && model != null && model.path.startsWith("content:")) router.library.importSource(model.path)
        else scan { setActiveModel(modelId) }
    }

    /** Saves the edited profile for the same model that owns the draft. */
    fun saveProfile(modelId: String, profile: LocalModelProfile) {
        if (uiState.value.isSavingProfile) return
        _uiState.update { it.copy(isSavingProfile = true, errorMessage = null) }
        launchAction {
            try {
                profiles.saveProfile(modelId, profile, uiState.value.logicalProcessors)
            } finally {
                _uiState.update { it.copy(isSavingProfile = false) }
            }
        }
    }

    /** Creates or edits a composer or instruction preset. */
    fun savePreset(id: String?, name: String, text: String, type: PromptPresetType) = launchAction {
        profiles.savePreset(id, name, text, type)
    }

    /** Deletes the preset and forgets any profiles that selected it as an instruction. */
    fun deletePreset(id: String) = launchAction {
        profiles.deletePreset(id)
    }

    fun loadModel() {
        val state = uiState.value
        val model = state.activeModel ?: return
        if (!state.canRun || state.selectedLoaded) return
        runtimeCommand(RuntimeCommand.LOAD) { initialize(model).getOrThrow() }
    }

    fun loadInstalled(model: LocalAiModel) {
        val state = uiState.value
        if (state.isScanning || state.availableModels.none { it.id == model.id && it.isAvailable }) return
        runtimeCommand(RuntimeCommand.LOAD) {
            // The engine authorizes the explicit file on its IO dispatcher before loading.
            initialize(model).getOrThrow()
            localModelRepository?.setActiveModel(model.id)
        }
    }

    fun unloadModel() {
        if (uiState.value.runtimeStatus.backend == null) return
        runtimeCommand(RuntimeCommand.UNLOAD) { unload() }
    }

    private fun runtimeCommand(command: RuntimeCommand, action: suspend LocalInferenceControls.() -> Unit) {
        val runtime = controls ?: return
        if (uiState.value.runtimeBusy) return
        _uiState.update { it.copy(runtimeCommand = command, runtimeError = null) }
        viewModelScope.launch {
            try {
                runtime.action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _uiState.update { it.copy(runtimeError = failure.message ?: "Model operation failed. Try again.") }
            } finally {
                _uiState.update { it.copy(runtimeCommand = null, runtimeStatus = runtime.status.value) }
            }
        }
    }

    /** Runs one benchmark using the currently selected model. */
    fun runBenchmark() {
        val runtime = controls ?: return
        val model = _uiState.value.activeModel ?: return
        if (benchmarkJob?.isActive == true || !uiState.value.canRun) return
        _uiState.update { it.copy(isBenchmarking = true, errorMessage = null, runtimeError = null) }
        benchmarkJob = launchAction {
            try {
                runtime.benchmark(model)
            } finally {
                _uiState.update { it.copy(isBenchmarking = false) }
            }
        }
    }

    /** Cancels an in-progress benchmark and waits through the runtime's cleanup. */
    fun cancelBenchmark() {
        benchmarkJob?.cancel()
    }

    /** Runs a catalog action and reports its scan lifecycle to the UI. */
    private fun scan(action: suspend LocalModelRepository.() -> Unit) {
        val repo = localModelRepository ?: return
        if (_uiState.value.isScanning) return
        _uiState.update { it.copy(isScanning = true, errorMessage = null) }
        launchAction {
            try {
                repo.action()
            } finally {
                _uiState.update { it.copy(isScanning = false) }
            }
        }
    }

    /** Reports expected action errors while preserving coroutine cancellation. */
    private fun launchAction(action: suspend () -> Unit): Job = viewModelScope.launch {
        try {
            action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            _uiState.update { it.copy(errorMessage = error.message ?: "Local model operation failed.") }
        }
    }
}
