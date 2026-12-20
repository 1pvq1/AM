package com.example.androidmaiden.presentation.ui.screens.settings.llm.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.example.androidmaiden.presentation.ui.screens.settings.llm.*
import com.example.androidmaiden.presentation.ui.theme.core.*

@Composable
internal fun ModelSelectionSetting(
    state: AdvancedLlmSettingsUiState, id: String, choose: (String, String) -> Unit, modifier: Modifier = Modifier
) {
    val options = if (id == "local") state.discoveredModels.filter { it.isEnabled }.map { it.id } else state.options[id].orEmpty()
    val current = state.defaults[id] ?: state.selected.takeIf { state.provider == id }
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        if (options.isEmpty()) {
            Column(Modifier.padding(vertical = AppSpacing.small)) {
                Text("Default model", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val result = if (id == "local") state.probe(NetworkProbe.LOCAL) else state.checks[id]
                Text(current ?: if (result is ProbeState.Http && result.success) "No models returned" else if (id == "local") "Connect to load available models" else "Test to load available models",
                    style = MaterialTheme.typography.bodyLarge.withTabularFigures())
            }
        } else OutlinedButton({ expanded = true }, Modifier.fillMaxWidth()) {
            Text(current ?: "Choose default model")
        }
        DropdownMenu(expanded, { expanded = false }) {
            options.forEach { model ->
                DropdownMenuItem(text = { Text(model) }, onClick = { expanded = false; choose(id, model) })
            }
        }
    }
}
