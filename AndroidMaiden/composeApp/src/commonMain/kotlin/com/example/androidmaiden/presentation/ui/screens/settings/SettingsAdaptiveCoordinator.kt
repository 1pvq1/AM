package com.example.androidmaiden.presentation.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import com.example.androidmaiden.presentation.ui.screens.settings.general.NotificationsSettingsGroup
import com.example.androidmaiden.presentation.ui.adaptive.*
import com.example.androidmaiden.domain.model.AppThemeType
import com.example.androidmaiden.domain.model.ButtonDisplayStyle
import com.example.androidmaiden.presentation.ui.screens.settings.appearance.ChatDeveloperSettingsGroup
import com.example.androidmaiden.presentation.ui.screens.settings.appearance.ChatPersonalizationSettingsGroup
import com.example.androidmaiden.domain.model.ThemeMode
import com.example.androidmaiden.presentation.ui.screens.settings.llm.AdvancedLlmSettingsUiState
import com.example.androidmaiden.presentation.ui.screens.settings.llm.NetworkProbe
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import org.jetbrains.compose.ui.tooling.preview.Preview

internal enum class SettingsLayout { LIST, GRID, LIST_DETAIL }

internal val WindowSizeCategory.defaultSettingsLayout: SettingsLayout
    get() = when (this) {
        WindowSizeCategory.Compact -> SettingsLayout.LIST
        WindowSizeCategory.Medium -> SettingsLayout.GRID
        WindowSizeCategory.Expanded -> SettingsLayout.LIST_DETAIL
    }

internal val WindowSizeCategory.settingsLayouts: List<SettingsLayout>
    get() = if (this == WindowSizeCategory.Expanded) SettingsLayout.entries
    else listOf(SettingsLayout.LIST, SettingsLayout.GRID)

/** Keep all three slots in composition so a resize never discards a manual choice. */
@Composable
internal fun rememberSettingsLayout(
    width: WindowSizeCategory,
    initial: SettingsLayout? = null
): MutableState<SettingsLayout> {
    val choices = WindowSizeCategory.entries.map { category ->
        rememberSaveable {
            mutableStateOf(initial?.takeIf { category == width && it in category.settingsLayouts }
                ?: category.defaultSettingsLayout)
        }
    }
    return choices[width.ordinal]
}

/**
 * The Adaptive Coordinator for the Settings screen.
 */
@Composable
fun SettingsAdaptiveCoordinator(
    windowSizeClass: WindowSizeClass,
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
    SettingsContent(
        widthCategory = windowSizeClass.widthCategory,
        selectedSection = selectedSection,
        onSectionSelect = onSectionSelect,
        themeMode = themeMode,
        onThemeModeChange = onThemeModeChange,
        themeType = themeType,
        onThemeTypeChange = onThemeTypeChange,
        useDynamicColor = useDynamicColor,
        onDynamicColorChange = onDynamicColorChange,
        buttonDisplayStyle = buttonDisplayStyle,
        onButtonDisplayStyleChange = onButtonDisplayStyleChange,
        apiKey = apiKey,
        onApiKeyChange = onApiKeyChange,
        localLlmAddress = localLlmAddress,
        onLocalLlmAddressChange = onLocalLlmAddressChange,
        networkUiState = networkUiState,
        onOnlineCheckUrlChange = onOnlineCheckUrlChange,
        checkOnlineConnection = checkOnlineConnection,
        checkProvider = checkProvider, chooseModel = chooseModel,
        checkPreset = checkPreset,
        checkLocalLlmConnection = checkLocalLlmConnection,
        onNavigateToAdvancedLlmSettings = onNavigateToAdvancedLlmSettings,
        onNavigateToControlAppearance = onNavigateToControlAppearance,
        summary = summary,
        chatDisplayContent = chatDisplayContent,
        fileSettings = fileSettings,
        notificationContent = notificationContent,
        developerContent = developerContent
    )
}

// --- Visual Comparison Previews Across 3 Size Classes ---

/**
 * Visual Preview 1: Smartphone / Mobile (Compact Viewport Size Class).
 */
@Preview(name = "1. Smartphone (Compact)", widthDp = 360, heightDp = 800, showBackground = true)
@Composable
fun SettingsScreenCompactPreview() {
    AppTheme(
        themeType = AppThemeType.DEFAULT,
        themeMode = ThemeMode.LIGHT,
        useDynamicColor = false,
        buttonDisplayStyle = ButtonDisplayStyle.ICON_AND_TEXT
    ) {
        androidx.compose.material3.Surface {
            SettingsAdaptiveCoordinatorPreviewHelper(WindowSizeCategory.Compact)
        }
    }
}

/**
 * Visual Preview 2: Foldable / Extended (Medium Viewport Size Class).
 */
@Preview(name = "2. Foldable / Extended (Medium)", widthDp = 700, heightDp = 900, showBackground = true)
@Composable
fun SettingsScreenMediumPreview() {
    AppTheme(
        themeType = AppThemeType.DEFAULT,
        themeMode = ThemeMode.DARK,
        useDynamicColor = false,
        buttonDisplayStyle = ButtonDisplayStyle.ICON_AND_TEXT
    ) {
        androidx.compose.material3.Surface {
            SettingsAdaptiveCoordinatorPreviewHelper(WindowSizeCategory.Medium)
        }
    }
}

/**
 * Visual Preview 3: Tablet / Desktop Wide Screen (Expanded Viewport Size Class).
 */
@Preview(name = "3. Wide Screen (Expanded)", widthDp = 1200, heightDp = 800, showBackground = true)
@Composable
fun SettingsScreenExpandedPreview() {
    AppTheme(
        themeType = AppThemeType.DEFAULT,
        themeMode = ThemeMode.DARK,
        useDynamicColor = false,
        buttonDisplayStyle = ButtonDisplayStyle.ICON_AND_TEXT
    ) {
        androidx.compose.material3.Surface {
            SettingsAdaptiveCoordinatorPreviewHelper(WindowSizeCategory.Expanded)
        }
    }
}

@Composable
private fun SettingsAdaptiveCoordinatorPreviewHelper(widthCategory: WindowSizeCategory) {
    SettingsAdaptiveCoordinator(
        windowSizeClass = WindowSizeClass(widthCategory, WindowSizeCategory.Medium),
        selectedSection = null,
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

