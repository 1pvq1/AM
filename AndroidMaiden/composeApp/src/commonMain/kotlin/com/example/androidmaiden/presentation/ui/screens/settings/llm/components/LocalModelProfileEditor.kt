package com.example.androidmaiden.presentation.ui.screens.settings.llm.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import com.example.androidmaiden.presentation.ui.theme.core.withTabularFigures
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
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
    var backend by rememberSaveable(model.id, profile) { mutableStateOf(profile.backend) }
    var speculative by rememberSaveable(model.id, profile) { mutableStateOf(profile.speculativeDecoding) }
    var threads by rememberSaveable(model.id, profile) { mutableStateOf(profile.cpuThreads?.toString().orEmpty()) }
    var context by rememberSaveable(model.id, profile) { mutableStateOf(profile.contextTokens) }
    var reply by rememberSaveable(model.id, profile) { mutableStateOf(profile.replyTokens.toString()) }
    var customSampling by rememberSaveable(model.id, profile) { mutableStateOf(profile.sampling != null) }
    val sampler = profile.sampling ?: LocalSampling()
    var temperature by rememberSaveable(model.id, profile) { mutableStateOf(sampler.temperature.toString()) }
    var topK by rememberSaveable(model.id, profile) { mutableStateOf(sampler.topK.toString()) }
    var topP by rememberSaveable(model.id, profile) { mutableStateOf(sampler.topP.toString()) }
    var warning by rememberSaveable(model.id, profile) { mutableStateOf(profile.memoryWarningMiB?.toString().orEmpty()) }
    var instructionId by rememberSaveable(model.id, profile) { mutableStateOf(profile.instructionId) }
    var error by rememberSaveable(model.id, profile) { mutableStateOf<String?>(null) }

    Text(model.name, style = MaterialTheme.typography.titleSmall)
    ParameterGrid { field ->
        Column(field) {
            Text("Backend", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.tiny)) {
                LocalBackend.entries.forEach { option ->
                    FilterChip(backend == option, { backend = option },
                        { Text(if (option == LocalBackend.AUTO) "Auto" else option.name) }, enabled = enabled)
                }
            }
        }
        Row(field, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Checkbox(model.supportsSpeculativeDecoding && speculative && backend != LocalBackend.CPU, { speculative = it },
                enabled = model.supportsSpeculativeDecoding && enabled && backend != LocalBackend.CPU)
            Text(if (model.supportsSpeculativeDecoding) "Speculative decoding (GPU)" else "Speculative decoding · unavailable")
        }
        Column(field) {
            Text("Context tokens", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.tiny)) {
                LocalModelProfile.contextChoices.forEach { size ->
                    FilterChip(context == size, { context = size }, enabled = enabled,
                        label = { Text(size.toString(), style = MaterialTheme.typography.labelLarge.withTabularFigures()) })
                }
            }
        }
        ProfileNumberField("Reply tokens", reply, { reply = it }, enabled, modifier = field)
        ProfileNumberField("CPU worker threads", threads, { threads = it }, enabled && backend != LocalBackend.GPU,
            placeholder = "Default", note = if (backend == LocalBackend.GPU) "CPU only" else "1–$logicalProcessors or leave blank", modifier = field)
        ProfileNumberField("App memory warning (MiB)", warning, { warning = it }, enabled,
            placeholder = "Off", modifier = field)
    }
    var advanced by rememberSaveable(model.id) { mutableStateOf(false) }
    TextButton({ advanced = !advanced }) { Text(if (advanced) "Hide advanced parameters" else "Advanced parameters") }
    if (advanced) {
        Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
            Checkbox(checked = customSampling, onCheckedChange = { customSampling = it }, enabled = enabled)
            Text("Use custom sampling", modifier = Modifier.padding(top = AppSpacing.medium))
        }
        if (customSampling) {
            ParameterGrid { field ->
                ProfileNumberField("Temperature", temperature, { temperature = it }, enabled, decimal = true, modifier = field)
                ProfileNumberField("Top-k", topK, { topK = it }, enabled, modifier = field)
                ProfileNumberField("Top-p", topP, { topP = it }, enabled, decimal = true, modifier = field)
            }
        }
        InstructionPicker(presets, instructionId, enabled) { instructionId = it }
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    Button(enabled = enabled, onClick = {
        val draft = LocalModelProfile(
            backend = backend,
            speculativeDecoding = model.supportsSpeculativeDecoding && speculative,
            cpuThreads = if (backend == LocalBackend.GPU) profile.cpuThreads else if (threads.isBlank()) null else threads.trim().toIntOrNull() ?: 0,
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
        if (error == null) onSave(model.id, draft) else advanced = true
    }) { Text("Save profile") }
}

@Composable
private fun ParameterGrid(fields: @Composable (Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val count = (maxWidth.value / (192 * LocalDensity.current.fontScale)).toInt().coerceIn(1, 2)
        val pixels = constraints.maxWidth
        val field = Modifier.width(with(LocalDensity.current) {
            ((pixels - AppSpacing.small.roundToPx() * (count - 1)) / count).toDp()
        })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.small), verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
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
        supportingText = note?.let { { Text(it, style = MaterialTheme.typography.bodySmall.withTabularFigures()) } },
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
        Column(Modifier.padding(AppSpacing.large), verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
            LocalModelProfileEditor(
                LocalAiModel("gemma", "Gemma 4 E4B", "/models/gemma.litertlm", supportsSpeculativeDecoding = true),
                LocalModelProfile(cpuThreads = 4, sampling = LocalSampling(), instructionId = "concise", memoryWarningMiB = 6000),
                listOf(PromptPreset("concise", "Concise answers", "Reply in one paragraph.", PromptPresetType.INSTRUCTION)),
                logicalProcessors = 10, enabled = true, onSave = { _, _ -> }
            )
        }
    }
}
