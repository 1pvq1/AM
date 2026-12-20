package com.example.androidmaiden.presentation.ui.screens.settings.appearance

import com.example.androidmaiden.presentation.ui.screens.fileSystem.LocalFileActions
import com.example.androidmaiden.presentation.ui.screens.settings.SettingRow
import com.example.androidmaiden.presentation.ui.screens.settings.SettingTarget
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import com.example.androidmaiden.presentation.ui.screens.settings.RichPicker
import com.example.androidmaiden.presentation.ui.theme.resolvedColorScheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.platform.*
import com.example.androidmaiden.presentation.ui.screens.*
import com.example.androidmaiden.presentation.ui.components.*
import com.example.androidmaiden.presentation.ui.theme.isDynamicColorSupported
import com.example.androidmaiden.domain.model.AppThemeType
import com.example.androidmaiden.domain.model.ThemeMode
import com.example.androidmaiden.domain.model.ButtonDisplayStyle
import com.example.androidmaiden.presentation.ui.theme.core.*
import org.jetbrains.compose.ui.tooling.preview.Preview

/**
 * Preview for the Appearance settings group.
 */
@Preview
@Composable
fun PreviewAppearanceSettingsGroup() {
    AppearanceSettingsGroup(
        previewThemeMode = ThemeMode.SYSTEM,
        onThemePreview = {},
        currentThemeType = AppThemeType.DEFAULT,
        onThemeTypeChange = {},
        useDynamicColor = true,
        onDynamicColorChange = {},
        buttonDisplayStyle = ButtonDisplayStyle.ICON_ONLY,
        onButtonDisplayStyleChange = {},
        onNavigateToControlAppearance = {}
    )
}

/**
 * A group of settings for controlling the application's appearance, theme, and UI controls customization.
 */
@Composable
fun AppearanceSettingsGroup(
    previewThemeMode: ThemeMode,
    onThemePreview: (ThemeMode) -> Unit,
    currentThemeType: AppThemeType,
    onThemeTypeChange: (AppThemeType) -> Unit,
    useDynamicColor: Boolean,
    onDynamicColorChange: (Boolean) -> Unit,
    buttonDisplayStyle: ButtonDisplayStyle,
    onButtonDisplayStyleChange: (ButtonDisplayStyle) -> Unit,
    onNavigateToControlAppearance: () -> Unit = {}
) {
    SettingsGroup(title = stringResource(id = "settings_appearance_title")) {
        SettingRow(SettingTarget.THEME) {
            ThemeModeSetting(previewThemeMode, onThemePreview)
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        
        val dynamic = useDynamicColor && isDynamicColorSupported
        SettingRow(SettingTarget.PALETTE) {
            ThemeTypeSetting(currentThemeType, onThemeTypeChange, previewThemeMode, dynamic)
        }
        PalettePreview(MaterialTheme.colorScheme, buttonDisplayStyle)
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        SettingRow(SettingTarget.DYNAMIC_COLOR) {
            DynamicColorSetting(useDynamicColor, onDynamicColorChange)
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        SettingRow(SettingTarget.BUTTONS) {
            ButtonDisplayStyleSetting(buttonDisplayStyle, onButtonDisplayStyleChange)
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        LocalFileActions.current?.let { actions ->
            val enabled by actions.miniPlayerEnabled.collectAsState()
            SettingRow(SettingTarget.MINI_PLAYER) {
                DisplaySwitch("settings_mini_player", enabled, actions::setMiniPlayerEnabled)
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        }
        LocalImmersiveDisplay.current?.let { display ->
            SettingRow(SettingTarget.IMMERSIVE) {
                ImmersiveDisplaySetting(display)
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        }
        LocalAppIconSelection.current?.let { selection ->
            SettingRow(SettingTarget.APP_ICON) {
                AppIconSetting(selection.icon, selection.choose)
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        }
        SettingRow(SettingTarget.CONTROLS) {
            ControlAppearanceNavigationSetting(onNavigateToControlAppearance = onNavigateToControlAppearance)
        }
    }
}

/**
 * Entry item in Appearance Settings that navigates to the Control Appearance Customization screen.
 */
@Composable
private fun ControlAppearanceNavigationSetting(
    onNavigateToControlAppearance: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onNavigateToControlAppearance() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.Tune,
            contentDescription = null,
            modifier = Modifier.padding(end = 16.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource("settings_controls"),
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                text = stringResource("settings_controls_summary"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.Default.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline
        )
    }
}

/**
 * Composable for toggling Material You dynamic color support.
 */
@Composable
private fun DynamicColorSetting(
    useDynamicColor: Boolean,
    onDynamicColorChange: (Boolean) -> Unit
) {
    val supported = isDynamicColorSupported
    
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Default.ColorLens,
            contentDescription = null,
            modifier = Modifier.padding(end = 16.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                stringResource(id = "settings_appearance_dynamic_color"),
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                if (supported) stringResource(id = "settings_appearance_dynamic_color_desc")
                else stringResource("settings_color_unavailable"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = useDynamicColor && supported,
            onCheckedChange = onDynamicColorChange,
            enabled = supported
        )
    }
}

@Composable
internal fun AppThemeType.displayName() = when (this) {
    AppThemeType.DEFAULT -> stringResource("settings_palette_default")
    AppThemeType.MAIDEN -> "Maiden"
    AppThemeType.TOKYO_NIGHT -> "Tokyo Night"
    AppThemeType.CUSTOM_ONE -> stringResource("settings_palette_custom")
}

@Composable
private fun ThemeTypeSetting(type: AppThemeType, onChange: (AppThemeType) -> Unit, mode: ThemeMode, dynamic: Boolean) {
    Column {
        RichPicker(
            title = stringResource("settings_palette"),
            icon = Icons.Default.Brush,
            selected = type,
            options = listOf(AppThemeType.DEFAULT, AppThemeType.MAIDEN, AppThemeType.TOKYO_NIGHT)
                .map { it to it.displayName() },
            onSelect = onChange,
            enabled = !dynamic,
            fallback = type.displayName()
        ) { option ->
            val scheme = resolvedColorScheme(option, mode)
            Swatches(listOf(scheme.primary, scheme.secondary, scheme.tertiary))
        }
        if (dynamic) {
            Text(stringResource("settings_palette_disabled"), Modifier.padding(horizontal = AppSpacing.large),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Swatches(colors: List<androidx.compose.ui.graphics.Color>, large: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.tiny)) {
        colors.forEach { color ->
            Box(Modifier.size(if (large) 22.dp else 16.dp).background(color, CircleShape)
                .border(AppSpacing.hairline, MaterialTheme.colorScheme.outlineVariant, CircleShape))
        }
    }
}

@Composable
private fun PalettePreview(colors: ColorScheme, style: ButtonDisplayStyle) {
    val label = stringResource("settings_preview")
    Surface(Modifier.fillMaxWidth().padding(horizontal = AppSpacing.large), shape = MaterialTheme.shapes.medium,
        color = colors.surface, contentColor = colors.onSurface) {
        FlowRow(
            Modifier.padding(AppSpacing.medium),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.small),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Swatches(listOf(colors.surface, colors.surfaceContainerHigh, colors.primary, colors.secondary, colors.tertiary), true)
            Surface(shape = CircleShape, color = colors.primary, contentColor = colors.onPrimary) {
                Row(Modifier.padding(horizontal = AppSpacing.medium, vertical = AppSpacing.small),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.small), verticalAlignment = Alignment.CenterVertically) {
                    if (style != ButtonDisplayStyle.TEXT_ONLY) {
                        Icon(Icons.Default.Check, if (style == ButtonDisplayStyle.ICON_ONLY) label else null,
                            Modifier.size(18.dp))
                    }
                    if (style != ButtonDisplayStyle.ICON_ONLY) Text(label, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun ThemeModeSetting(mode: ThemeMode, onChange: (ThemeMode) -> Unit) {
    AppearanceChoice(stringResource("settings_appearance_theme"), Icons.Default.Palette, mode, onChange, listOf(
        ThemeMode.LIGHT to stringResource("settings_appearance_theme_light"),
        ThemeMode.DARK to stringResource("settings_appearance_theme_dark"),
        ThemeMode.SYSTEM to stringResource("settings_appearance_theme_system")
    ))
}

@Composable
private fun ButtonDisplayStyleSetting(style: ButtonDisplayStyle, onChange: (ButtonDisplayStyle) -> Unit) {
    AppearanceChoice(stringResource("settings_appearance_button_style"), Icons.Default.Apps, style, onChange, listOf(
        ButtonDisplayStyle.ICON_AND_TEXT to stringResource("settings_appearance_button_style_both"),
        ButtonDisplayStyle.ICON_ONLY to stringResource("settings_appearance_button_style_icon_only"),
        ButtonDisplayStyle.TEXT_ONLY to stringResource("settings_appearance_button_style_text_only")
    ))
}

/** Reserve room for the selection mark even on options that are currently unselected. */
@Composable
internal fun <T> AppearanceChoice(
    title: String,
    icon: ImageVector,
    selected: T,
    onChange: (T) -> Unit,
    options: List<Pair<T, String>>,
) {
    val measure = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val widest = options.maxOf { measure.measure(it.second, style, softWrap = false).size.width }
        val fits = with(androidx.compose.ui.platform.LocalDensity.current) {
            (widest + 64.dp.roundToPx()) * options.size <= constraints.maxWidth - (AppSpacing.large * 2).roundToPx()
        }
        if (fits && options.any { it.first == selected }) {
            Column(Modifier.padding(horizontal = AppSpacing.large, vertical = AppSpacing.small), verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
                    Icon(icon, null)
                    Text(title, style = MaterialTheme.typography.bodyLarge)
                }
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    options.forEachIndexed { index, (value, label) ->
                        SegmentedButton(selected == value, { onChange(value) },
                            SegmentedButtonDefaults.itemShape(index, options.size)) { Text(label, style = style) }
                    }
                }
            }
        } else {
            RichPicker(title, icon, selected, options, onChange)
        }
    }
}
