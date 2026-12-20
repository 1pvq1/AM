package com.example.androidmaiden.presentation.ui.screens.settings

import com.example.androidmaiden.presentation.privacy.LocalDeveloperDisplay
import com.example.androidmaiden.presentation.ui.screens.settings.llm.source
import com.example.androidmaiden.presentation.ui.screens.settings.llm.currentModel
import com.example.androidmaiden.presentation.ui.screens.settings.llm.keyFor
import com.example.androidmaiden.presentation.ui.screens.settings.llm.readiness
import com.example.androidmaiden.presentation.ui.screens.settings.llm.device
import com.example.androidmaiden.presentation.ui.screens.settings.llm.LocalModelViewModel
import com.example.androidmaiden.domain.model.ChatViewMode
import com.example.androidmaiden.domain.service.TodoReminderDelivery
import com.example.androidmaiden.presentation.ui.screens.settings.general.LocalAppLanguageSelection
import com.example.androidmaiden.presentation.ui.screens.settings.general.nativeName
import com.example.androidmaiden.presentation.ui.theme.isDynamicColorSupported
import com.example.androidmaiden.presentation.ui.screens.settings.appearance.displayName
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.androidmaiden.presentation.ui.screens.settings.general.NotificationsSettingsGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.adaptive.LocalWindowSizeClass
import com.example.androidmaiden.presentation.ui.adaptive.WindowSizeCategory
import com.example.androidmaiden.domain.model.AppThemeType
import com.example.androidmaiden.domain.model.ButtonDisplayStyle
import com.example.androidmaiden.domain.model.ThemeMode
import com.example.androidmaiden.presentation.ui.screens.settings.appearance.ChatDeveloperSettingsGroup
import com.example.androidmaiden.presentation.ui.screens.settings.appearance.ChatPersonalizationSettingsGroup
import com.example.androidmaiden.presentation.ui.screens.settings.llm.AdvancedLlmSettingsUiState
import com.example.androidmaiden.presentation.ui.screens.settings.llm.AdvancedLlmSettingsViewModel
import com.example.androidmaiden.presentation.ui.screens.settings.llm.rememberAdvancedLlmSettingsViewModel
import org.jetbrains.compose.ui.tooling.preview.Preview
import org.koin.compose.viewmodel.koinViewModel

/**
 * Enum representing different sections of the settings.
 */
enum class SettingsSection(val titleResId: String, val icon: ImageVector) {
    APPEARANCE("settings_appearance_title", Icons.Default.Palette),
    LANGUAGE("settings_language_title", Icons.Default.Language),
    CHAT("settings_chat_personalization_title", Icons.Default.Forum),
    NETWORK("settings_network_title", Icons.Default.NetworkCheck),
    LLM("settings_llm_title", Icons.Default.SmartToy),
    FILES("file_management", Icons.Default.Folder),
    NOTIFICATIONS("settings_notifications_title", Icons.Default.Notifications),
    DEVELOPER("settings_developer_title", Icons.Default.BugReport),
    ABOUT("settings_about_title", Icons.Default.Info)
}

/**
 * Enum representing supported application languages.
 */
enum class Language(val stringResId: String, val tag: String) {
    FOLLOW_SYSTEM("settings_language_system", "system"),
    ENGLISH("settings_language_english", "en"),
    CHINESE("settings_language_chinese", "zh"),
    RUSSIAN("settings_language_russian", "ru"),
    FRENCH("settings_language_french", "fr"),
    ARABIC("settings_language_arabic", "ar");

    /**
     * Returns the localized display name for the language.
     */
    @Composable
    fun getDisplayName(): String {
        return stringResource(id = this.stringResId)
    }
}

/**
 * The Stateful Entry Point for the Settings screen.
 */
@Composable
fun SettingsScreen(
    onNavigateToAdvancedLlmSettings: () -> Unit,
    onNavigateToControlAppearance: () -> Unit = {},
    settingsViewModel: SettingsViewModel = koinViewModel(),
    advancedLlmViewModel: AdvancedLlmSettingsViewModel = rememberAdvancedLlmSettingsViewModel()
) {
    val themeMode by settingsViewModel.themeMode.collectAsState()
    val themeType by settingsViewModel.themeType.collectAsState()
    val useDynamicColor by settingsViewModel.useDynamicColor.collectAsState()
    val buttonDisplayStyle by settingsViewModel.buttonDisplayStyle.collectAsState()
    val days by settingsViewModel.downloadDays.collectAsState()
    val chatDisplay by settingsViewModel.chatDisplaySettings.collectAsState()
    val display = LocalDeveloperDisplay.current

    val networkUiState by advancedLlmViewModel.uiState.collectAsState()
    
    var selectedSection by rememberSaveable { mutableStateOf<SettingsSection?>(null) }
    val delivery by settingsViewModel.reminderDelivery.collectAsStateWithLifecycle()
    val local = if (networkUiState.device) koinViewModel<LocalModelViewModel>().uiState.collectAsState().value else null
    val model = if (local != null) local.activeModel?.name else networkUiState.currentModel
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { settingsViewModel.refreshReminderDelivery() }
    
    val windowSizeClass = LocalWindowSizeClass.current

    SettingsAdaptiveCoordinator(
        windowSizeClass = windowSizeClass,
        selectedSection = selectedSection,
        onSectionSelect = { selectedSection = it },
        themeMode = themeMode,
        onThemeModeChange = settingsViewModel::setThemeMode,
        themeType = themeType,
        onThemeTypeChange = settingsViewModel::setThemeType,
        useDynamicColor = useDynamicColor,
        onDynamicColorChange = settingsViewModel::setUseDynamicColor,
        buttonDisplayStyle = buttonDisplayStyle,
        onButtonDisplayStyleChange = settingsViewModel::setButtonDisplayStyle,
        apiKey = networkUiState.keyFor(networkUiState.provider),
        onApiKeyChange = when (networkUiState.provider) {
            "local" -> advancedLlmViewModel::onLocalApiKeyChange
            "openai" -> advancedLlmViewModel::onOpenAiApiKeyChange
            "custom" -> advancedLlmViewModel::onCustomProviderApiKeyChange
            "gemini" -> advancedLlmViewModel::onGeminiApiKeyChange
            else -> settingsViewModel::setApiKey
        },
        localLlmAddress = networkUiState.localLlmAddress,
        onLocalLlmAddressChange = advancedLlmViewModel::onLocalLlmAddressChange,
        networkUiState = networkUiState.copy(selected = model, deviceState = local?.readiness ?: networkUiState.deviceState),
        checkProvider = advancedLlmViewModel::checkProvider,
        chooseModel = advancedLlmViewModel::chooseModel,
        onOnlineCheckUrlChange = advancedLlmViewModel::onOnlineCheckUrlChange,
        checkOnlineConnection = advancedLlmViewModel::checkOnlineConnection,
        checkPreset = advancedLlmViewModel::checkPreset,
        checkLocalLlmConnection = advancedLlmViewModel::checkLocalLlmConnection,
        onNavigateToAdvancedLlmSettings = onNavigateToAdvancedLlmSettings,
        onNavigateToControlAppearance = onNavigateToControlAppearance,
        summary = { section ->
            when (section) {
                SettingsSection.APPEARANCE -> {
                    val mode = stringResource(when (themeMode) {
                        ThemeMode.SYSTEM -> "settings_appearance_theme_system"
                        ThemeMode.LIGHT -> "settings_appearance_theme_light"
                        ThemeMode.DARK -> "settings_appearance_theme_dark"
                    })
                    val palette = if (useDynamicColor && isDynamicColorSupported) {
                        stringResource("settings_appearance_dynamic_color")
                    } else themeType.displayName()
                    "$mode · $palette"
                }
                SettingsSection.LANGUAGE -> {
                    val language = LocalAppLanguageSelection.current?.language ?: Language.FOLLOW_SYSTEM
                    language.nativeName ?: language.getDisplayName()
                }
                SettingsSection.CHAT -> stringResource(if (chatDisplay.viewMode == ChatViewMode.REGULAR) "chat_regular_view" else "chat_virtual_view")
                SettingsSection.NETWORK -> stringResource(if (networkUiState.isCheckingOnline || networkUiState.isCheckingLocalLlm)
                    "settings_busy" else "settings_network_check_connectivity_button")
                SettingsSection.LLM -> listOfNotNull(networkUiState.source, model?.takeIf { it.isNotBlank() }).joinToString(" · ")
                SettingsSection.FILES -> stringResource("settings_download_age_summary", days)
                SettingsSection.NOTIFICATIONS -> stringResource(when (delivery) {
                    TodoReminderDelivery.AVAILABLE -> "settings_on"
                    TodoReminderDelivery.BLOCKED -> "settings_off"
                    TodoReminderDelivery.UNSUPPORTED -> "settings_unavailable"
                })
                SettingsSection.DEVELOPER -> stringResource(when {
                    display.privacy.enabled -> "dev_protected"
                    display.developer -> "settings_on"
                    else -> "settings_off"
                })
                SettingsSection.ABOUT -> stringResource("settings_about_app_version")
            }
        },
        chatDisplayContent = {
            val selectedSpeechEngine by settingsViewModel.chatSpeechEngine.collectAsState()
            ChatPersonalizationSettingsGroup(
                voice = settingsViewModel.voicePreferences.collectAsState().value,
                recognitionEngines = settingsViewModel.recognitionEngines(),
                changeVoice = settingsViewModel::setVoicePreferences,
                speechEngine = selectedSpeechEngine,
                playSample = settingsViewModel::playSpeechSample,
                speechEngines = settingsViewModel.availableSpeechEngines(),
                onSpeechEngineChange = settingsViewModel::setChatSpeechEngine,
                settings = chatDisplay,
                onViewChange = settingsViewModel::setChatViewMode,
                onReadingStyleChange = settingsViewModel::setChatReadingStyle,
                onBackgroundChange = settingsViewModel::setChatBackground,
                onRichMarkdownChange = settingsViewModel::setUseMatureMarkdown
            )
        },
        fileSettings = { DownloadAgeSetting(days, settingsViewModel::setDownloadDays) },
        notificationContent = {
            NotificationsSettingsGroup(delivery, settingsViewModel::manageReminders)
        },
        developerContent = {
            ChatDeveloperSettingsGroup(
                display = display,
                onChange = settingsViewModel::setDisplayOption,
                onEnabledChange = settingsViewModel::setChatDeveloperMode
            )
        }
    )
}

@Preview(showBackground = true)
@Composable
fun SettingsScreenPreview() {
    SettingsContent(
        widthCategory = WindowSizeCategory.Compact,
        selectedSection = SettingsSection.APPEARANCE,
        onSectionSelect = { },
        themeMode = ThemeMode.SYSTEM,
        onThemeModeChange = { },
        themeType = AppThemeType.DEFAULT,
        onThemeTypeChange = { },
        useDynamicColor = true,
        onDynamicColorChange = { },
        buttonDisplayStyle = ButtonDisplayStyle.ICON_ONLY,
        onButtonDisplayStyleChange = { },
        apiKey = "preview-api-key",
        onApiKeyChange = { },
        localLlmAddress = "http://localhost:1234/v1",
        onLocalLlmAddressChange = { },
        networkUiState = AdvancedLlmSettingsUiState(),
        onOnlineCheckUrlChange = { },
        checkOnlineConnection = { },
        checkLocalLlmConnection = { },
        onNavigateToAdvancedLlmSettings = { },
        onNavigateToControlAppearance = { }
    )
}
