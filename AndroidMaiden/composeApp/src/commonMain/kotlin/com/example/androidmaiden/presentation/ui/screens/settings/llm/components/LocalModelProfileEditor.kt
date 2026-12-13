package com.example.androidmaiden.presentation.ui.screens.settings.llm.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import com.example.androidmaiden.presentation.ui.theme.core.withTabularFigures
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.*
import org.jetbrains.compose.ui.tooling.preview.*

/** Edits the engine, conversation, and advisory memory settings for one local model. */
@Composable
internal fun LocalModelProfileEditor(
    model: LocalAiModel,
    profile: LocalModelProfile,
    presets: List<PromptPreset>,
    logicalProcessors: Int,
    enabled: Boolean,
    onSave: (String, LocalModelProfile) -> Unit
) {
    var backend by remember(model.id, profile) { mutableStateOf(profile.backend) }
    var speculative by remember(model.id, profile) { mutableStateOf(profile.speculativeDecoding) }
    var threads by remember(model.id, profile) { mutableStateOf(profile.cpuThreads?.toString().orEmpty()) }
    var context by remember(model.id, profile) { mutableStateOf(profile.contextTokens) }
    var reply by remember(model.id, profile) { mutableStateOf(profile.replyTokens.toString()) }
    var customSampling by remember(model.id, profile) { mutableStateOf(profile.sampling != null) }
    val sampler = profile.sampling ?: LocalSampling()
    var temperature by remember(model.id, profile) { mutableStateOf(sampler.temperature.toString()) }
    var topK by remember(model.id, profile) { mutableStateOf(sampler.topK.toString()) }
    var topP by remember(model.id, profile) { mutableStateOf(sampler.topP.toString()) }
    var warning by remember(model.id, profile) { mutableStateOf(profile.memoryWarningMiB?.toString().orEmpty()) }
    var instructionId by remember(model.id, profile) { mutableStateOf(profile.instructionId) }
    var error by remember(model.id, profile) { mutableStateOf<String?>(null) }

    Text(model.name, style = MaterialTheme.typography.titleSmall)
    Text("Backend", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LocalBackend.entries.forEach { option ->
            FilterChip(
                selected = backend == option, onClick = { backend = option }, enabled = enabled,
                label = { Text(if (option == LocalBackend.AUTO) "Auto" else option.name) }
            )
        }
    }
    if (model.supportsSpeculativeDecoding) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Checkbox(
                checked = speculative && backend != LocalBackend.CPU,
                onCheckedChange = { speculative = it },
                enabled = enabled && backend != LocalBackend.CPU
            )
            Text("Speculative decoding (GPU)", modifier = Modifier.padding(top = 14.dp))
        }
    }
    Text("Context tokens", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LocalModelProfile.contextChoices.forEach { size ->
            FilterChip(selected = context == size, onClick = { context = size }, enabled = enabled,
                label = { Text(size.toString(), style = MaterialTheme.typography.labelLarge.withTabularFigures()) })
        }
    }
    ParameterGrid {
        if (backend != LocalBackend.GPU) {
            ProfileNumberField("CPU worker threads", threads, { threads = it }, enabled,
                placeholder = "Default", note = "1–$logicalProcessors or leave blank", modifier = it)
        }
        ProfileNumberField("Reply tokens", reply, { reply = it }, enabled, modifier = it)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Checkbox(checked = customSampling, onCheckedChange = { customSampling = it }, enabled = enabled)
        Text("Use custom sampling", modifier = Modifier.padding(top = 14.dp))
    }
    if (customSampling) {
        ParameterGrid { field ->
            ProfileNumberField("Temperature", temperature, { temperature = it }, enabled, decimal = true, modifier = field)
            ProfileNumberField("Top-k", topK, { topK = it }, enabled, modifier = field)
            ProfileNumberField("Top-p", topP, { topP = it }, enabled, decimal = true, modifier = field)
        }
    }
    InstructionPicker(presets, instructionId, enabled) { instructionId = it }
    ProfileNumberField(
        "App memory warning (MiB)", warning, { warning = it }, enabled,
        placeholder = "Off", note = "Advisory threshold for AndroidMaiden resident memory"
    )
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    Button(enabled = enabled, onClick = {
        val draft = LocalModelProfile(
            backend = backend,
            speculativeDecoding = speculative,
            cpuThreads = if (threads.isBlank()) null else threads.trim().toIntOrNull() ?: 0,
            contextTokens = context,
            replyTokens = reply.trim().toIntOrNull() ?: 0,
            sampling = if (!customSampling) null else LocalSampling(
                temperature.trim().toDoubleOrNull() ?: Double.NaN,
                topK.trim().toIntOrNull() ?: 0,
                topP.trim().toDoubleOrNull() ?: Double.NaN
            ),
            instructionId = instructionId,
            memoryWarningMiB = if (warning.isBlank()) null else warning.trim().toIntOrNull() ?: 0
        )
        error = draft.validationError(logicalProcessors)
        if (error == null) onSave(model.id, draft)
    }) { Text("Save profile") }
}

@Composable
private fun ParameterGrid(fields: @Composable (Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val count = (maxWidth.value / (192 * LocalDensity.current.fontScale)).toInt().coerceIn(1, 3)
        val field = Modifier.width((maxWidth - 8.dp * (count - 1)) / count)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            fields(field)
        }
    }
}

/** Displays a numeric profile field with its runtime default or units. */
@Composable
private fun ProfileNumberField(
    label: String,
    value: String,
    onValue: (String) -> Unit,
    enabled: Boolean,
    placeholder: String? = null,
    note: String? = null,
    decimal: Boolean = false,
    modifier: Modifier = Modifier.fillMaxWidth()
) {
    OutlinedTextField(
        modifier = modifier, textStyle = MaterialTheme.typography.bodyLarge.withTabularFigures(),
        value = value, onValueChange = onValue, label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        supportingText = note?.let { { Text(it) } },
        enabled = enabled, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number)
    )
}

/** Selects the instruction used by subsequent turns on this model. */
@Composable
private fun InstructionPicker(
    presets: List<PromptPreset>,
    selectedId: String?,
    enabled: Boolean,
    onSelect: (String?) -> Unit
) {
    val instructions = presets.filter { it.type == PromptPresetType.INSTRUCTION }
    var expanded by remember { mutableStateOf(false) }
    val selected = instructions.firstOrNull { it.id == selectedId }
    Box {
        OutlinedButton(enabled = enabled, onClick = { expanded = true }) {
            Text("Model instruction: ${selected?.name ?: "None"}")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text("None") }, onClick = { onSelect(null); expanded = false })
            instructions.forEach { preset ->
                DropdownMenuItem(text = { Text(preset.name) }, onClick = { onSelect(preset.id); expanded = false })
            }
        }
    }
}

/** Previews a Gemma profile with a custom sampler and an instruction preset. */
@Preview
@Composable
private fun LocalModelProfilePreview() {
    MaterialTheme {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LocalModelProfileEditor(
                LocalAiModel("gemma", "Gemma 4 E4B", "/models/gemma.litertlm", supportsSpeculativeDecoding = true),
                LocalModelProfile(cpuThreads = 4, sampling = LocalSampling(), instructionId = "concise", memoryWarningMiB = 6000),
                listOf(PromptPreset("concise", "Concise answers", "Reply in one paragraph.", PromptPresetType.INSTRUCTION)),
                logicalProcessors = 10, enabled = true, onSave = { _, _ -> }
            )
        }
    }
}
