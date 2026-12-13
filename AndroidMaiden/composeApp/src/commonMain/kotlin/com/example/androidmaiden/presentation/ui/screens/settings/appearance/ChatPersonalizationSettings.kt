package com.example.androidmaiden.presentation.ui.screens.settings.appearance

import com.example.androidmaiden.presentation.ui.screens.settings.SettingRow
import com.example.androidmaiden.presentation.ui.screens.settings.SettingTarget
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import com.example.androidmaiden.domain.service.VoicePreferences
import com.example.androidmaiden.presentation.ui.screens.settings.RichPicker
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.filled.TextFormat
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import com.example.androidmaiden.domain.service.SpeechEngineOption
import com.example.androidmaiden.domain.service.SYSTEM_SPEECH_ENGINE
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.ChatBackground
import com.example.androidmaiden.domain.model.ChatDisplaySettings
import com.example.androidmaiden.domain.model.ChatViewMode
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.components.SettingsGroup

@Composable
internal fun ChatPersonalizationSettingsGroup(
    settings: ChatDisplaySettings = ChatDisplaySettings(),
    onViewChange: (ChatViewMode) -> Unit = {},
    onReadingStyleChange: (Boolean) -> Unit = {},
    onBackgroundChange: (ChatBackground) -> Unit = {},
    onRichMarkdownChange: (Boolean) -> Unit = {},
    voice: VoicePreferences = VoicePreferences(),
    recognitionEngines: List<String> = emptyList(),
    changeVoice: (VoicePreferences) -> Unit = {},
    speechEngine: String = SYSTEM_SPEECH_ENGINE,
    speechEngines: List<SpeechEngineOption> = emptyList(),
    playSample: (suspend (String, String) -> Unit)? = null,
    onSpeechEngineChange: (String) -> Unit = {}
) {
    SettingsGroup(title = stringResource(id = "chat_display_settings")) {
        ChatSample(settings, speechEngine, playSample?.takeIf { speechEngines.any { it.id == speechEngine } })
        SettingRow(SettingTarget.CHAT_VIEW) {
            RichPicker(
                icon = Icons.Default.Forum,
                title = stringResource(id = "chat_view_setting"),
                selected = settings.viewMode,
                options = listOf(
                    ChatViewMode.REGULAR to stringResource(id = "chat_regular_view"),
                    ChatViewMode.VIRTUAL to stringResource(id = "chat_virtual_view")
                ),
                onSelect = onViewChange
            )
        }
        SettingRow(SettingTarget.READING) {
            RichPicker(
                icon = Icons.AutoMirrored.Filled.FormatAlignLeft,
                title = stringResource(id = "chat_reading_style"),
                selected = settings.anchoredParagraphs,
                options = listOf(
                    false to stringResource(id = "chat_bubbles"),
                    true to stringResource(id = "chat_anchored_paragraphs")
                ),
                onSelect = onReadingStyleChange
            )
        }
        SettingRow(SettingTarget.BACKGROUND) {
            RichPicker(
                icon = Icons.Default.Wallpaper,
                title = stringResource(id = "settings_chat_personalization_background"),
                selected = settings.background,
                options = listOf(
                    ChatBackground.DEFAULT to stringResource(id = "settings_chat_personalization_system_default"),
                    ChatBackground.MUTED to stringResource(id = "chat_background_muted"),
                    ChatBackground.COMPANION to stringResource(id = "chat_background_companion"),
                    ChatBackground.ACCENT to stringResource(id = "chat_background_accent")
                ),
                onSelect = onBackgroundChange
            )
        }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        SettingRow(SettingTarget.MARKDOWN) {
            ChatSettingSwitch(
                icon = Icons.Default.TextFormat,
                title = stringResource(id = "chat_rich_markdown"),
                description = stringResource(id = "chat_rich_markdown_description"),
                checked = settings.richMarkdown,
                onCheckedChange = onRichMarkdownChange
            )
        }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        SettingRow(SettingTarget.DICTATION) {
            Column {
                val languages = listOf("en-US" to "English", "zh-CN" to "简体中文", "ja-JP" to "日本語",
                    "fr-FR" to "Français", "ru-RU" to "Русский", "ar-SA" to "العربية", "es-ES" to "Español")
                val default = stringResource("chat_speech_system")
                RichPicker(stringResource("voice_engine"), Icons.Default.Mic, voice.engine,
                    recognitionEngines.map { it to default } + ("off" to stringResource("settings_off")),
                    onSelect = { changeVoice(voice.copy(engine = it)) }, fallback = stringResource("chat_voice_unavailable"))
                RichPicker(stringResource("voice_language"), Icons.Default.Language, voice.language,
                    listOf("" to default) + languages, onSelect = { changeVoice(voice.copy(language = it)) })
                RichPicker(stringResource("voice_translate_to"), Icons.Default.Translate, voice.translation,
                    languages, onSelect = { changeVoice(voice.copy(translation = it)) })
                RichPicker(stringResource("voice_visualizer"), Icons.Default.GraphicEq, voice.visualization,
                    listOf("bars" to stringResource("chat_voice_bars"), "wave" to stringResource("chat_voice_ribbon"),
                        "off" to stringResource("settings_off")), onSelect = { changeVoice(voice.copy(visualization = it)) })
            }
        }
        SettingRow(SettingTarget.SPEECH) {
            val engineTitle = stringResource("chat_speech_engine")
            val engineUnavailable = stringResource("chat_speech_engine_unavailable")
            if (speechEngines.isEmpty()) {
                Column(Modifier.padding(16.dp)) {
                    Text(engineTitle, style = MaterialTheme.typography.bodyLarge)
                    Text(engineUnavailable, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                val options = speechEngines.map { option ->
                    option.id to (option.name ?: stringResource("chat_speech_system"))
                }
                RichPicker(
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    title = engineTitle,
                    selected = speechEngine,
                    options = options,
                    onSelect = onSpeechEngineChange,
                    fallback = engineUnavailable
                )
                if (options.none { it.first == speechEngine }) {
                    Text(stringResource("chat_speech_pick_another"), Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
internal fun ChatDeveloperSettingsGroup(enabled: Boolean = false, onEnabledChange: (Boolean) -> Unit = {}) {
    SettingsGroup(title = stringResource(id = "chat_diagnostics_title")) {
        SettingRow(SettingTarget.DIAGNOSTICS) {
            ChatSettingSwitch(
                icon = Icons.Default.BugReport,
                title = stringResource(id = "chat_developer_mode"),
                description = stringResource(id = "chat_developer_description"),
                checked = enabled,
                onCheckedChange = onEnabledChange
            )
        }
    }
}

@Composable
private fun ChatSettingSwitch(
    icon: ImageVector,
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}
