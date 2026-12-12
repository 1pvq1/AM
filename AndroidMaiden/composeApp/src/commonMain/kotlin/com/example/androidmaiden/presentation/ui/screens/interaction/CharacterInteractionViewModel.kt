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
import com.example.androidmaiden.domain.service.*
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
    profiles: LocalModelProfiles? = null,
    catalog: CharacterActionCatalog = CharacterActionCatalog { null },
    speechEngine: SpeechEngine? = null
) : BaseViewModel() {
    
    internal val readAloud = ReplyReadAloud(viewModelScope, speechEngine)
    private val speechEngineId = settingsRepository.chatSpeechEngine
        .stateIn(viewModelScope, SharingStarted.Eagerly, SYSTEM_SPEECH_ENGINE)

    init {
        speechEngineId.drop(1).onEach { readAloud.stop() }.launchIn(viewModelScope)
    }

    internal fun readReply(message: ChatMessage) {
        if (message.sender != Sender.CHARACTER || message.status == ReplyStatus.GENERATING ||
            message.message.isBlank() || isSending) return
        readAloud.toggle(SpokenReply(currentSessionId, message.id), message.message,
            displaySettings.value.richMarkdown, speechEngineId.value)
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

    var showProviderPicker by mutableStateOf(false)
        private set

    private var olderPageJob: Job? = null
    private var hasLoadedOlderPage = false
    private val _timeline = MutableStateFlow<List<ChatMessage>>(emptyList())
    val timeline = _timeline.asStateFlow()
    private val _liveReply = MutableStateFlow<LiveChatReply?>(null)
    val liveReply = _liveReply.asStateFlow()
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

    val capabilities = snapshotFlow { selectedProvider?.id to selectedModel }
        .flatMapLatest { (provider, model) -> flow {
            emit(LlmModelCapabilities())
            if (provider == "local" && model != null) emit(llmService?.modelCapabilities(model) ?: LlmModelCapabilities())
        } }.stateIn(viewModelScope, SharingStarted.Eagerly, LlmModelCapabilities())

    var showModelPicker by mutableStateOf(false)
        private set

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
            combine(settingsRepository.localLlmAddress, settingsRepository.selectedProviderId, ::Pair)
                .collectLatest { (localAddress, selectedId) ->
                    availableProviders.clear()
                    availableProviders.addAll(listOf(
                        LlmProvider("gemini", "Gemini (Online)", LlmProviderType.GEMINI),
                        LlmProvider("local", "LM Studio (Local)", LlmProviderType.LOCAL_LM_STUDIO, baseUrl = localAddress)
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

                    // Fetch models for the selected provider
                    try {
                        val provider = selectedProvider
                        if (provider == null || !supportsProvider(provider)) return@collectLatest
                        val local = localModelRepository
                        if (selectedProvider?.type == LlmProviderType.ON_DEVICE && local != null) {
                            local.discoverLocalModels()
                            combine(local.availableModels, local.activeModel, ::Pair).collect { (models, active) ->
                                modelLabels = models.associate { it.id to it.name }
                                availableModels.clear()
                                availableModels.addAll(models.map { it.id })
                                selectedModel = active?.id
                            }
                        } else {
                            loadRemoteModels(selectedId)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        generationError = error.message ?: "Could not load models for this provider."
                    }
                }
        }
    }

    /** Applies the saved remote-model order and selection for the current provider. */
    private suspend fun loadRemoteModels(providerId: String) {
        val models = llmService?.getAvailableModels() ?: emptyList()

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
        availableModels.addAll(filteredModels)

        // Set selected model from repository or default
        val savedModel = settingsRepository.selectedModel.first()
        selectedModel = savedModel?.takeIf { it in filteredModels } ?: filteredModels.firstOrNull()
    }

    /**
     * Selects a new model and saves the preference.
     */
    fun onModelSelect(model: String) {
        viewModelScope.launch {
            if (selectedProvider?.type == LlmProviderType.ON_DEVICE) {
                localModelRepository?.setActiveModel(model)
            } else {
                settingsRepository.saveSelectedModel(model)
                selectedModel = model
            }
            showModelPicker = false
        }
    }

    fun toggleModelPicker() {
        showModelPicker = !showModelPicker
    }

    /**
     * Selects a new LLM provider and saves the preference.
     */
    fun onProviderSelect(provider: LlmProvider) {
        if (!supportsProvider(provider)) return
        viewModelScope.launch {
            generationError = null
            settingsRepository.saveSelectedProviderId(provider.id)
            showProviderPicker = false
        }
    }

    /**
     * Toggles the visibility of the provider picker menu.
     */
    fun toggleProviderPicker() {
        showProviderPicker = !showProviderPicker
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
        readAloud.stop()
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
            stopMessage()
            readAloud.stop()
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
        readAloud.stop()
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
        readAloud.stop()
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

    fun attachImage(sessionId: String, image: ChatImage) {
        if (sessionId != currentSessionId || !capabilities.value.supportsImages) return
        runChatCommand {
            draftLock.withLock {
                if (sessionId != currentSessionId) return@withLock
                val previous = _composer.value
                val saved = chatRepository.saveDraft(previous.copy(revision = newChatId()), image)
                if (sessionId != currentSessionId) return@withLock
                val newest = _composer.value
                if (newest.revision == previous.revision) {
                    pendingDrafts.remove(sessionId)
                    _composer.value = saved
                } else {
                    queueDraft(newest.copy(attachmentId = saved.attachmentId, revision = newChatId()))
                }
            }
        }
    }

    fun removeImage() = queueDraft(_composer.value.copy(attachmentId = null, revision = newChatId()))

    fun sendMessage() {
        val editing = editMessage
        val draft = _composer.value
        if (editing != null) {
            if (_editText.value.isNotBlank() || editing.hasImage) {
                startGeneration(draft.copy(text = _editText.value), editId = editing.id)
            }
        } else if (draft.text.isNotBlank() || draft.attachmentId != null) {
            startGeneration(draft)
        }
    }

    private fun startGeneration(draft: ChatDraft, editId: Long? = null, replyTo: Long? = null) {
        val service = llmService ?: return
        if (isSending || summarizingSession != null || providerIssue != null) return
        readAloud.stop()
        val previous = generationJob
        val sessionId = draft.sessionId
        val turn = ++generation
        val tools = visualToolsForTurn(turn, sessionId)
        val modelId = selectedModel
        val providerId = selectedProvider?.id
        val modelCapabilities = capabilities.value
        generationError = null
        isSending = true
        _metrics.value = ChatTurnMetrics(
            contextLimit = modelCapabilities.contextLimit, providerId = providerId, modelId = modelId
        )
        updateAvatarState(AvatarChatState(phase = AvatarPhase.Thinking))

        generationJob = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val response = StringBuilder()
            var attempt: ChatAttempt? = null
            var flush: Job? = null
            var status = ReplyStatus.INTERRUPTED
            var firstText = false
            var acceptedAction = false
            var terminal: LlmTurnEvent.Finished? = null
            var requestStart: TimeMark? = null
            fun publish() {
                if (generation == turn && currentSessionId == sessionId) {
                    attempt?.let { _liveReply.value = LiveChatReply(it.replyId, response.toString()) }
                }
            }
            try {
                initialized.await()
                previous?.join()
                flushPendingDrafts()
                draftLock.withLock {
                    ensureActive()
                    withContext(NonCancellable) {
                        attempt = chatRepository.startAttempt(draft, editId, replyTo)
                        if (currentSessionId == sessionId) {
                            if (editId != null && editMessage?.id == editId) cancelEdit()
                            if (editId == null && replyTo == null && _composer.value.revision == draft.revision) {
                                _composer.value = blankDraft(sessionId)
                            }
                        }
                    }
                }
                val started = requireNotNull(attempt)
                ensureActive()
                val context = chatRepository.contextBefore(started.prompt)
                val request = LlmTurnRequest(
                    started.prompt.message, context.map { it.toDomain() }, tools, providerId, modelId,
                    image = chatRepository.image(started.prompt),
                    historyImages = context.mapNotNull { row -> chatRepository.image(row)?.let { row.id to it } }.toMap(),
                    reportUsage = true
                )
                val fitted = service.fitContext(request, modelCapabilities.contextLimit, replyReserve = 512)
                if (fitted.trimmed) {
                    _metrics.update { it.copy(firstIncludedMessageId = fitted.request.history.firstOrNull()?.id ?: started.prompt.id) }
                }
                val startedAt = TimeSource.Monotonic.markNow()
                requestStart = startedAt
                service.streamTurn(fitted.request).collect { event ->
                    ensureActive()
                    when (event) {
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
                        is LlmTurnEvent.Finished -> terminal = event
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
                if (generation == turn && currentSessionId == sessionId) {
                    generationError = error.message ?: "Could not generate a reply."
                }
            } finally {
                flush?.cancel()
                val finalText = response.toString().takeIf { it.isNotBlank() }.orEmpty()
                if (firstText && currentSessionId == sessionId) {
                    val replyId = attempt?.replyId
                    if (replyId != null && (generation == turn || _liveReply.value?.id == replyId)) {
                        _liveReply.value = LiveChatReply(replyId, finalText)
                    }
                }
                try {
                    withContext(NonCancellable) {
                        attempt?.let { chatRepository.finish(sessionId, it.replyId, finalText, status) }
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
                                outputLimitReached = terminal?.outputLimitReached == true
                            )
                        }
                        if (_timeline.value.any { it.id == attempt?.replyId && it.status != ReplyStatus.GENERATING }) {
                            _liveReply.value = null
                        }
                        updateAvatarState(avatarState.copy(phase = AvatarPhase.Idle))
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
