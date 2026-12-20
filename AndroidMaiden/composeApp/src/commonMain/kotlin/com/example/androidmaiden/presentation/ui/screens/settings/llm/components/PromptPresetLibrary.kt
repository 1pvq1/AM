package com.example.androidmaiden.presentation.ui.screens.settings.llm.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.domain.model.*
import org.jetbrains.compose.ui.tooling.preview.*

private data class PresetDraft(val id: String?, val name: String, val text: String, val type: PromptPresetType)

/** Lists reusable prompts and allows editing either preset type. */
@Composable
internal fun PromptPresetLibrary(
    presets: List<PromptPreset>,
    onSave: (String?, String, String, PromptPresetType) -> Unit,
    onDelete: (String) -> Unit
) {
    var draft by remember { mutableStateOf<PresetDraft?>(null) }
    var pendingDelete by remember { mutableStateOf<PromptPreset?>(null) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
        Text(stringResource("llm_prompt_presets"), style = MaterialTheme.typography.titleMedium)
        presets.forEach { preset ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                Column(Modifier.weight(1f).padding(vertical = AppSpacing.medium / 2)) {
                    Text(preset.name, style = MaterialTheme.typography.bodyLarge)
                    Text(preset.type.label(), style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = {
                    draft = PresetDraft(preset.id, preset.name, preset.text, preset.type)
                }) { Icon(Icons.Default.Edit, "Edit ${preset.name}") }
                IconButton(onClick = { pendingDelete = preset }) {
                    Icon(Icons.Default.Delete, "Delete ${preset.name}")
                }
            }
        }
        OutlinedButton(onClick = { draft = PresetDraft(null, "", "", PromptPresetType.COMPOSER) }) {
            Text("Add preset")
        }
    }
    draft?.let { current ->
        PresetEditor(current, onChange = { draft = it }, onDismiss = { draft = null }, onSave = {
            onSave(current.id, current.name, current.text, current.type)
            draft = null
        })
    }
    pendingDelete?.let { preset ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete preset?") },
            text = { Text("“${preset.name}” will be removed from the library and cleared from any model using it.") },
            confirmButton = {
                TextButton(onClick = { onDelete(preset.id); pendingDelete = null }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }
        )
    }
}

/** Edits preset name and text while preserving the type of an existing preset. */
@Composable
private fun PresetEditor(
    draft: PresetDraft,
    onChange: (PresetDraft) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (draft.id == null) "Add prompt preset" else "Edit prompt preset") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                    PromptPresetType.entries.forEach { type ->
                        FilterChip(
                            selected = draft.type == type, onClick = { onChange(draft.copy(type = type)) },
                            enabled = draft.id == null, label = { Text(type.label()) }
                        )
                    }
                }
                OutlinedTextField(
                    draft.name, { onChange(draft.copy(name = it)) },
                    label = { Text("Preset name") }, singleLine = true
                )
                OutlinedTextField(
                    draft.text, { onChange(draft.copy(text = it)) },
                    label = { Text("Preset text") }, minLines = 3, maxLines = 7
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = draft.name.isNotBlank() && draft.text.isNotBlank()) { Text("Save preset") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Returns the visible use of a saved preset. */
private fun PromptPresetType.label(): String =
    if (this == PromptPresetType.COMPOSER) "Composer prompt" else "Model instruction"

/** Previews both preset categories. */
@Preview
@Composable
private fun PromptPresetLibraryPreview() {
    MaterialTheme {
        PromptPresetLibrary(listOf(
            PromptPreset("summary", "Summarize", "Summarize in three bullets.", PromptPresetType.COMPOSER),
            PromptPreset("concise", "Concise answers", "Keep replies to one paragraph.", PromptPresetType.INSTRUCTION)
        ), { _, _, _, _ -> }, {})
    }
}
