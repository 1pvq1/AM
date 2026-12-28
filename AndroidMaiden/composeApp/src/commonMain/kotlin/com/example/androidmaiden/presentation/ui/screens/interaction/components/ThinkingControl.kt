package com.example.androidmaiden.presentation.ui.screens.interaction.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.components.AdaptiveActionButton
import com.example.androidmaiden.presentation.ui.theme.core.*

internal data class ThinkingTarget(
    val id: String, val name: String, val preference: ThinkingPreference?,
    val default: ThinkingPreference, val limit: Int
)

@Composable
internal fun ThinkingControl(
    name: String, preference: ThinkingPreference?, default: ThinkingPreference, limit: Int,
    enabled: Boolean, save: (ThinkingPreference?) -> Unit
) {
    ThinkingControl(listOf(ThinkingTarget(name, name, preference, default, limit)), enabled) { _, choice -> save(choice) }
}

@Composable
internal fun ThinkingControl(
    targets: List<ThinkingTarget>, enabled: Boolean, save: (String, ThinkingPreference?) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf(targets.first().id) }
    val (id, name, preference, default, limit) = targets.firstOrNull { it.id == target } ?: targets.first()
    val current = preference ?: default
    val mode = stringResource("thinking_mode")
    val label = if (targets.size == 1) mode + " · " + stringResource("thinking_" + current.mode.name.lowercase()) else mode
    AdaptiveActionButton(Icons.Default.Psychology, label,
        tooltip = if (targets.size == 1) "$name · $label" else mode,
        onClick = { open = true }, prominent = targets.any { (it.preference ?: it.default).mode != ThinkingMode.OFF },
        enabled = enabled && targets.any { it.limit > 1 })
    if (open) {
        var selected by remember(id) { mutableStateOf(preference?.mode) }
        var custom by remember(id) { mutableStateOf(current.customTokens.toString()) }
        val choice = selected?.let { ThinkingPreference(it, custom.toIntOrNull() ?: 0) }
        val value = choice ?: default
        val valid = value.mode != ThinkingMode.CUSTOM || value.customTokens in 1 until limit
        AlertDialog(onDismissRequest = { open = false }, title = { Text(stringResource("thinking_mode")) },
            text = {
                ThinkingOptions(targets, id, selected, custom, value, valid,
                    onTarget = { target = it }, onMode = { selected = it }, onCustom = { custom = it })
            }, confirmButton = {
                TextButton({ save(id, choice); open = false }, enabled = enabled && valid) {
                    Text(stringResource("thinking_apply"))
                }
            }, dismissButton = { TextButton({ open = false }) { Text(stringResource("chat_action_cancel")) } })
    }
}

@Composable
internal fun ThinkingOptions(
    targets: List<ThinkingTarget>, id: String, selected: ThinkingMode?, custom: String,
    value: ThinkingPreference, valid: Boolean, onTarget: (String) -> Unit,
    onMode: (ThinkingMode?) -> Unit, onCustom: (String) -> Unit
) {
    val target = targets.first { it.id == id }
    val limit = target.limit
    Column(Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(ChatSpacing.small)) {
        if (targets.size == 1) Text(target.name, style = MaterialTheme.typography.titleSmall)
        else FlowRow(horizontalArrangement = Arrangement.spacedBy(ChatSpacing.small)) {
            targets.forEach { model ->
                FilterChip(model.id == id, { onTarget(model.id) }, { Text(model.name) })
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(ChatSpacing.small)) {
            FilterChip(selected == null, { onMode(null) }, { Text(stringResource("thinking_default")) })
            ThinkingMode.entries.forEach { mode ->
                FilterChip(selected == mode, { onMode(mode) },
                    { Text(stringResource("thinking_" + mode.name.lowercase())) },
                    enabled = mode == ThinkingMode.CUSTOM || mode == ThinkingMode.OFF ||
                        ThinkingPreference(mode).tokens(limit) > 0)
            }
        }
        if (selected == ThinkingMode.CUSTOM) OutlinedTextField(custom,
            { onCustom(it.filter(Char::isDigit).take(6)) }, singleLine = true, isError = !valid,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            textStyle = MaterialTheme.typography.bodyLarge.withTabularFigures(),
            label = { Text(stringResource("thinking_mode") + " (1–${limit - 1})", style = MaterialTheme.typography.labelMedium.withTabularFigures()) })
        Text(stringResource("thinking_budget", value.tokens(limit), limit),
            style = MaterialTheme.typography.bodySmall.withTabularFigures())
    }
}
