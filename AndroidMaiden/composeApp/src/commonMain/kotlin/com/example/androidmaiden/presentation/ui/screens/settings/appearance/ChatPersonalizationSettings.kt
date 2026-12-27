package com.example.androidmaiden.presentation.ui.screens.settings.appearance

import com.example.androidmaiden.presentation.ui.components.LocalSettingsHeaderProvided
import com.example.androidmaiden.presentation.ui.screens.music.LocalMusic
import com.example.androidmaiden.domain.model.MusicPanelLayoutMode
import androidx.compose.runtime.CompositionLocalProvider
import com.example.androidmaiden.domain.model.DisplayOption
import com.example.androidmaiden.domain.model.DeveloperDisplaySettings
import androidx.compose.material.icons.filled.Shield
import com.example.androidmaiden.presentation.ui.screens.settings.SettingRow
import com.example.androidmaiden.presentation.ui.screens.settings.SettingTarget
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.androidmaiden.presentation.ui.theme.core.*
import com.example.androidmaiden.presentation.ui.screens.settings.LocalPickerInteraction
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

private enum class PreviewAspect { Conversation, Voice, Markdown }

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
    var aspect by remember { mutableStateOf(PreviewAspect.Conversation) }
    val player = playSample?.takeIf { speechEngines.any { it.id == speechEngine } }
    val playback = remember(speechEngine, player != null) { mutableStateOf(Playback.IDLE) }
    fun conversation() {
        playback.value = Playback.IDLE
        aspect = PreviewAspect.Conversation
    }
    if (aspect == PreviewAspect.Markdown) Dialog(::conversation, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.widthIn(max = ChatLayout.readingWidth).fillMaxSize()) { MarkdownSamplePage(::conversation) }
    }
    BoxWithConstraints(Modifier.widthIn(max = ChatLayout.readingWidth).fillMaxWidth()) {
        val pinned = constraints.hasBoundedHeight && maxHeight > 400.dp
        val scroll = rememberScrollState()
        Column(if (pinned || !constraints.hasBoundedHeight) Modifier else Modifier.verticalScroll(scroll)) {
            ChatSample(settings, speechEngine, voice.visualization.takeIf { aspect == PreviewAspect.Voice || playback.value == Playback.PLAYING },
                playback, onConversation = ::conversation, playSample = player)
            Column(if (pinned) Modifier.weight(1f).verticalScroll(scroll) else Modifier) {
                CompositionLocalProvider(LocalPickerInteraction provides { conversation() }) {
                    Text(stringResource("chat_preview_formatting"), Modifier.padding(AppSpacing.large), style = MaterialTheme.typography.titleMedium)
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
                    HorizontalDivider(Modifier.padding(horizontal = AppSpacing.large))
                    SettingRow(SettingTarget.MARKDOWN) {
                        ChatSettingSwitch(
                            icon = Icons.Default.TextFormat,
                            title = stringResource(id = "chat_rich_markdown"),
                            description = stringResource(id = "chat_rich_markdown_description"),
                            checked = settings.richMarkdown,
                            onCheckedChange = { conversation(); onRichMarkdownChange(it) }
                        )
                    }
                    HorizontalDivider(Modifier.padding(horizontal = AppSpacing.large))
                    SettingRow(SettingTarget.MARKDOWN_SAMPLE) {
                        ListItem(
                            headlineContent = { Text(stringResource("chat_preview_markdown")) },
                            leadingContent = { Icon(Icons.Default.Article, null) },
                            trailingContent = { Icon(Icons.Default.ChevronRight, null) },
                            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            modifier = Modifier.clickable {
                                playback.value = Playback.IDLE
                                aspect = PreviewAspect.Markdown
                            }
                        )
                    }
                }
                HorizontalDivider()
                CompositionLocalProvider(LocalPickerInteraction provides { aspect = PreviewAspect.Voice }) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = AppSpacing.large), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource("chat_preview_voice"), Modifier.weight(1f).padding(vertical = AppSpacing.medium), style = MaterialTheme.typography.titleMedium)
                        if (player != null) TextButton({
                            aspect = PreviewAspect.Voice
                            playback.value = if (playback.value == Playback.PLAYING) Playback.IDLE else Playback.PLAYING
                        }) {
                            Icon(if (playback.value == Playback.PLAYING) Icons.Default.Stop else Icons.Default.PlayArrow, null)
                            Text(stringResource(if (playback.value == Playback.PLAYING) "settings_sample_stop" else "settings_sample_play"))
                        }
                    }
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
                            Column(Modifier.padding(AppSpacing.large)) {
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
                                Text(stringResource("chat_speech_pick_another"), Modifier.padding(horizontal = AppSpacing.large, vertical = AppSpacing.small),
                                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ChatDeveloperSettingsGroup(
    display: DeveloperDisplaySettings = DeveloperDisplaySettings(),
    onChange: (DisplayOption, Boolean) -> Unit = { _, _ -> },
    onEnabledChange: (Boolean) -> Unit = {}
) {
    @Composable
    fun option(option: DisplayOption, privacy: Boolean = false, advanced: Boolean = false) {
        val target = SettingTarget.valueOf("DEV_${option.name}")
        SettingRow(target) {
            ChatSettingSwitch(
                icon = if (privacy) Icons.Default.Shield else Icons.Default.BugReport,
                title = stringResource(option.key),
                description = when {
                    option == DisplayOption.PROTECT -> stringResource("dev_explain")
                    advanced && !display.developer -> stringResource("dev_requires")
                    else -> ""
                },
                checked = display[option],
                onCheckedChange = { onChange(option, it) }
            )
        }
    }
    CompositionLocalProvider(LocalSettingsHeaderProvided provides false) {
        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
            SettingsGroup(title = stringResource("chat_diagnostics_title")) {
                SettingRow(SettingTarget.DIAGNOSTICS) {
                    ChatSettingSwitch(Icons.Default.BugReport, stringResource("chat_developer_mode"),
                        stringResource("chat_developer_description"), display.developer, onEnabledChange)
                }
                option(DisplayOption.CONTEXT)
                option(DisplayOption.TOKENS)
                option(DisplayOption.MODEL)
                option(DisplayOption.HARDWARE)
                option(DisplayOption.TIMING, advanced = true)
                option(DisplayOption.ATTACHMENTS, advanced = true)
                option(DisplayOption.EXPORT, advanced = true)
            }
            LocalMusic.current?.let { music ->
                val prefs = music.options.collectAsState().value
                SettingsGroup(title = stringResource("music_title")) {
                    SettingRow(SettingTarget.MUSIC_PANEL) {
                        MusicPanelPicker(prefs.panel.mode, music::setPanelMode)
                    }
                    SettingRow(SettingTarget.MUSIC_BACKGROUND) {
                        DisplaySwitch("settings_music_background", prefs.background, music::setBackground)
                    }
                    SettingRow(SettingTarget.MINI_PLAYER) {
                        DisplaySwitch("settings_mini_player", prefs.mini, music::setMini)
                    }
                    music.error.collectAsState().value?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                }
            }
            SettingsGroup(title = stringResource("dev_privacy")) {
                option(DisplayOption.PROTECT, privacy = true)
                option(DisplayOption.NAMES, privacy = true)
                option(DisplayOption.PREVIEWS, privacy = true)
                option(DisplayOption.PATHS, privacy = true)
                option(DisplayOption.IDENTITIES, privacy = true)
            }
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
            .padding(horizontal = AppSpacing.large, vertical = AppSpacing.medium),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)
    ) {
        Icon(icon, contentDescription = null)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (description.isNotEmpty()) Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
internal fun MusicPanelPicker(mode: MusicPanelLayoutMode, select: (MusicPanelLayoutMode) -> Unit) {
    RichPicker(
        icon = Icons.Default.ViewColumn,
        title = stringResource("music_panel"),
        selected = mode,
        options = listOf(
            MusicPanelLayoutMode.OVERLAY_DRAWER to stringResource("music_overlay"),
            MusicPanelLayoutMode.RESIZABLE_SPLIT to stringResource("music_split")
        ),
        onSelect = select
    )
}
