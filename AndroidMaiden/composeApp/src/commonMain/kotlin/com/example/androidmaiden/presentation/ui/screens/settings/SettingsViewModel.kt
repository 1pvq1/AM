package com.example.androidmaiden.presentation.ui.screens.settings

import com.example.androidmaiden.presentation.privacy.FileAliases
import com.example.androidmaiden.domain.model.DisplayOption
import com.example.androidmaiden.domain.model.DeveloperDisplaySettings
import androidx.lifecycle.viewModelScope
import com.example.androidmaiden.domain.service.SttEngine
import com.example.androidmaiden.domain.service.VoicePreferences
import com.example.androidmaiden.domain.service.TodoReminderScheduler
import com.example.androidmaiden.domain.service.UnsupportedTodoReminderScheduler
import com.example.androidmaiden.domain.service.SpeechEngine
import com.example.androidmaiden.domain.service.SYSTEM_SPEECH_ENGINE
import com.example.androidmaiden.data.repository.SettingsRepository
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.model.AppThemeType
import com.example.androidmaiden.domain.model.ButtonDisplayStyle
import com.example.androidmaiden.domain.model.ThemeMode
import com.example.androidmaiden.presentation.viewmodel.BaseViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

/**
 * ViewModel for managing global application settings and UI control appearance preferences.
 *
 * @param repository The central settings repository backing DataStore preferences.
 */
class SettingsViewModel(
    private val repository: SettingsRepository,
    private val speechEngine: SpeechEngine? = null,
    private val reminders: TodoReminderScheduler = UnsupportedTodoReminderScheduler,
    private val stt: SttEngine? = null
) : BaseViewModel() {

    val downloadDays = repository.downloadDays.stateIn(viewModelScope, SharingStarted.Eagerly, 180)

    fun setDownloadDays(days: Int) {
        viewModelScope.launch { repository.saveDownloadDays(days) }
    }

    val voicePreferences = repository.voicePreferences.stateIn(viewModelScope, SharingStarted.Eagerly, VoicePreferences())
    fun recognitionEngines() = stt?.engines().orEmpty()
    fun setVoicePreferences(value: VoicePreferences) {
        viewModelScope.launch { repository.saveVoicePreferences(value) }
    }

    val reminderDelivery = reminders.delivery

    fun refreshReminderDelivery() = reminders.refreshDelivery()

    fun manageReminders() = reminders.requestDelivery()

    val chatSpeechEngine = repository.chatSpeechEngine
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SYSTEM_SPEECH_ENGINE)

    fun availableSpeechEngines() = speechEngine?.engines().orEmpty()

    /** The preview composition owns cancellation, including navigation and engine changes. */
    internal suspend fun playSpeechSample(engineId: String, text: String) {
        val session = checkNotNull(speechEngine).open(engineId)
        try {
            session.speak(text).collect()
        } finally {
            session.close()
        }
    }

    fun setChatSpeechEngine(id: String) {
        if (availableSpeechEngines().any { it.id == id }) {
            viewModelScope.launch { repository.saveChatSpeechEngine(id) }
        }
    }

    val appIcon = repository.appIcon.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppIcon.ORIGINAL)

    val themeMode: StateFlow<ThemeMode> = repository.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ThemeMode.SYSTEM)

    val themeType: StateFlow<AppThemeType> = repository.themeType
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppThemeType.DEFAULT)

    val useDynamicColor: StateFlow<Boolean> = repository.useDynamicColor
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val buttonDisplayStyle: StateFlow<ButtonDisplayStyle> = repository.buttonDisplayStyle
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ButtonDisplayStyle.ICON_ONLY)

    val apiKey: StateFlow<String> = combine(
        repository.selectedProviderId,
        repository.geminiApiKey,
        repository.openaiApiKey,
        repository.customProviderApiKey
    ) { providerId, gemini, openai, custom ->
        when (providerId) {
            "gemini" -> gemini
            "openai" -> openai
            "custom" -> custom
            else -> ""
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    val localLlmAddress: StateFlow<String> = repository.localLlmAddress
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    val selectedModel: StateFlow<String?> = repository.selectedModel
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val useMatureMarkdown: StateFlow<Boolean> = repository.useMatureMarkdown
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val chatDisplaySettings: StateFlow<ChatDisplaySettings> = repository.chatDisplaySettings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ChatDisplaySettings())

    // Survives Android activity recreation without writing any real paths to saved state.
    private val inactiveAliases = FileAliases()
    private var protectedAliases: FileAliases? = null
    internal fun aliases(enabled: Boolean): FileAliases {
        if (!enabled) {
            protectedAliases = null
            return inactiveAliases
        }
        return protectedAliases ?: FileAliases().also { protectedAliases = it }
    }

    val developerDisplay: StateFlow<DeveloperDisplaySettings?> = repository.developerDisplay
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setDisplayOption(option: DisplayOption, enabled: Boolean) {
        viewModelScope.launch { repository.saveDisplayOption(option, enabled) }
    }

    val chatDeveloperMode: StateFlow<Boolean> = repository.chatDeveloperMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    fun setChatDeveloperMode(enabled: Boolean) {
        viewModelScope.launch { repository.saveChatDeveloperMode(enabled) }
    }

    fun setChatViewMode(mode: ChatViewMode) {
        viewModelScope.launch { repository.saveChatViewMode(mode) }
    }

    fun setChatReadingStyle(anchored: Boolean) {
        viewModelScope.launch { repository.saveAnchoredChat(anchored) }
    }

    fun setChatBackground(background: ChatBackground) {
        viewModelScope.launch { repository.saveChatBackground(background) }
    }

    /**
     * Observable configuration state for UI controls appearance customization.
     */
    val controlAppearanceConfig: StateFlow<ControlAppearanceConfig> = repository.controlAppearanceConfig
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ControlAppearanceConfig())

    /** Applies and saves the app icon choice. */
    fun setAppIcon(icon: AppIcon) {
        viewModelScope.launch { repository.saveAppIcon(icon) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { repository.saveThemeMode(mode) }
    }

    fun setThemeType(type: AppThemeType) {
        viewModelScope.launch { repository.saveThemeType(type) }
    }

    fun setUseDynamicColor(use: Boolean) {
        viewModelScope.launch { repository.saveUseDynamicColor(use) }
    }

    fun setButtonDisplayStyle(style: ButtonDisplayStyle) {
        viewModelScope.launch { repository.saveButtonDisplayStyle(style) }
    }

    fun setApiKey(key: String) {
        viewModelScope.launch {
            val providerId = repository.selectedProviderId.first()
            when (providerId) {
                "gemini" -> repository.saveGeminiApiKey(key)
                "openai" -> repository.saveOpenAiApiKey(key)
                "custom" -> repository.saveCustomProviderApiKey(key)
            }
        }
    }

    fun setLocalLlmAddress(address: String) {
        viewModelScope.launch { repository.saveLocalLlmAddress(address) }
    }

    fun setSelectedModel(model: String) {
        viewModelScope.launch { repository.saveSelectedModel(model) }
    }

    fun setUseMatureMarkdown(use: Boolean) {
        viewModelScope.launch { repository.saveUseMatureMarkdown(use) }
    }

    /**
     * Updates the breadcrumb separator symbol preference.
     */
    fun setFileHeaderPosition(position: FileHeaderPosition) {
        viewModelScope.launch { repository.saveFileHeaderPosition(position) }
    }

    fun setBreadcrumbSeparator(separator: BreadcrumbSeparator) {
        viewModelScope.launch { repository.saveBreadcrumbSeparator(separator) }
    }

    /**
     * Updates the breadcrumb maximum visible segments preference.
     */
    fun setBreadcrumbMaxSegments(maxSegments: BreadcrumbMaxSegments) {
        viewModelScope.launch { repository.saveBreadcrumbMaxSegments(maxSegments) }
    }

    /**
     * Updates the breadcrumb root segment display label preference.
     */
    fun setBreadcrumbRootLabel(label: BreadcrumbRootLabel) {
        viewModelScope.launch { repository.saveBreadcrumbRootLabel(label) }
    }

    /**
     * Updates the file item content description display mode preference.
     */
    fun setFileItemDescriptionMode(mode: FileItemDescriptionMode) {
        viewModelScope.launch { repository.saveFileItemDescriptionMode(mode) }
    }

    /**
     * Updates the file item icon style preference.
     */
    fun setFileItemIconStyle(style: FileItemIconStyle) {
        viewModelScope.launch { repository.saveFileItemIconStyle(style) }
    }

    /**
     * Updates whether file item metadata details (timestamp and size/count) are shown.
     */
    fun setFileItemShowDetails(show: Boolean) {
        viewModelScope.launch { repository.saveFileItemShowDetails(show) }
    }

    /**
     * Updates the system hidden files filter mode preference.
     */
    fun setHiddenFilterMode(mode: HiddenFilterMode) {
        viewModelScope.launch { repository.saveHiddenFilterMode(mode) }
    }
}
