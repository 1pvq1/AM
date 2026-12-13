package com.example.androidmaiden.presentation.ui.screens.settings.general

import com.example.androidmaiden.presentation.ui.screens.settings.SettingRow
import com.example.androidmaiden.presentation.ui.screens.settings.SettingTarget
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import com.example.androidmaiden.presentation.ui.screens.settings.RichPicker
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.platform.*
import com.example.androidmaiden.presentation.ui.screens.settings.Language
import com.example.androidmaiden.presentation.ui.components.*
import org.jetbrains.compose.ui.tooling.preview.Preview

internal data class AppLanguageSelection(val language: Language, val onChange: (Language) -> Unit)

internal val LocalAppLanguageSelection = compositionLocalOf<AppLanguageSelection?> { null }

@Composable
internal fun LanguageSettingsGroup() {
    val selection = LocalAppLanguageSelection.current
    LanguageOptions(selection?.language ?: Language.FOLLOW_SYSTEM, selection?.onChange)
}

/**
 * Preview for the Language settings group.
 */
@Preview
@Composable
fun PreviewLanguageSettingsGroup() {
    LanguageSettingsGroup(
        language = Language.FOLLOW_SYSTEM,
        onLanguageChange = {}
    )
}

internal val Language.nativeName: String?
    get() = when (this) {
        Language.FOLLOW_SYSTEM -> null
        Language.ENGLISH -> "English"
        Language.CHINESE -> "中文"
        Language.RUSSIAN -> "Русский"
        Language.FRENCH -> "Français"
        Language.ARABIC -> "العربية"
    }

@Composable
fun LanguageSettingsGroup(language: Language, onLanguageChange: (Language) -> Unit) {
    LanguageOptions(language, onLanguageChange)
}

@Composable
private fun LanguageOptions(language: Language, change: ((Language) -> Unit)?) {
    val title = stringResource("settings_language_title")
    SettingsGroup(title) {
        SettingRow(SettingTarget.APP_LANGUAGE) {
            RichPicker(
                title, Icons.Default.Language, language,
                Language.entries.map { it to (it.nativeName ?: it.getDisplayName()) },
                onSelect = { change?.invoke(it) },
                enabled = change != null,
                subtitle = { it.getDisplayName() }
            ) { option ->
                val flagSize = with(LocalDensity.current) { 20.dp.toSp() }
                Box(Modifier.size(36.dp, 24.dp), contentAlignment = Alignment.Center) {
                    when (option) {
                        Language.FOLLOW_SYSTEM -> Icon(Icons.Default.Language, null)
                        Language.ENGLISH -> Text("🇬🇧", fontSize = flagSize, lineHeight = flagSize)
                        Language.CHINESE -> Text("🇨🇳", fontSize = flagSize, lineHeight = flagSize)
                        Language.RUSSIAN -> Text("🇷🇺", fontSize = flagSize, lineHeight = flagSize)
                        Language.FRENCH -> Text("🇫🇷", fontSize = flagSize, lineHeight = flagSize)
                        Language.ARABIC -> Text("🇸🇦", fontSize = flagSize, lineHeight = flagSize)
                    }
                }
            }
        }
    }
}
