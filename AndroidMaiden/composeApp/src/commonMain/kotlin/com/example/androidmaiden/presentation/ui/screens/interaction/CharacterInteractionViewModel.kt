package com.example.androidmaiden.presentation.ui.screens.interaction

import androidx.compose.runtime.*
import androidx.lifecycle.viewModelScope
import com.example.androidmaiden.core.experimental.time.TimeProvider
import com.example.androidmaiden.domain.model.ChatViewMode
import com.example.androidmaiden.domain.model.Sender
import com.example.androidmaiden.data.network.*
import com.example.androidmaiden.domain.character.*
import com.example.androidmaiden.data.repository.*
import com.example.androidmaiden.data.local.*
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.models.*
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.presentation.ui.assistant.prepareProjects
import com.example.androidmaiden.domain.repository.*
import com.example.androidmaiden.presentation.viewmodel.BaseViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.serialization.json.Json

/**
 * ViewModel for managing the character interaction screen state and logic.
 */
@OptIn(ExperimentalCoroutinesApi::class, ExperimentalUuidApi::class)
class CharacterInteractionViewModel(
    private val settingsRepository: SettingsRepository,
    private val chatRepository: ChatRepository,
    private val timeProvider: TimeProvider,
    private val llmService: LlmService? = null,
    private val localModelRepository: LocalModelRepository? = null,
    private val localInference: LocalInferenceControls? = null,
    private val profiles: LocalModelProfiles? = null,
    catalog: CharacterActionCatalog = CharacterActionCatalog { null },
    speechEngine: SpeechEngine? = null,
    private val sttEngine: SttEngine? = null,
    val router: TierRouter? = null
) : BaseViewModel() {
    
    internal var pauseMusic: (() -> Unit)? = null
    internal val readAloud = ReplyReadAloud(viewModelScope, speechEngine)
    internal val voicePreferences = settingsRepository.voicePreferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, VoicePreferences())
    internal val voice = VoiceSession(viewModelScope, sttEngine, TtsCoordinator(readAloud::stopAndAwait), ::insertDictation) {
        importFiles(currentSessionId, listOf(it))
    }
    private var speechHandoff: Job? = null
    private val speechEngineId = settingsRepository.chatSpeechEngine
        .stateIn(viewModelScope, SharingStarted.Eagerly, SYSTEM_SPEECH_ENGINE)

    init {
        speechEngineId.drop(1).onEach {
            speechHandoff?.cancel()
            readAloud.stop()
        }.launchIn(viewModelScope)
        readAloud.state.onEach { reading ->
            voice.playbackChanged(playing = reading?.phase == SpeechPhase.PLAYING,
                paused = reading?.phase == SpeechPhase.PAUSED)
        }.launchIn(viewModelScope)
    }

    internal fun readReply(message: ChatMessage) {
        if (message.sender != Sender.CHARACTER || message.status == ReplyStatus.GENERATING ||
            message.message.isBlank() || isSending) return
        val reply = SpokenReply(currentSessionId, message.id)
        speechHandoff?.cancel()
        speechHandoff = viewModelScope.launch {
            pauseMusic?.invoke()
            voice.yieldToPlayback()
            if (currentSessionId == reply.sessionId && !isSending) {
                readAloud.toggle(reply, message.message, displaySettings.value.richMarkdown, speechEngineId.value)
            }
        }
    }

    internal fun supportsDictation() = sttEngine?.supports(SttAudioSource.MicrophoneStream) == true

    internal fun recordAttachment() {
        if (isSending || editMessage != null || attachmentProgress != null || !voice.canRecord) return
        cancelPendingSend()
        speechHandoff?.cancel()
        pauseMusic?.invoke()
        voice.start(SttAudioSource.MicrophoneStream, SttOptions(recording = true))
    }

    internal fun startDictation(sessionId: String) {
        if (sessionId != currentSessionId || isSending || editMessage != null) return
        cancelPendingSend()
        speechHandoff?.cancel()
        val preferences = voicePreferences.value
        if (preferences.engine == "off") return
        pauseMusic?.invoke()
        voice.start(SttAudioSource.MicrophoneStream, SttOptions(preferences.language.ifBlank { null }))
    }

    internal fun endVoice() {
        speechHandoff?.cancel()
        voice.interrupt()
        voice.discard()
        readAloud.stop()
    }

    internal fun insertDictation(transcript: String) {
        val draft = _composer.value
        val insertion = spliceDictation(draft.text, draft.selectionStart, draft.selectionEnd, transcript)
        updateDraft(insertion.text, insertion.cursor, insertion.cursor)
    }

    val animation = AnimationDirector(viewModelScope)
    val modelDrivenAvatarActions = settingsRepository.modelDrivenAvatarActions
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    init {
        viewModelScope.launch { animation.submit(CharacterInput.SetRegistry(catalog.load())) }
    }

    var currentSessionId by mutableStateOf("default-session")
        private set

    val defaultAvatarArtStyle = settingsRepository.avatarArtStyle.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, AvatarArtStyle.PIXEL_ART)
    private val avatarArtStyleOverrides = mutableStateMapOf<String, AvatarArtStyle>()
    val avatarArtStyleOverride: AvatarArtStyle? get() = avatarArtStyleOverrides[currentSessionId]

    fun setAvatarArtStyleOverride(style: AvatarArtStyle?) {
        if (style == null) {
            avatarArtStyleOverrides.remove(currentSessionId)
        } else {
            avatarArtStyleOverrides[currentSessionId] = style
        }
    }
    
    private val _allSessions = mutableStateListOf<ChatSession>()
    val allSessions: List<ChatSession> get() = _allSessions

    var viewMode by mutableStateOf(ChatViewMode.REGULAR)
        private set

    var isFullScreen by mutableStateOf(false)
        private set

    private val activeSession = MutableStateFlow(currentSessionId)
    private val initialized = CompletableDeferred<Unit>()
    private val draftLock = Mutex()
    private val pendingDrafts = mutableMapOf<String, ChatDraft>()
    private val draftWrites = Channel<Unit>(Channel.CONFLATED)
    private val _composer = MutableStateFlow(blankDraft(currentSessionId))
    val composer = _composer.asStateFlow()
    val text: String get() = composer.value.text

    var editMessage by mutableStateOf<ChatMessage?>(null)
        private set
    private val _editText = MutableStateFlow("")
    val editText = _editText.asStateFlow()

    val folders = chatRepository.observeFolders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(0), emptyList())
    val developerMode = settingsRepository.chatDeveloperMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val displaySettings = settingsRepository.chatDisplaySettings
        .stateIn(viewModelScope, SharingStarted.Eagerly, ChatDisplaySettings())

    var summarizingSession by mutableStateOf<String?>(null)
        private set

    var isSending by mutableStateOf(false)
        private set

    var avatarState by mutableStateOf(AvatarChatState())
        private set

    internal var directoryState by mutableStateOf(DirectoryState.Loading)
        private set
    internal var loadingModel by mutableStateOf<String?>(null)
        private set
    internal var failedModel by mutableStateOf<String?>(null)
        private set

    private enum class PickerOrigin { Closed, Provider, Model }
    private var pickerOrigin by mutableStateOf(PickerOrigin.Closed)
    val showProviderPicker get() = pickerOrigin == PickerOrigin.Provider
    val showModelPicker get() = pickerOrigin == PickerOrigin.Model

    private var olderPageJob: Job? = null
    private var hasLoadedOlderPage = false
    private val _timeline = MutableStateFlow<List<ChatMessage>>(emptyList())
    val timeline = _timeline.asStateFlow()
    private val _liveReply = MutableStateFlow<LiveChatReply?>(null)
    val liveReply = _liveReply.asStateFlow()
    private val _progress = MutableStateFlow<ChatTurnProgress?>(null)
    val progress = _progress.asStateFlow()
    internal suspend fun recording(session: String, prompt: Long): com.example.androidmaiden.domain.service.LocalTrack? {
        if (settingsRepository.filesProtected()) return null
        val message = chatRepository.message(session, prompt) ?: return null
        val item = chatRepository.members(session, message.attachmentId).firstOrNull { it.kind == ChatAttachmentKind.AUDIO }
            ?: return null
        return chatRepository.files?.playback(item)
    }

    internal suspend fun savedSegments(replyId: Long) = chatRepository.segments(replyId)
    internal val encoderStatus get() = localInference?.status
    private val _metrics = MutableStateFlow(ChatTurnMetrics())
    val metrics = _metrics.asStateFlow()

    val chatHistory: List<ChatMessage> get() = timeline.value.filterVisibleMessages(liveReply.value)
    private var generationJob: Job? = null
    private var replyCount = 0L
    private var generation = 0L
    private var avatarScene = 0L
    private var avatarActionConsent = 0L
    private var virtualSceneAttached = false
    var generationError by mutableStateOf<String?>(null)
        private set

    val composerPresets = (profiles?.configuration?.takeIf { localInference != null }
        ?.map { config -> config.presets.filter { it.type == PromptPresetType.COMPOSER } }
        ?: flowOf(emptyList()))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(0, 0), emptyList())

    var modelLabels by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    val availableProviders = mutableStateListOf<LlmProvider>()

    var selectedProvider by mutableStateOf<LlmProvider?>(null)
        private set

    var availableModels = mutableStateListOf<String>()
        private set

    var selectedModel by mutableStateOf<String?>(null)
        private set

    internal val providerIssue: ChatProviderIssue?
        get() {
            val provider = selectedProvider ?: return ChatProviderIssue.LOADING
            if (!supportsProvider(provider)) return ChatProviderIssue.UNAVAILABLE
            if (provider.type == LlmProviderType.ON_DEVICE && selectedModel == null) return ChatProviderIssue.NO_MODEL
            return null
        }

    internal fun supportsProvider(provider: LlmProvider): Boolean = llmService?.supportsChatProvider(provider.id) == true

    internal val supportsModelDrivenActions: Boolean
        get() = selectedProvider?.let { llmService?.supportsAvatarActions(it.id) } == true

    internal val thinkingChoices = snapshotFlow { currentSessionId }.flatMapLatest { session ->
        chatRepository.thinking(session).map { session to it }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, "" to emptyMap())

    internal val thinkingProfiles = combine(
        snapshotFlow { selectedProvider?.type to selectedModel },
        router?.tiers ?: flowOf(Tiers()),
        profiles?.configuration ?: flowOf(LocalModelConfiguration()),
        localModelRepository?.availableModels ?: flowOf(emptyList())
    ) { (type, selected), tiers, config, models ->
        val active = models.find { it.id == selected && it.isAvailable }
        if (type != LlmProviderType.ON_DEVICE || active == null) emptyMap()
        else (router?.candidates(active, tiers) ?: listOf(active))
            .filter { it.supportsThinking }
            .associate { it.id to (config.profiles[it.id] ?: LocalModelProfile()) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    internal fun setThinking(model: String, value: ThinkingPreference?) {
        val session = currentSessionId
        runChatCommand { chatRepository.setThinking(session, model, value) }
    }

    val capabilities = combine(snapshotFlow { selectedProvider?.id to selectedModel },
        router?.tiers ?: flowOf(Tiers()), profiles?.configuration ?: flowOf(LocalModelConfiguration())
    ) { selection, _, _ -> selection }
        .flatMapLatest { (provider, model) -> flow {
            emit(LlmModelCapabilities())
            if (provider != null && model != null) emit(llmService?.modelCapabilities(model) ?: LlmModelCapabilities())
        } }.stateIn(viewModelScope, SharingStarted.Eagerly, LlmModelCapabilities())


    init {
        displaySettings.map { it.viewMode }.distinctUntilChanged()
            .onEach(::applyChatViewMode).launchIn(viewModelScope)

        // Load all sessions
        chatRepository.getAllSessions()
            .onEach { sessions ->
                _allSessions.clear()
                _allSessions.addAll(sessions)
            }
            .launchIn(viewModelScope)

        activeSession
            .flatMapLatest { id -> chatRepository.observeMessages(id, PAGE_SIZE).map { id to it } }
            .onEach { (id, messages) ->
                if (id == currentSessionId) {
                    val retained = if (hasLoadedOlderPage) loadedAncestors(messages.firstOrNull()?.parentId) else emptyList()
                    _timeline.value = retained + messages
                    val liveId = _liveReply.value?.id
                    if (messages.any { it.id == liveId && it.status != ReplyStatus.GENERATING }) _liveReply.value = null
                }
            }.launchIn(viewModelScope)

        runChatCommand {
            try {
                chatRepository.recover()
                val savedId = settingsRepository.lastChatSession.first()
                val restored = savedId?.let { chatRepository.session(it) }
                    ?: chatRepository.session(currentSessionId)
                    ?: chatRepository.getAllSessions().first().firstOrNull { !it.archived }
                if (restored != null && currentSessionId == "default-session") {
                    if (_composer.value.text.isEmpty()) setSession(restored.id)
                    restoreDraft(currentSessionId)
                }
            } finally {
                initialized.complete(Unit)
            }
        }

        runChatCommand { chatRepository.prepareProjects() }

        viewModelScope.launch {
            for (signal in draftWrites) {
                try {
                    flushPendingDrafts()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    generationError = error.message ?: "Could not save the draft."
                }
            }
        }

        // Reactively update available providers and selection when settings change
        viewModelScope.launch {
            val provider = combine(settingsRepository.localLlmAddress, settingsRepository.selectedProviderId, ::Pair)
                .distinctUntilChanged()
            val configuration = combine(settingsRepository.localApiKey, settingsRepository.modelConfigsJson, ::Pair)
                .distinctUntilChanged()
            combine(provider, configuration) { selection, _ -> selection }
                .collectLatest { (localAddress, selectedId) ->
                    availableProviders.clear()
                    availableProviders.addAll(listOf(
                        LlmProvider("gemini", "Gemini (Online)", LlmProviderType.GEMINI),
                        LlmProvider("local", "LM Studio (LAN)", LlmProviderType.LOCAL_LM_STUDIO, baseUrl = localAddress)
                    ))
                    if (localInference != null) {
                        availableProviders.add(LlmProvider("on_device", "On-device", LlmProviderType.ON_DEVICE))
                    }
                    selectedProvider = availableProviders.find {
                        it.id == selectedId || (selectedId == "local_file" && it.type == LlmProviderType.ON_DEVICE)
                    } ?: availableProviders.firstOrNull()
                    availableModels.clear()
                    modelLabels = emptyMap()
                    selectedModel = null

                    directoryState = DirectoryState.Loading
                    try {
                        val provider = selectedProvider
                        if (provider == null || !supportsProvider(provider)) {
                            directoryState = DirectoryState.Unavailable
                            return@collectLatest
                        }
                        val local = localModelRepository
                        if (selectedProvider?.type == LlmProviderType.ON_DEVICE && local != null) {
                            local.discoverLocalModels()
                            combine(local.availableModels, local.activeModel, ::Pair).collect { (models, active) ->
                                modelLabels = models.associate { it.id to it.name }
                                availableModels.clear()
                                availableModels.addAll(models.filterNot { it.path.startsWith("content:") }.map { it.id })
                                selectedModel = active?.id
                                directoryState = DirectoryState.Listed
                            }
                        } else {
                            val models = remoteModels(provider)
                            val saved = settingsRepository.selectedModel.first()
                            availableModels.addAll(models)
                            selectedModel = saved?.takeIf { it in models } ?: models.firstOrNull()
                            directoryState = if (models.isEmpty()) DirectoryState.Unavailable else DirectoryState.Listed
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        directoryState = DirectoryState.Unavailable
                    }
                }
        }
    }

    /** Applies the saved remote-model order and selection for the current provider. */
    private suspend fun remoteModels(provider: LlmProvider): List<String> {
        val providerId = provider.id
        val service = llmService ?: return emptyList()
        val models = if (provider.type == LlmProviderType.LOCAL_LM_STUDIO) service.getLanModels()
            else if (providerId == selectedProvider?.id) service.getAvailableModels() else emptyList()

        // Get stored configs for this provider
        val configsJson = settingsRepository.modelConfigsJson.first()
        val json = Json { ignoreUnknownKeys = true }
        val storedConfigs = configsJson?.let {
            runCatching { json.decodeFromString<List<ModelConfig>>(it) }.getOrNull()
        }.orEmpty()

        // Filter and sort available models based on configs
        val providerConfigs = storedConfigs.filter { it.providerId == providerId }
        val filteredModels = if (providerConfigs.isNotEmpty()) {
            providerConfigs.filter { it.isEnabled }.sortedBy { it.order }.map { it.id }
                .filter { it in models } // Only those actually available on the server
        } else {
            models
        }
        return filteredModels.distinct()
    }

    /** Browsing must never change the provider used for the current draft. */
    internal suspend fun browseModels(provider: LlmProvider): Map<String, String> {
        if (!supportsProvider(provider)) return emptyMap()
        if (provider.type != LlmProviderType.ON_DEVICE) return remoteModels(provider).associateWith { it }
        return localModelRepository?.discoverLocalModels().orEmpty()
            .filter { it.isAvailable && !it.path.startsWith("content:") }.associate { it.id to it.name }
    }

    fun onModelSelect(model: String) {
        selectedProvider?.let { chooseChatModel(it, model) }
    }

    internal fun chooseChatModel(provider: LlmProvider, model: String) {
        if (!supportsProvider(provider)) return
        cancelPendingSend()
        generationError = null
        runChatCommand {
            if (provider.type == LlmProviderType.ON_DEVICE) {
                val repository = checkNotNull(localModelRepository)
                check(repository.availableModels.first().any { it.id == model && it.isAvailable }) {
                    "Model unavailable. Rescan in Settings."
                }
                repository.setActiveModel(model)
                router?.select(DispatchMode.Selected)?.join()
                if (provider.id != selectedProvider?.id) settingsRepository.saveSelectedProviderId(provider.id)
            } else {
                settingsRepository.selectChatModel(provider.id, model)
                if (selectedProvider?.id == provider.id) {
                    selectedModel = model
                    if (model !in availableModels) availableModels.add(model)
                    directoryState = DirectoryState.Listed
                }
            }
            pickerOrigin = PickerOrigin.Closed
        }
    }

    internal fun loadChatModel(model: LocalAiModel) {
        val runtime = localInference ?: return
        if (loadingModel != null || isSending) return
        loadingModel = model.id
        failedModel = null
        generationError = null
        runChatCommand {
            try {
                runtime.initialize(model).getOrThrow()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                failedModel = model.id
                throw failure
            } finally {
                loadingModel = null
            }
        }
    }

    fun toggleModelPicker() {
        pickerOrigin = if (showModelPicker) PickerOrigin.Closed else PickerOrigin.Model
    }

    /**
     * Selects a new LLM provider and saves the preference.
     */
    fun onProviderSelect(provider: LlmProvider) {
        cancelPendingSend()
        if (!supportsProvider(provider)) return
        viewModelScope.launch {
            generationError = null
            settingsRepository.saveSelectedProviderId(provider.id)
            pickerOrigin = PickerOrigin.Closed
        }
    }

    /**
     * Toggles the visibility of the provider picker menu.
     */
    fun toggleProviderPicker() {
        pickerOrigin = if (showProviderPicker) PickerOrigin.Closed else PickerOrigin.Provider
    }

    fun createNewSession() = switchSession(newChatId())

    fun onSessionSelect(session: ChatSession) = switchSession(session.id)

    private fun switchSession(sessionId: String) {
        if (currentSessionId == sessionId) return
        stopMessage()
        postAnimation(CharacterInput.Reset)
        generationError = null
        _metrics.value = ChatTurnMetrics()
        setSession(sessionId)
        runChatCommand {
            if (currentSessionId == sessionId) {
                draftLock.withLock { settingsRepository.saveLastChatSession(sessionId) }
            }
            flushPendingDrafts()
            restoreDraft(sessionId)
        }
    }

    private fun setSession(id: String) {
        if (id == currentSessionId) return
        endVoice()
        cancelIntake()
        importFailures = emptyList()
        currentSessionId = id
        editMessage = null
        _timeline.value = emptyList()
        _liveReply.value = null
        olderPageJob?.cancel()
        hasLoadedOlderPage = false
        _composer.value = pendingDrafts[id] ?: blankDraft(id)
        activeSession.value = id
    }

    private suspend fun restoreDraft(id: String) {
        val revision = _composer.value.revision
        val saved = chatRepository.draft(id)
        if (currentSessionId == id && id !in pendingDrafts && _composer.value.revision == revision && saved != null) {
            _composer.value = saved
        }
    }

    fun deleteSession(session: ChatSession) {
        if (currentSessionId == session.id) {
            cancelIntake()
            stopMessage()
            endVoice()
        }
        runChatCommand {
            draftLock.withLock {
                pendingDrafts.remove(session.id)
                chatRepository.deleteSession(session.id)
            }
            avatarArtStyleOverrides.remove(session.id)
            if (currentSessionId == session.id) {
                switchSession(allSessions.firstOrNull { it.id != session.id && !it.archived }?.id ?: newChatId())
            }
        }
    }

    fun renameSession(session: ChatSession, newTitle: String) = runChatCommand {
        val title = newTitle.trim()
        if (title.isNotEmpty()) chatRepository.renameSession(session.id, title)
    }

    fun togglePinSession(session: ChatSession) = runChatCommand { chatRepository.togglePinSession(session.id) }

    fun saveFolder(id: String?, name: String) = runChatCommand {
        if (name.isNotBlank()) chatRepository.saveFolder(ChatFolder(id ?: newChatId(), name.trim()))
    }

    fun deleteFolder(id: String) = runChatCommand { chatRepository.deleteFolder(id) }

    fun moveChats(ids: List<String>, folderId: String?) = runChatCommand {
        chatRepository.moveChats(ids, folderId)
    }

    fun archiveChats(ids: List<String>, archived: Boolean) = runChatCommand {
        chatRepository.archiveChats(ids, archived)
    }

    fun loadOlderMessages() {
        val sessionId = currentSessionId
        val parentId = _timeline.value.firstOrNull()?.parentId ?: return
        if (olderPageJob?.isActive == true) return
        olderPageJob = viewModelScope.launch {
            try {
                val older = chatRepository.olderMessages(sessionId, parentId, PAGE_SIZE)
                if (sessionId == currentSessionId && _timeline.value.firstOrNull()?.parentId == parentId) {
                    hasLoadedOlderPage = true
                    _timeline.value = older + _timeline.value
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                generationError = "Could not load older messages."
            }
        }
    }

    private fun loadedAncestors(firstId: Long?): List<ChatMessage> {
        if (firstId == null) return emptyList()
        val loaded = _timeline.value.associateBy { it.id }
        return generateSequence(loaded[firstId]) { message -> loaded[message.parentId] }.toList().asReversed()
    }

    fun startNewContext() {
        if (isSending) return
        val id = currentSessionId
        val turn = generation
        runChatCommand {
            chatRepository.startContext(id)
            if (currentSessionId == id && generation == turn) _metrics.value = ChatTurnMetrics()
        }
    }

    fun setDeveloperMode(enabled: Boolean) = runChatCommand { settingsRepository.saveChatDeveloperMode(enabled) }

    fun setAnchoredChat(enabled: Boolean) = runChatCommand { settingsRepository.saveAnchoredChat(enabled) }

    fun resummarize(sessionId: String) {
        val service = llmService ?: return
        if (isSending || summarizingSession != null || providerIssue != null) return
        val modelId = selectedModel
        val providerId = selectedProvider?.id
        summarizingSession = sessionId
        runChatCommand {
            try {
                val session = chatRepository.session(sessionId) ?: return@runChatCommand
                val excerpt = chatRepository.recentTitleContext(session)
                if (excerpt.isBlank()) return@runChatCommand
                val title = withTimeoutOrNull(15_000) {
                    val answer = StringBuilder()
                    service.streamTurn(LlmTurnRequest(
                        "Write a short title in the chat's language. Return only the title.\n\n" + excerpt.takeLast(2_000),
                        emptyList(), providerId = providerId, modelId = modelId
                    )).collect {
                        when (it) {
                            is LlmTurnEvent.TextDelta -> if (answer.length < 300) answer.append(it.text.take(300 - answer.length)) else Unit
                            is LlmTurnEvent.Failed -> error(it.message)
                            else -> Unit
                        }
                    }
                    shortChatTitle(answer.toString())
                } ?: error("Title generation timed out.")
                if (title.isNotBlank()) chatRepository.applySummary(session, title)
            } finally {
                summarizingSession = null
            }
        }
    }

    fun beginEdit(message: ChatMessage) {
        if (isSending || message.sender != Sender.USER) return
        endVoice()
        cancelIntake()
        editMessage = message
        _editText.value = message.message
    }

    fun cancelEdit() {
        editMessage = null
        _editText.value = ""
    }

    fun onEditChanged(value: String) {
        _editText.value = value
    }

    suspend fun versions(sessionId: String, message: ChatMessage) = chatRepository.versions(sessionId, message)

    fun chooseVersion(messageId: Long) {
        if (isSending) return
        val current = currentSessionId
        endVoice()
        cancelEdit()
        _metrics.value = ChatTurnMetrics()
        runChatCommand { chatRepository.chooseVersion(current, messageId) }
    }

    fun regenerate(message: ChatMessage) {
        if (message.sender == Sender.CHARACTER && message.parentId != null && !isSending) {
            startGeneration(_composer.value, replyTo = message.parentId)
        }
    }

    /**
     * Changes the current chat view mode.
     */
    fun onViewModeChange(newMode: ChatViewMode) {
        if (newMode == viewMode) return
        applyChatViewMode(newMode)
        runChatCommand { settingsRepository.saveChatViewMode(newMode) }
    }

    private fun applyChatViewMode(mode: ChatViewMode) {
        if (mode == viewMode) return
        endVoice()
        if (mode != ChatViewMode.VIRTUAL) closeVirtualScene()
        viewMode = mode
    }

    fun openVirtualScene() {
        if (virtualSceneAttached) return
        virtualSceneAttached = true
        postAnimation(CharacterInput.Chat(avatarState.copy(replyId = null)))
    }

    fun closeVirtualScene() {
        if (!virtualSceneAttached) return
        virtualSceneAttached = false
        ++avatarScene
        postAnimation(CharacterInput.Reset)
    }

    fun setModelDrivenAvatarActions(enabled: Boolean) {
        if (!enabled) avatarActionConsent++
        viewModelScope.launch { settingsRepository.saveModelDrivenAvatarActions(enabled) }
    }

    private fun postAnimation(input: CharacterInput) {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) { animation.submit(input) }
    }

    private fun updateAvatarState(state: AvatarChatState) {
        val newCue = avatarState.replyId != state.replyId
        avatarState = state
        if (viewMode == ChatViewMode.VIRTUAL && virtualSceneAttached) {
            // Phase updates keep the director's cue, including when Virtual view was opened mid-turn.
            if (newCue) postAnimation(CharacterInput.Chat(state))
            else postAnimation(CharacterInput.Phase(state.phase))
        }
    }

    /**
     * Toggles full screen mode and notifies the caller.
     */
    fun onFullScreenToggle(onToggle: (Boolean) -> Unit) {
        isFullScreen = !isFullScreen
        onToggle(isFullScreen)
    }

    fun onTextChanged(newText: String) = updateDraft(newText, newText.length, newText.length)

    fun updateDraft(text: String, selectionStart: Int, selectionEnd: Int) {
        val previous = _composer.value
        if (previous.text == text && previous.selectionStart == selectionStart && previous.selectionEnd == selectionEnd) return
        if (previous.text != text) cancelPendingSend()
        queueDraft(previous.copy(text = text, selectionStart = selectionStart, selectionEnd = selectionEnd, revision = newChatId()))
    }

    private fun queueDraft(draft: ChatDraft) {
        _composer.value = draft
        pendingDrafts[draft.sessionId] = draft
        draftWrites.trySend(Unit)
    }

    fun flushDrafts() = runChatCommand { flushPendingDrafts() }

    private suspend fun flushPendingDrafts() = draftLock.withLock {
        for ((id, draft) in pendingDrafts.toMap()) {
            chatRepository.saveDraft(draft)
            if (pendingDrafts[id]?.revision == draft.revision) pendingDrafts.remove(id)
        }
    }

    private var intake: Job? = null
    private var copying: Job? = null

    internal fun skipCurrentImport() {
        cancelPendingSend()
        copying?.cancel()
    }
    internal var attachmentProgress by mutableStateOf<String?>(null)
        private set
    internal var importFailures by mutableStateOf<List<Pair<AttachmentInput, String>>>(emptyList())
        private set
    internal var preparationMillis by mutableStateOf<Long?>(null)
        private set
    private val refreshAttachments = MutableStateFlow(0)
    internal val attachments = combine(
        composer.map { it.sessionId to it.attachmentId }.distinctUntilChanged(), refreshAttachments,
        settingsRepository.developerDisplay.map { it.privacy }.distinctUntilChanged()
    ) { key, _, privacy -> key to privacy }.transformLatest { (key, privacy) ->
        val start = TimeSource.Monotonic.markNow()
        val members = chatRepository.members(key.first, key.second)
        if (privacy.enabled && privacy.previews) {
            emit(key to members.map { PreparedAttachment(it, null, "") })
            return@transformLatest
        }
        val items = members.map { PreparedAttachment(it, null, "", preparing = true) }.toMutableList()
        emit(key to items.toList())
        members.forEachIndexed { index, member ->
            items[index] = try {
                checkNotNull(chatRepository.files).prepare(member)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                PreparedAttachment(member, null, "", problem = failure.message ?: "Could not open file.")
            }
            emit(key to items.toList())
        }
        preparationMillis = start.elapsedNow().inWholeMilliseconds
    }.stateIn(viewModelScope, SharingStarted.Eagerly, (currentSessionId to null) to emptyList())

    internal fun retryPreparation() { refreshAttachments.value++ }

    internal fun dismissFailure(file: AttachmentInput) {
        importFailures = importFailures.filterNot { it.first === file }
    }

    internal fun cancelIntake() {
        cancelPendingSend()
        intake?.cancel()
    }

    internal fun importFiles(session: String, inputs: List<AttachmentInput>) {
        if (session != currentSessionId || editMessage != null || isSending || intake?.isActive == true || inputs.isEmpty()) return
        cancelPendingSend()
        attachmentProgress = inputs.firstOrNull()?.name
        intake = viewModelScope.launch {
            try {
                initialized.await()
                if (settingsRepository.filesProtected()) return@launch
                for ((index, input) in inputs.withIndex()) {
                    ensureActive()
                    if (session != currentSessionId) break
                    attachmentProgress = "${index + 1}/${inputs.size} · ${input.name}"
                    try {
                        val item = supervisorScope {
                            val task = async {
                                val current = chatRepository.members(session, composer.value.attachmentId)
                                require(current.size < 8) { "Up to eight files per draft." }
                                checkNotNull(chatRepository.files).import(input)
                            }
                            copying = task
                            try {
                                task.await()
                            } finally {
                                copying = null
                            }
                        }
                        updateMembers(session) { list ->
                            require(list.none { it.name == item.name && it.size == item.size &&
                                chatRepository.files?.sameContents(it, item) == true }) { "Already attached." }
                            list + item
                        }
                    } catch (cancelled: CancellationException) {
                        ensureActive() // A single skipped copy leaves the rest of the batch intact.
                    } catch (failure: Exception) {
                        cancelPendingSend()
                        importFailures = importFailures + (input to (failure.message ?: "Import failed"))
                    }
                }
            } finally {
                attachmentProgress = null
            }
        }
    }

    private suspend fun updateMembers(session: String, transform: suspend (List<AttachmentMember>) -> List<AttachmentMember>) {
        draftLock.withLock {
            if (currentSessionId != session) return
            val previous = composer.value
            val members = transform(chatRepository.members(session, previous.attachmentId))
            currentCoroutineContext().ensureActive()
            withContext(NonCancellable) {
                val saved = chatRepository.replaceMembers(previous.copy(revision = newChatId()), members)
                if (session == currentSessionId) {
                    val latest = composer.value
                    if (latest.revision == previous.revision) {
                        pendingDrafts.remove(session)
                        _composer.value = saved
                    } else queueDraft(latest.copy(attachmentId = saved.attachmentId, revision = newChatId()))
                } else {
                    pendingDrafts[session]?.let {
                        pendingDrafts[session] = it.copy(attachmentId = saved.attachmentId, revision = newChatId())
                    }
                }
            }
        }
    }

    internal data class FileReview(
        val draft: ChatDraft, val leaf: Long?, val files: List<AttachmentMember>,
        val intent: AudioIntent, val model: String, val provider: LlmProvider
    )

    internal var fileReview by mutableStateOf<FileReview?>(null)
        private set

    private fun reviewPrevious(draft: ChatDraft, intent: AudioIntent) {
        val model = selectedModel
        val provider = selectedProvider ?: return
        if (model == null) {
            generationError = "Select a model before reusing an attachment."
            return
        }
        runChatCommand {
            val leaf = chatRepository.session(draft.sessionId)?.activeMessageId
            val rows = chatRepository.contextThrough(draft.sessionId, leaf)
            val files = rows.asReversed().firstNotNullOfOrNull { row ->
                if (row.sender != Sender.USER.name || row.attachmentId == null) null
                else chatRepository.members(draft.sessionId, row.attachmentId).takeIf { members ->
                    members.isNotEmpty() && (intent != AudioIntent.TRANSCRIBE ||
                        members.any { it.mime.startsWith("audio/") })
                }
            }.orEmpty()
            if (draft != composer.value || currentSessionId != draft.sessionId || selectedModel != model ||
                selectedProvider != provider || isSending) return@runChatCommand
            if (files.isEmpty()) startGeneration(draft)
            else fileReview = FileReview(draft, leaf, files, intent, model, provider)
        }
    }

    internal fun confirmReview(review: FileReview) {
        if (fileReview !== review) return
        fileReview = null
        if (review.draft != composer.value || currentSessionId != review.draft.sessionId ||
            selectedModel != review.model || selectedProvider != review.provider || editMessage != null) return
        startGeneration(review.draft.copy(attachmentId = review.files.first().setId,
            audioIntent = review.intent.name), review = review)
    }

    internal var reviewAudio by mutableStateOf(false)
        private set
    private var queuedSend by mutableStateOf<Job?>(null)
    internal val waitingToSend get() = queuedSend != null

    internal fun cancelPendingSend() {
        fileReview = null
        reviewAudio = false
        queuedSend?.cancel()
        queuedSend = null
    }

    internal fun removeFile(member: AttachmentMember) {
        cancelPendingSend()
        val session = currentSessionId
        val draft = composer.value
        generationError = null
        if (draft.audioKey == member.key) queueDraft(draft.clearAudio().copy(revision = newChatId()))
        runChatCommand { updateMembers(session) { list -> list.filterNot { it.key == member.key } } }
    }

    internal fun chooseAudio(item: PreparedAttachment, intent: AudioIntent, instruction: String) {
        cancelPendingSend()
        queueDraft(composer.value.selectAudio(item.member.key, intent, instruction).copy(revision = newChatId()))
    }

    internal fun editInstruction(value: String) {
        cancelPendingSend()
        val draft = composer.value
        queueDraft((if (value.isBlank()) draft.clearAudio() else draft.copy(audioInstruction = value))
            .copy(revision = newChatId()))
    }

    internal fun sendTextOnly() {
        if (!reviewAudio || providerIssue != null || text.isBlank()) return
        reviewAudio = false
        val draft = composer.value
        startGeneration(draft.clearAudio().copy(attachmentId = null),
            retained = draft.copy(text = "", selectionStart = 0, selectionEnd = 0, revision = newChatId()))
    }

    fun sendMessage(defaultAudioQuestion: String = "What can you tell me about this recording?") {
        if (voice.state.value.isCapturing || isSending || waitingToSend || reviewAudio) return
        val editing = editMessage
        val draft = composer.value
        if (editing != null) {
            if (_editText.value.isNotBlank() || editing.hasImage) {
                startGeneration(draft.clearAudio().copy(text = _editText.value), editId = editing.id)
            }
            return
        }
        if (draft.attachmentId == null && attachmentProgress == null) {
            val intent = reprocessIntent(draft.text)
            if (intent != null) reviewPrevious(draft, intent)
            else if (draft.text.isNotBlank()) startGeneration(draft)
            return
        }
        val selection = selectedProvider?.id to selectedModel
        val work = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                intake?.join()
                ensureActive()
                if (settingsRepository.filesProtected()) return@launch
                val ready = composer.value
                if (ready.sessionId != draft.sessionId || ready.attachmentId == null) return@launch
                val items = attachments.first { (key, list) ->
                    key == (ready.sessionId to ready.attachmentId) && list.none { it.preparing }
                }.second
                if (items.isEmpty() || selection != (selectedProvider?.id to selectedModel)) return@launch
                val caps = capabilities.value.inputs
                val audio = items.firstOrNull { it.kind == ChatAttachmentKind.AUDIO }
                if (audio != null && (providerIssue != null || caps.audio == 0 ||
                        !caps.accepts(items.map { it.kind }) || audio.state(caps) == AttachmentState.UNSUPPORTED)) {
                    reviewAudio = true
                    return@launch
                }
                if (items.any { it.state(caps) != AttachmentState.READY } || !caps.accepts(items.map { it.kind })) {
                    generationError = items.firstNotNullOfOrNull { it.problem } ?: "Choose a compatible model or remove an attachment."
                    return@launch
                }
                val latest = composer.value
                if (latest.attachmentId != ready.attachmentId) return@launch
                if (audio != null && latest.audioPrompt().isBlank() && !caps.audioOnly) {
                    queueDraft(latest.copy(audioKey = audio.member.key, audioIntent = AudioIntent.ASK.name,
                        audioInstruction = defaultAudioQuestion, revision = newChatId()))
                    return@launch
                }
                startGeneration(latest.copy(text = latest.audioPrompt(),
                    audioIntent = latest.audioIntent ?: audio?.let { AudioIntent.ASK.name }), prepared = items)
            } finally {
                if (queuedSend == coroutineContext.job) queuedSend = null
            }
        }
        queuedSend = work
        work.start()
    }

    /** Validates local capabilities and trust before saving the turn or clearing the draft. */
    private fun startGeneration(
        draft: ChatDraft, editId: Long? = null, replyTo: Long? = null,
        prepared: List<PreparedAttachment> = emptyList(), retained: ChatDraft? = null,
        review: FileReview? = null
    ) {
        val service = llmService ?: return
        if (isSending || attachmentProgress != null || summarizingSession != null || providerIssue != null) return
        endVoice()
        val previous = generationJob
        val sessionId = draft.sessionId
        val turn = ++generation
        val tools = visualToolsForTurn(turn, sessionId)
        val modelId = selectedModel
        val providerId = selectedProvider?.id
        val modelCapabilities = capabilities.value
        generationError = null
        isSending = true
        _progress.value = ChatTurnProgress(sessionId, turn, modelId?.let { modelLabels[it] ?: it })
        _metrics.value = ChatTurnMetrics(
            contextLimit = modelCapabilities.contextLimit, replyLimit = modelCapabilities.replyLimit, providerId = providerId, modelId = modelId
        )
        updateAvatarState(AvatarChatState(phase = AvatarPhase.Thinking))

        generationJob = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val response = StringBuilder()
            var attempt: ChatAttempt? = null
            var flush: Job? = null
            var actualModel = modelId?.takeUnless { providerId == "on_device" }?.let { modelLabels[it] ?: it.substringAfterLast('/') }
            var loopStopped = false
            var status = ReplyStatus.INTERRUPTED
            var firstText = false
            var acceptedAction = false
            var terminal: LlmTurnEvent.Finished? = null
            var requestStart: TimeMark? = null
            var audioState: AudioProcessingState? = null
            fun progress(change: (ChatTurnProgress) -> ChatTurnProgress) {
                if (generation == turn && currentSessionId == sessionId) _progress.update { it?.let(change) }
            }
            fun publish() {
                if (generation == turn && currentSessionId == sessionId) {
                    attempt?.let { _liveReply.value = LiveChatReply(it.replyId, response.toString()) }
                }
            }
            try {
                initialized.await()
                previous?.join()
                flushPendingDrafts()
                val overrides = if (providerId == "on_device") {
                    val defaults = profiles?.configuration?.first()?.profiles.orEmpty().mapValues { it.value.thinking }
                    defaults + chatRepository.thinking(sessionId).first()
                } else emptyMap()
                val original = (editId ?: replyTo)?.let { chatRepository.message(sessionId, it) }
                val protected = settingsRepository.filesProtected()
                if (protected && (original?.attachmentId != null || review != null || prepared.isNotEmpty() ||
                        (original == null && draft.attachmentId != null))) {
                    generationError = "File protection active"
                    return@launch
                }
                val available = modelCapabilities.inputs
                val input = if (review != null) {
                    check(chatRepository.session(sessionId)?.activeMessageId == review.leaf &&
                        chatRepository.members(sessionId, draft.attachmentId).map { it.key } == review.files.map { it.key })
                    progress { it.copy(phase = TurnPhase.PREPARING) }
                    review.files.map { checkNotNull(chatRepository.files).prepare(it) }
                } else if (original == null) prepared else {
                    progress { it.copy(phase = TurnPhase.PREPARING) }
                    chatRepository.members(sessionId, original.attachmentId).map {
                        checkNotNull(chatRepository.files).prepare(it)
                    }
                }
                require(input.all { it.state(available) == AttachmentState.READY } && available.accepts(input.map { it.kind })) {
                    "Choose a model that supports these attachments."
                }
                val audio = input.firstOrNull { it.kind == ChatAttachmentKind.AUDIO }
                val intent = audio?.let {
                    val selected = if (editId != null && draft.text != original?.message) null
                        else original?.audioIntent ?: draft.audioIntent
                    selected?.let(AudioIntent::valueOf) ?: AudioIntent.ASK
                }
                var routedProfile: LocalModelProfile? = null
                val prechecked = if (providerId == "on_device" && router != null) {
                    val model = checkNotNull(router.library.repository.availableModels.first().find { it.id == modelId })
                    val rows = if (original != null) chatRepository.contextBefore(original)
                        else chatRepository.contextThrough(sessionId, chatRepository.session(sessionId)?.activeMessageId)
                    val messages = rows.map {
                        it.toDomain().copy(parts = if (protected || review != null) emptyList() else chatRepository.parts(it))
                    }.filter { it.message.isNotBlank() || it.parts.isNotEmpty() }
                    // Route long recordings using a real window before committing the draft.
                    val preflightParts = input.map { item ->
                        item.part ?: run {
                            check(item.kind == ChatAttachmentKind.AUDIO && available.segmentedAudio)
                            val window = checkNotNull(chatRepository.files).windows(item.member).first()
                            ChatContentPart.Audio(window.wave)
                        }
                    }
                    routedProfile = localInference?.preflight(model, LlmTurnRequest(
                        if (replyTo != null) checkNotNull(original).message else draft.text,
                        messages, tools, providerId, modelId, parts = preflightParts, confirmedModelId = review?.model
                    ))
                    messages
                } else null
                draftLock.withLock {
                    ensureActive()
                    withContext(NonCancellable) {
                        if (review != null) check(review.draft == composer.value && selectedModel == review.model &&
                            selectedProvider == review.provider && currentSessionId == sessionId &&
                            chatRepository.session(sessionId)?.activeMessageId == review.leaf && !settingsRepository.filesProtected()) {
                            "Attachment or model changed. Review the request again."
                        }
                        attempt = chatRepository.startAttempt(draft.copy(audioIntent = intent?.name), editId, replyTo, retained)
                        if (currentSessionId == sessionId) {
                            if (editId != null && editMessage?.id == editId) cancelEdit()
                            if (editId == null && replyTo == null && _composer.value.revision == draft.revision) {
                                _composer.value = retained ?: blankDraft(sessionId)
                            }
                        }
                    }
                }
                val started = requireNotNull(attempt)
                ensureActive()
                progress { it.copy(replyId = started.replyId, phase = TurnPhase.PREPARING) }
                val historical = prechecked ?: chatRepository.contextBefore(started.prompt).map {
                    it.toDomain().copy(parts = if (protected || review != null) emptyList() else chatRepository.parts(it))
                }
                    .filter { it.message.isNotBlank() || it.parts.isNotEmpty() }
                val request = LlmTurnRequest(
                    if (intent != null && !available.segmentedAudio) lyricPrompt(intent, started.prompt.message)
                    else started.prompt.message, historical, tools, providerId, modelId,
                    parts = input.filterNot { it.kind == ChatAttachmentKind.AUDIO && available.segmentedAudio }
                        .map { checkNotNull(it.part) }, reportUsage = true,
                    thinkingOverrides = overrides, confirmedModelId = review?.model, confirmedAddress = review?.provider?.baseUrl
                )
                val fitted = service.fitContext(request, routedProfile?.contextTokens ?: modelCapabilities.contextLimit,
                    replyReserve = routedProfile?.replyTokens ?: modelCapabilities.replyLimit ?: 512)
                if (fitted.trimmed) {
                    _metrics.update { it.copy(firstIncludedMessageId = fitted.request.history.firstOrNull()?.id ?: started.prompt.id) }
                }
                val startedAt = TimeSource.Monotonic.markNow()
                requestStart = startedAt
                progress { it.copy(phase = TurnPhase.PROCESSING) }
                if (!protected && (input.isNotEmpty() || historical.any { it.parts.isNotEmpty() })) {
                    check(!settingsRepository.filesProtected()) { "File protection active" }
                }
                val stream = if (audio != null && intent != null && available.segmentedAudio) {
                    val files = checkNotNull(chatRepository.files)
                    AudioTurnProcessor(service).stream(fitted.request, audio.member.key,
                        audio.waveform?.elapsedMillis, files.windows(audio.member), intent,
                        save = { chatRepository.saveSegment(started.replyId, it) },
                        audioIndex = input.indexOf(audio)) { state ->
                        audioState = state
                        progress { it.copy(phase = TurnPhase.SEGMENTS, audio = state) }
                    }
                } else service.streamTurn(fitted.request)
                stream.collect { event ->
                    ensureActive()
                    if (event !is LlmTurnEvent.TextDelta || !firstText) progress { it.advance(event) }
                    when (event) {
                        is LlmTurnEvent.Progress -> if (event.modelName != null) {
                            actualModel = event.modelName
                            if (generation == turn) _metrics.update {
                                it.copy(runtimeModel = actualModel, contextLimit = event.contextLimit,
                                    replyLimit = event.replyLimit, passes = it.passes + 1)
                            }
                        }
                        is LlmTurnEvent.TextDelta -> {
                            response.append(event.text)
                            if (!firstText && event.text.isNotBlank()) {
                                firstText = true
                                _metrics.update { it.copy(firstTextMillis = startedAt.elapsedNow().inWholeMilliseconds) }
                                publish()
                                updateAvatarState(AvatarChatState(AvatarPhase.Responding, ++replyCount))
                            } else if (firstText && flush?.isActive != true) {
                                flush = launch {
                                    delay(50)
                                    publish()
                                }
                            }
                        }
                        is LlmTurnEvent.ToolFinished -> acceptedAction = acceptedAction ||
                            event.result.status == CharacterToolStatus.ACCEPTED
                        is LlmTurnEvent.Finished -> terminal = if (event.usage == null && audio == null)
                            event.copy(usage = fitted.request.textEstimate(response.length)) else event
                        is LlmTurnEvent.Failed -> error(event.message)
                    }
                }
                ensureActive()
                check(terminal != null) { "The model connection closed before the reply finished." }
                check(firstText || acceptedAction) { "The model returned an empty reply." }
                status = if (firstText) ReplyStatus.COMPLETE else ReplyStatus.ACTION_ONLY
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                loopStopped = error is GenerationLoop
                if (generation == turn && currentSessionId == sessionId) {
                    generationError = error.message ?: "Could not generate a reply."
                }
            } finally {
                flush?.cancel()
                val finalText = response.toString().takeIf { it.isNotBlank() }
                    ?: audioState?.segments?.map { it.text }?.filter { it.isNotBlank() }?.joinToString("\n").orEmpty()
                if (firstText && currentSessionId == sessionId) {
                    val replyId = attempt?.replyId
                    if (replyId != null && (generation == turn || _liveReply.value?.id == replyId)) {
                        _liveReply.value = LiveChatReply(replyId, finalText)
                    }
                }
                try {
                    withContext(NonCancellable) {
                        attempt?.let { chatRepository.finish(sessionId, it.replyId, finalText, status, actualModel, loopStopped) }
                    }
                } catch (error: Exception) {
                    if (currentSessionId == sessionId) {
                        generationError = error.message ?: "Could not save the reply."
                        if (_liveReply.value?.id == attempt?.replyId) _liveReply.value = null
                    }
                } finally {
                    if (generation == turn) {
                        _metrics.update {
                            it.copy(
                                elapsedMillis = requestStart?.elapsedNow()?.inWholeMilliseconds,
                                usage = terminal?.usage,
                                contextLimit = terminal?.usage?.capacity ?: it.contextLimit,
                                outputLimitReached = terminal?.outputLimitReached == true
                            )
                        }
                        if (_timeline.value.any { it.id == attempt?.replyId && it.status != ReplyStatus.GENERATING }) {
                            _liveReply.value = null
                        }
                        updateAvatarState(avatarState.copy(phase = AvatarPhase.Idle))
                        _progress.value = null
                        isSending = false
                    }
                }
            }
        }
    }

    private fun visualToolsForTurn(turn: Long, sessionId: String): CharacterToolSession? {
        if (!supportsModelDrivenActions) return null
        val scene = avatarScene
        val consent = avatarActionConsent
        val provider = selectedProvider
        val model = selectedModel
        fun backend(): CharacterBackend? {
            if (generation != turn || currentSessionId != sessionId || avatarScene != scene ||
                avatarActionConsent != consent || selectedProvider != provider || selectedModel != model ||
                viewMode != ChatViewMode.VIRTUAL || !virtualSceneAttached || !modelDrivenAvatarActions.value ||
                !supportsModelDrivenActions) return null
            return (avatarArtStyleOverride ?: defaultAvatarArtStyle.value).characterBackend
        }
        val registry = animation.registry.value ?: return null
        val intents = CharacterAgentTools.supportedIntents(registry.actions(backend() ?: return null))
        if (intents.isEmpty()) return null
        return CharacterToolSession(intents, animation, ::backend)
    }

    fun stopMessage() {
        cancelPendingSend()
        _progress.value = null
        ++generation
        generationJob?.cancel()
        isSending = false
        updateAvatarState(AvatarChatState())
        postAnimation(CharacterInput.StopReply)
    }

    private fun runChatCommand(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                generationError = error.message ?: "Could not update the chat."
            }
        }
    }

    private fun blankDraft(id: String) = ChatDraft(id, "", 0, 0, newChatId())

    private fun newChatId() = Uuid.random().toString()

    private companion object {
        const val PAGE_SIZE = 50
    }
}

internal fun List<ChatMessage>.filterVisibleMessages(live: LiveChatReply?): List<ChatMessage> = mapNotNull { message ->
    when {
        message.status == ReplyStatus.ACTION_ONLY -> null
        message.status != ReplyStatus.GENERATING -> message
        message.id == live?.id -> message.copy(message = live.text)
        else -> null
    }
}

internal enum class ChatProviderIssue(val messageResId: String) {
    LOADING("chat_provider_loading"),
    UNAVAILABLE("chat_provider_unavailable"),
    NO_MODEL("chat_provider_no_model")
}

internal enum class DirectoryState { Loading, Listed, Unavailable }
