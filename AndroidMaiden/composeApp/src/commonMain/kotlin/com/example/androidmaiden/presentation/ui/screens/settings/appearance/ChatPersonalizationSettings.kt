package com.example.androidmaiden.presentation.ui.screens.settings.appearance

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Check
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
    speechEngine: String = SYSTEM_SPEECH_ENGINE,
    speechEngines: List<SpeechEngineOption> = emptyList(),
    onSpeechEngineChange: (String) -> Unit = {}
) {
    SettingsGroup(title = stringResource(id = "chat_display_settings")) {
        ChatDisplayChoice(
            icon = Icons.Default.Forum,
            label = stringResource(id = "chat_view_setting"),
            selected = settings.viewMode,
            choices = listOf(
                ChatViewMode.REGULAR to stringResource(id = "chat_regular_view"),
                ChatViewMode.VIRTUAL to stringResource(id = "chat_virtual_view")
            ),
            onSelect = onViewChange
        )
        ChatDisplayChoice(
            icon = Icons.AutoMirrored.Filled.FormatAlignLeft,
            label = stringResource(id = "chat_reading_style"),
            selected = settings.anchoredParagraphs,
            choices = listOf(
                false to stringResource(id = "chat_bubbles"),
                true to stringResource(id = "chat_anchored_paragraphs")
            ),
            onSelect = onReadingStyleChange
        )
        ChatDisplayChoice(
            icon = Icons.Default.Wallpaper,
            label = stringResource(id = "settings_chat_personalization_background"),
            selected = settings.background,
            choices = listOf(
                ChatBackground.DEFAULT to stringResource(id = "settings_chat_personalization_system_default"),
                ChatBackground.MUTED to stringResource(id = "chat_background_muted"),
                ChatBackground.COMPANION to stringResource(id = "chat_background_companion"),
                ChatBackground.ACCENT to stringResource(id = "chat_background_accent")
            ),
            onSelect = onBackgroundChange
        )
        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        ChatSettingSwitch(
            icon = Icons.Default.TextFormat,
            title = stringResource(id = "chat_rich_markdown"),
            description = stringResource(id = "chat_rich_markdown_description"),
            checked = settings.richMarkdown,
            onCheckedChange = onRichMarkdownChange
        )
        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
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
            ChatDisplayChoice(
                icon = Icons.AutoMirrored.Filled.VolumeUp,
                label = engineTitle,
                selected = speechEngine,
                choices = options,
                onSelect = onSpeechEngineChange,
                missingSelection = engineUnavailable
            )
            if (options.none { it.first == speechEngine }) {
                Text(stringResource("chat_speech_pick_another"), Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun ChatDeveloperSettingsGroup(enabled: Boolean = false, onEnabledChange: (Boolean) -> Unit = {}) {
    SettingsGroup(title = stringResource(id = "chat_diagnostics_title")) {
        ChatSettingSwitch(
            icon = Icons.Default.BugReport,
            title = stringResource(id = "chat_developer_mode"),
            description = stringResource(id = "chat_developer_description"),
            checked = enabled,
            onCheckedChange = onEnabledChange
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> ChatDisplayChoice(
    icon: ImageVector,
    label: String,
    selected: T,
    choices: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    missingSelection: String = ""
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        OutlinedTextField(
            value = choices.firstOrNull { it.first == selected }?.second ?: missingSelection,
            onValueChange = {},
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
            textStyle = MaterialTheme.typography.bodyMedium,
            label = { Text(label) },
            leadingIcon = { Icon(icon, contentDescription = null) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            readOnly = true,
            singleLine = true
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            choices.forEach { (choice, name) ->
                DropdownMenuItem(
                    text = { Text(name) },
                    trailingIcon = { if (choice == selected) Icon(Icons.Default.Check, contentDescription = null) },
                    onClick = { onSelect(choice); expanded = false }
                )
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
