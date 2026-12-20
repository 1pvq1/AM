package com.example.androidmaiden.presentation.ui.screens.settings.llm.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import com.example.androidmaiden.presentation.ui.screens.settings.llm.RuntimeCommand
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import com.example.androidmaiden.presentation.ui.theme.core.withTabularFigures
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.hardware.model.*
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.presentation.ui.screens.settings.llm.LocalModelUiState
import org.jetbrains.compose.ui.tooling.preview.*
import kotlin.math.*

/** Displays effective runtime state and controls beside the saved model profile. */
@Composable
internal fun LocalInferenceSettings(
    uiState: LocalModelUiState,
    resources: DesktopResources?,
    onSaveProfile: (String, LocalModelProfile) -> Unit,
    onBenchmark: () -> Unit,
    onCancelBenchmark: () -> Unit,
    onUnload: () -> Unit,
    onOpenHardware: () -> Unit,
    onLoad: () -> Unit = {}
) {
    val selected = uiState.activeModel
    Card(Modifier.fillMaxWidth()) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(AppSpacing.large)) {
            val wide = selected != null && maxWidth.value / LocalDensity.current.fontScale >= 760
            val gap = AppSpacing.section
            val pixels = constraints.maxWidth
            val primary = with(LocalDensity.current) {
                if (wide) ((pixels - gap.roundToPx()) * 0.38f).toInt().toDp() else maxWidth
            }
            val secondary = with(LocalDensity.current) {
                if (wide) (pixels - gap.roundToPx() - primary.roundToPx()).toDp() else maxWidth
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap)) {
                Column(Modifier.width(primary), verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
                    Text("LiteRT-LM", style = MaterialTheme.typography.titleLarge)
                    RuntimeSummary(uiState, onLoad, onUnload, onBenchmark, onCancelBenchmark)
                    AppMemoryWarning(resources, uiState.profile.memoryWarningMiB)
                    HardwareSummary(resources, onOpenHardware)
                    uiState.benchmark?.let { BenchmarkMeasurements(it) }
                }
                if (selected != null) {
                    Column(Modifier.width(secondary),
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                        LocalModelProfileEditor(selected, uiState.profile, uiState.presets, uiState.logicalProcessors,
                            enabled = !uiState.runtimeBusy && !uiState.isScanning, onSave = onSaveProfile)
                        if (uiState.isSavingProfile) LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
private fun RuntimeSummary(
    ui: LocalModelUiState,
    load: () -> Unit,
    unload: () -> Unit,
    benchmark: () -> Unit,
    cancel: () -> Unit
) {
    val status = ui.runtimeStatus
    val loaded = status.backend != null
    val selected = ui.activeModel
    val message = when {
        ui.runtimeCommand == RuntimeCommand.UNLOAD -> "Unloading model…"
        ui.runtimeCommand == RuntimeCommand.LOAD -> "Loading model…"
        ui.runtimeError != null && !loaded -> "Engine error"
        else -> status.summary()
    }
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) {
        Text(message, Modifier.padding(AppSpacing.small), style = MaterialTheme.typography.labelLarge.withTabularFigures())
    }
    if (loaded) Text(status.modelName ?: status.modelId.orEmpty(), style = MaterialTheme.typography.bodyMedium)
    if (ui.runtimeBusy && !ui.isSavingProfile) LinearProgressIndicator(Modifier.fillMaxWidth())
    status.notice?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    ui.runtimeError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium.withTabularFigures()) }
    when {
        selected == null -> Text("Select an available model above to load it.")
        !selected.isAvailable -> Text("Model unavailable. Check the path and rescan.")
        loaded && !ui.selectedLoaded -> Text("Loading or benchmarking ${selected.name} replaces the loaded model.")
        else -> Text("Load and benchmark use the saved profile.", style = MaterialTheme.typography.bodyMedium)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
        if (ui.isBenchmarking) {
            Button(onClick = cancel) { Text("Cancel benchmark") }
        } else {
            if (loaded && (ui.selectedLoaded || selected?.isAvailable != true)) {
                Button(onClick = unload, enabled = !ui.runtimeBusy) { Text("Unload model") }
            } else {
                Button(onClick = load, enabled = ui.canRun) { Text("Load model") }
                if (loaded) OutlinedButton(onClick = unload, enabled = !ui.runtimeBusy) { Text("Unload model") }
            }
            OutlinedButton(onClick = benchmark, enabled = ui.canRun) { Text("Run benchmark") }
        }
    }
}

@Composable
private fun HardwareSummary(resources: DesktopResources?, open: () -> Unit) {
    HorizontalDivider()
    var expanded by remember { mutableStateOf(false) }
    TextButton({ expanded = !expanded }) { Text(if (expanded) "Hide hardware monitor" else "Hardware monitor") }
    if (!expanded) return
    val readings = listOfNotNull(
        resources?.appCpu?.let { "App CPU ${(100 * it).roundToInt()}%" },
        resources?.appRss?.let { "Memory ${it / (1024 * 1024)} MiB" }
    )
    if (readings.isNotEmpty()) {
        Text(readings.joinToString(" · "), style = MaterialTheme.typography.bodyMedium.withTabularFigures())
    }
    OutlinedButton(onClick = open) { Text("Open hardware details") }
}

/** Shows the running phase and actual backend, including unloaded or loading states. */
internal fun LocalInferenceStatus.summary(): String = when (activity) {
    LocalInferenceActivity.LOADING -> "Loading model…"
    LocalInferenceActivity.GENERATING -> "Generating on $backend…"
    LocalInferenceActivity.BENCHMARKING -> "Benchmarking on $backend…"
    LocalInferenceActivity.IDLE -> backend?.let { "Ready · ${it.name}" } ?: "Model unloaded"
}

/** Shows an advisory warning when the current RSS measurement exceeds the profile threshold. */
@Composable
internal fun AppMemoryWarning(resources: DesktopResources?, thresholdMiB: Int?) {
    if (resources?.exceedsMemoryWarning(thresholdMiB) == true) {
        Text("App resident memory exceeds the $thresholdMiB MiB warning threshold.", style = MaterialTheme.typography.bodySmall.withTabularFigures(), color = MaterialTheme.colorScheme.error)
    }
}

/** Displays native benchmark results for the model and backend that actually ran. */
@Composable
internal fun BenchmarkMeasurements(benchmark: CompletedLocalBenchmark) {
    val result = benchmark.result
    ProvideTextStyle(MaterialTheme.typography.bodyMedium.withTabularFigures()) {
        val speculative = if (result.speculativeDecoding) " · speculative decoding" else ""
        Text("Last benchmark · ${benchmark.modelName} · ${result.backend}$speculative",
            style = MaterialTheme.typography.titleSmall)
        val threads = benchmark.cpuThreads?.let { " · $it CPU threads" }.orEmpty()
        Text("${benchmark.contextTokens} context tokens$threads", style = MaterialTheme.typography.bodySmall.withTabularFigures())
        Text(result.initializationSeconds?.let { "Initialized in ${it.rounded()} s" } ?: "Reused loaded engine")
        Text("First token · ${result.firstTokenSeconds.rounded()} s")
        Text("Prefill · ${result.prefillTokens} tokens at ${result.prefillTokensPerSecond.rounded()} tok/s")
        Text("Decode · ${result.decodeTokens} tokens at ${result.decodeTokensPerSecond.rounded()} tok/s")
    }
}

/** Rounds a measurement to two decimal places for display. */
internal fun Double.rounded(): String = if (isFinite()) (round(this * 100) / 100).toString() else "Unavailable"

/** Previews native timing results and the memory warning. */
@Preview
@Composable
private fun LocalInferenceResultsPreview() {
    MaterialTheme {
        LocalInferenceSettings(
            LocalModelUiState(
                profile = LocalModelProfile(memoryWarningMiB = 1024),
                runtimeStatus = LocalInferenceStatus(backend = LocalBackend.GPU),
                benchmark = CompletedLocalBenchmark("gemma", "Gemma 4 E4B", 4096, null,
                    LocalBenchmarkResult(LocalBackend.GPU, false, 12.1, 0.8, 34, 128, 72.6, 24.5))
            ), DesktopResources(10, appRss = 2L shl 30), { _, _ -> }, {}, {}, {}, {}
        )
    }
}

/** Previews the cancel control and status while the benchmark has the native engine. */
@Preview
@Composable
private fun LocalInferenceRunningPreview() {
    MaterialTheme {
        LocalInferenceSettings(
            LocalModelUiState(
                isBenchmarking = true,
                runtimeStatus = LocalInferenceStatus(LocalInferenceActivity.BENCHMARKING, LocalBackend.CPU)
            ), null, { _, _ -> }, {}, {}, {}, {}
        )
    }
}
