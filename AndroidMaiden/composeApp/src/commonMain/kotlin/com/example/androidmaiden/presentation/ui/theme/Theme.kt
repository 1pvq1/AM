package com.example.androidmaiden.presentation.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.example.androidmaiden.presentation.ui.theme.DefaultTheme.DarkDefaultColorScheme
import com.example.androidmaiden.presentation.ui.theme.DefaultTheme.LightDefaultColorScheme
import com.example.androidmaiden.presentation.ui.theme.MaidenTheme.DarkMaidenColorScheme
import com.example.androidmaiden.presentation.ui.theme.MaidenTheme.LightMaidenColorScheme
import com.example.androidmaiden.presentation.ui.theme.TokyoNightTheme.DarkTokyoNightColorScheme
import com.example.androidmaiden.presentation.ui.theme.TokyoNightTheme.LightTokyoNightColorScheme
import com.example.androidmaiden.domain.model.AppThemeType
import com.example.androidmaiden.domain.model.ThemeMode
import com.example.androidmaiden.domain.model.ButtonDisplayStyle
import com.example.androidmaiden.presentation.ui.theme.core.*

@Composable
expect fun rememberDynamicColorScheme(darkTheme: Boolean): ColorScheme?

expect val isDynamicColorSupported: Boolean
@Composable
fun AppTheme(
    themeType: AppThemeType = AppThemeType.DEFAULT,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    useDynamicColor: Boolean = false,
    buttonDisplayStyle: ButtonDisplayStyle = ButtonDisplayStyle.ICON_ONLY,
    content: @Composable () -> Unit
) {
    val colorScheme = resolvedColorScheme(themeType, themeMode, useDynamicColor)

    CompositionLocalProvider(
        LocalButtonDisplayStyle provides buttonDisplayStyle,
        LocalFileTypeColors provides DefaultFileTypeColors,
        LocalAppExtraShapes provides AppExtraShapes()
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}

@Composable
internal fun resolvedColorScheme(type: AppThemeType, mode: ThemeMode, dynamic: Boolean = false): ColorScheme {
    val dark = when (mode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    if (dynamic) rememberDynamicColorScheme(dark)?.let { return it }
    return when (type) {
        AppThemeType.DEFAULT, AppThemeType.CUSTOM_ONE -> if (dark) DarkDefaultColorScheme else LightDefaultColorScheme
        AppThemeType.MAIDEN -> if (dark) DarkMaidenColorScheme else LightMaidenColorScheme
        AppThemeType.TOKYO_NIGHT -> if (dark) DarkTokyoNightColorScheme else LightTokyoNightColorScheme
    }
}
