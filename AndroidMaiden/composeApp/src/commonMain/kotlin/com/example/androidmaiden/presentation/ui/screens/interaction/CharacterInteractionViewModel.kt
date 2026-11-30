package com.example.androidmaiden.presentation.ui.screens.interaction

import androidx.compose.runtime.*
import androidx.lifecycle.viewModelScope
import com.example.androidmaiden.core.experimental.time.TimeProvider
import com.example.androidmaiden.domain.model.ChatViewMode
import com.example.androidmaiden.domain.model.Sender
import com.example.androidmaiden.data.network.*
import com.example.androidmaiden.data.repository.*
import com.example.androidmaiden.data.local.ChatSession
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.domain.repository.*
import com.example.androidmaiden.presentation.viewmodel.BaseViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.Json

/**
 * ViewModel for managing the character interaction screen state and logic.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CharacterInteractionViewModel(
    private val settingsRepository: SettingsRepository,
    private val chatRepository: ChatRepository,
    private val timeProvider: TimeProvider,
    private val llmService: LlmService? = null,
    private val localModelRepository: LocalModelRepository? = null,
    private val localInference: LocalInferenceControls? = null,
    profiles: LocalModelProfiles? = null
) : BaseViewModel() {
    
    var currentSessionId by mutableStateOf("default-session")
        private set
    
    private val _allSessions = mutableStateListOf<ChatSession>()
    val allSessions: List<ChatSession> get() = _allSessions

    var viewMode by mutableStateOf(ChatViewMode.REGULAR)
        private set

    var isFullScreen by mutableStateOf(false)
        private set

    var text by mutableStateOf("")
        private set

    var isSending by mutableStateOf(false)
        private set

    var avatarState by mutableStateOf(AvatarChatState())
        private set

    var showProviderPicker by mutableStateOf(false)
        private set

    private val _chatHistory = mutableStateListOf<ChatMessage>()
    val chatHistory: List<ChatMessage>
        get() = streamingReply?.let { _chatHistory + ChatMessage(it, Sender.CHARACTER) } ?: _chatHistory
    private var streamingReply by mutableStateOf<String?>(null)
    private var generationJob: Job? = null
    private var replyCount = 0L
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

    var tokenUsage by mutableStateOf(0f) // 0.0 to 1.0
        private set

    var showModelPicker by mutableStateOf(false)
        private set

    init {
        // Load all sessions
        chatRepository.getAllSessions()
            .onEach { sessions ->
                _allSessions.clear()
                _allSessions.addAll(sessions)
            }
            .launchIn(viewModelScope)

        // Reactively load messages when currentSessionId changes
        snapshotFlow { currentSessionId }
            .flatMapLatest { sessionId ->
                chatRepository.getMessagesForSession(sessionId)
            }
            .onEach { messages ->
                updateChatHistory(messages)
            }
            .launchIn(viewModelScope)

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

    /**
     * Starts a new chat session.
     */
    fun createNewSession() {
        stopMessage()
        generationError = null
        val newId = "session_${timeProvider.nowMillis()}"
        currentSessionId = newId
    }

    /**
     * Selects an existing chat session.
     */
    fun onSessionSelect(session: ChatSession) {
        if (currentSessionId != session.id) stopMessage()
        generationError = null
        currentSessionId = session.id
    }

    /**
     * Deletes a chat session.
     */
    fun deleteSession(session: ChatSession) {
        if (currentSessionId == session.id) stopMessage()
        viewModelScope.launch {
            chatRepository.deleteSession(session.id)
            if (currentSessionId == session.id) {
                currentSessionId = _allSessions.firstOrNull()?.id ?: "default-session"
            }
        }
    }

    /**
     * Renames a chat session.
     */
    fun renameSession(session: ChatSession, newTitle: String) {
        viewModelScope.launch {
            // Placeholder: In a real app, update the session title in ChatRepository
            println("Renaming session ${session.id} to $newTitle")
        }
    }

    /**
     * Pins or unpins a chat session.
     */
    fun togglePinSession(session: ChatSession) {
        viewModelScope.launch {
            // Placeholder: In a real app, update the pinned status in ChatRepository
            println("Toggling pin for session ${session.id}")
        }
    }

    /**
     * Initializes the chat history with starting messages.
     */
    fun initChat(initialMessages: List<ChatMessage>) {
        if (_chatHistory.isEmpty()) {
            _chatHistory.addAll(initialMessages)
        }
    }

    /**
     * Changes the current chat view mode.
     */
    fun onViewModeChange(newMode: ChatViewMode) {
        viewMode = newMode
    }

    /**
     * Toggles full screen mode and notifies the caller.
     */
    fun onFullScreenToggle(onToggle: (Boolean) -> Unit) {
        isFullScreen = !isFullScreen
        onToggle(isFullScreen)
    }

    /**
     * Updates the current message text.
     */
    fun onTextChanged(newText: String) {
        text = newText
    }

    /** Saves the prompt and streams a reply independently of Room history updates. */
    fun sendMessage() {
        if (text.isBlank() || isSending) return
        val service = llmService ?: return
        val userText = text
        val sessionId = currentSessionId
        text = ""
        generationError = null
        isSending = true
        avatarState = AvatarChatState(phase = AvatarPhase.Thinking)

        // Enter the cleanup block before Stop or a session change can cancel this job.
        generationJob = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val fullResponse = StringBuilder()
            try {
                // Prepare history for LLM before saving the new user message.
                val history = chatRepository.getMessagesForSession(sessionId).first()
                // Save user message.
                chatRepository.saveMessage(sessionId, userText, Sender.USER)
                service.generateContentStream(userText, history).collect { chunk ->
                    ensureActive()
                    // Update UI in real time without modifying messages emitted by Room.
                    fullResponse.append(chunk)
                    streamingReply = fullResponse.toString()
                    if (avatarState.phase == AvatarPhase.Thinking && chunk.isNotBlank()) {
                        avatarState = AvatarChatState(AvatarPhase.Responding, ++replyCount)
                    }
                }
                // Save the completed character response.
                ensureActive()
                check(fullResponse.isNotBlank()) { "The model returned an empty reply." }
                chatRepository.saveMessage(sessionId, fullResponse.toString(), Sender.CHARACTER)
                if (currentSessionId == sessionId) {
                    updateChatHistory(chatRepository.getMessagesForSession(sessionId).first())
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (currentSessionId == sessionId) {
                    generationError = error.message ?: "Could not generate a reply."
                }
            } finally {
                streamingReply = null
                avatarState = avatarState.copy(phase = AvatarPhase.Idle)
                isSending = false
            }
        }
    }

    /** Cancels the live reply and leaves the saved user prompt in history. */
    fun stopMessage() {
        streamingReply = null
        avatarState = AvatarChatState()
        generationJob?.cancel()
    }

    /** Replaces the persisted message snapshot for the visible session. */
    private fun updateChatHistory(messages: List<ChatMessage>) {
        _chatHistory.clear()
        _chatHistory.addAll(messages)
    }
}
