package com.example.androidmaiden.presentation.ui.screens.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.adaptive.LocalWindowSizeClass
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
    val apiKey by settingsViewModel.apiKey.collectAsState()
    val localLlmAddress by settingsViewModel.localLlmAddress.collectAsState()
    val useMatureMarkdown by settingsViewModel.useMatureMarkdown.collectAsState()
    val chatDisplay by settingsViewModel.chatDisplaySettings.collectAsState()
    val chatDeveloperMode by settingsViewModel.chatDeveloperMode.collectAsState()

    val networkUiState by advancedLlmViewModel.uiState.collectAsState()
    
    var selectedSection by rememberSaveable { mutableStateOf(SettingsSection.APPEARANCE) }
    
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
        apiKey = apiKey,
        onApiKeyChange = settingsViewModel::setApiKey,
        localLlmAddress = localLlmAddress,
        onLocalLlmAddressChange = settingsViewModel::setLocalLlmAddress,
        useMatureMarkdown = useMatureMarkdown,
        onMatureMarkdownToggle = settingsViewModel::setUseMatureMarkdown,
        networkUiState = networkUiState,
        onOnlineCheckUrlChange = advancedLlmViewModel::onOnlineCheckUrlChange,
        checkOnlineConnection = advancedLlmViewModel::checkOnlineConnection,
        checkLocalLlmConnection = advancedLlmViewModel::checkLocalLlmConnection,
        onNavigateToAdvancedLlmSettings = onNavigateToAdvancedLlmSettings,
        onNavigateToControlAppearance = onNavigateToControlAppearance,
        chatDisplayContent = {
            val selectedSpeechEngine by settingsViewModel.chatSpeechEngine.collectAsState()
            ChatPersonalizationSettingsGroup(
                speechEngine = selectedSpeechEngine,
                speechEngines = settingsViewModel.availableSpeechEngines(),
                onSpeechEngineChange = settingsViewModel::setChatSpeechEngine,
                settings = chatDisplay,
                onViewChange = settingsViewModel::setChatViewMode,
                onReadingStyleChange = settingsViewModel::setChatReadingStyle,
                onBackgroundChange = settingsViewModel::setChatBackground,
                onRichMarkdownChange = settingsViewModel::setUseMatureMarkdown
            )
        },
        developerContent = {
            ChatDeveloperSettingsGroup(
                enabled = chatDeveloperMode,
                onEnabledChange = settingsViewModel::setChatDeveloperMode
            )
        }
    )
}

@Preview(showBackground = true)
@Composable
fun SettingsScreenPreview() {
    SettingsContent(
        isWide = true,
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
        useMatureMarkdown = true,
        onMatureMarkdownToggle = { },
        networkUiState = AdvancedLlmSettingsUiState(),
        onOnlineCheckUrlChange = { },
        checkOnlineConnection = { },
        checkLocalLlmConnection = { },
        onNavigateToAdvancedLlmSettings = { },
        onNavigateToControlAppearance = { }
    )
}
