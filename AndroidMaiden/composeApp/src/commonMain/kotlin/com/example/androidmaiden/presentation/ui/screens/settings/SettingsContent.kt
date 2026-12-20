package com.example.androidmaiden.presentation.ui.screens.settings

import androidx.compose.runtime.Composable
import com.example.androidmaiden.presentation.ui.screens.settings.appearance.AppearanceSettingsGroup
import com.example.androidmaiden.presentation.ui.screens.settings.appearance.ChatDeveloperSettingsGroup
import com.example.androidmaiden.presentation.ui.screens.settings.appearance.ChatPersonalizationSettingsGroup
import com.example.androidmaiden.presentation.ui.screens.settings.general.LanguageSettingsGroup
import com.example.androidmaiden.presentation.ui.screens.settings.general.NetworkSettingsContent
import com.example.androidmaiden.presentation.ui.screens.settings.general.NotificationsSettingsGroup
import com.example.androidmaiden.presentation.ui.screens.settings.llm.AdvancedLlmSettingsUiState
import com.example.androidmaiden.presentation.ui.screens.settings.llm.NetworkProbe
import com.example.androidmaiden.presentation.ui.screens.settings.llm.LlmSettingsContent
import com.example.androidmaiden.presentation.ui.adaptive.WindowSizeCategory
import com.example.androidmaiden.domain.model.AppThemeType
import com.example.androidmaiden.domain.model.ButtonDisplayStyle
import com.example.androidmaiden.domain.model.ThemeMode

/**
 * The Stateless UI for the Settings screen.
 */
@Composable
fun SettingsContent(
    widthCategory: WindowSizeCategory,
    selectedSection: SettingsSection?,
    onSectionSelect: (SettingsSection?) -> Unit,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    themeType: AppThemeType,
    onThemeTypeChange: (AppThemeType) -> Unit,
    useDynamicColor: Boolean,
    onDynamicColorChange: (Boolean) -> Unit,
    buttonDisplayStyle: ButtonDisplayStyle,
    onButtonDisplayStyleChange: (ButtonDisplayStyle) -> Unit,
    apiKey: String,
    onApiKeyChange: (String) -> Unit,
    localLlmAddress: String,
    onLocalLlmAddressChange: (String) -> Unit,
    networkUiState: AdvancedLlmSettingsUiState,
    onOnlineCheckUrlChange: (String) -> Unit,
    checkOnlineConnection: () -> Unit,
    checkLocalLlmConnection: () -> Unit,
    onNavigateToAdvancedLlmSettings: () -> Unit,
    onNavigateToControlAppearance: () -> Unit = {},
    checkProvider: (String) -> Unit = {},
    chooseModel: (String, String) -> Unit = { _, _ -> },
    checkPreset: (NetworkProbe?) -> Unit = {},
    summary: @Composable (SettingsSection) -> String = { "" },
    chatDisplayContent: @Composable () -> Unit = { ChatPersonalizationSettingsGroup() },
    fileSettings: @Composable () -> Unit = { DownloadAgeSetting(180) {} },
    notificationContent: @Composable () -> Unit = { NotificationsSettingsGroup() },
    developerContent: @Composable () -> Unit = { ChatDeveloperSettingsGroup() }
) {
    SettingsBrowser(widthCategory, selectedSection, onSectionSelect, summary = summary) { section ->
        when (section) {
            SettingsSection.APPEARANCE -> {
                AppearanceSettingsGroup(
                    previewThemeMode = themeMode,
                    onThemePreview = onThemeModeChange,
                    currentThemeType = themeType,
                    onThemeTypeChange = onThemeTypeChange,
                    useDynamicColor = useDynamicColor,
                    onDynamicColorChange = onDynamicColorChange,
                    buttonDisplayStyle = buttonDisplayStyle,
                    onButtonDisplayStyleChange = onButtonDisplayStyleChange,
                    onNavigateToControlAppearance = onNavigateToControlAppearance
                )
            }
            SettingsSection.LANGUAGE -> {
                LanguageSettingsGroup()
            }
            SettingsSection.CHAT -> chatDisplayContent()
            SettingsSection.DEVELOPER -> developerContent()
            SettingsSection.NETWORK -> {
                NetworkSettingsContent(
                    uiState = networkUiState,
                    onUrlChange = onOnlineCheckUrlChange,
                    checkConnection = checkOnlineConnection,
                    checkPreset = checkPreset,
                    checkLocalConnection = checkLocalLlmConnection
                )
            }
            SettingsSection.LLM -> {
                LlmSettingsContent(
                    state = networkUiState, checkProvider = checkProvider, chooseModel = chooseModel,
                    apiKey = apiKey,
                    onApiKeyChange = onApiKeyChange,
                    localLlmAddress = localLlmAddress,
                    onLocalLlmAddressChange = onLocalLlmAddressChange,
                    onNavigateToAdvancedLlmSettings = onNavigateToAdvancedLlmSettings,
                )
            }
            SettingsSection.FILES -> fileSettings()
            SettingsSection.NOTIFICATIONS -> {
                notificationContent()
            }
            SettingsSection.ABOUT -> {
                AboutSettingsGroup()
            }
        }
    }
}
