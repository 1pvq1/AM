package com.example.androidmaiden.presentation.ui.screens.settings.llm.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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
    onOpenHardware: () -> Unit
) {
    val status = uiState.runtimeStatus
    val busy = uiState.isBenchmarking || uiState.isSavingProfile || status.activity != LocalInferenceActivity.IDLE
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("LiteRT-LM", style = MaterialTheme.typography.titleMedium)
            Text(status.summary())
            status.notice?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            AppMemoryWarning(resources, uiState.profile.memoryWarningMiB)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (uiState.isBenchmarking) {
                    OutlinedButton(onClick = onCancelBenchmark) { Text("Cancel benchmark") }
                } else {
                    Button(onClick = onBenchmark, enabled = !busy && !uiState.isScanning && uiState.activeModel != null) {
                        Text("Run benchmark")
                    }
                }
                OutlinedButton(onClick = onUnload, enabled = !busy && status.backend != null) { Text("Unload model") }
                TextButton(onClick = onOpenHardware) { Text("Hardware Monitor") }
            }
            uiState.benchmark?.let { BenchmarkMeasurements(it) }
            uiState.activeModel?.let { selected ->
                HorizontalDivider()
                LocalModelProfileEditor(
                    selected, uiState.profile, uiState.presets, uiState.logicalProcessors,
                    enabled = !busy && !uiState.isScanning, onSave = onSaveProfile
                )
            }
        }
    }
}

/** Shows the running phase and actual backend, including unloaded or loading states. */
internal fun LocalInferenceStatus.summary(): String = when (activity) {
    LocalInferenceActivity.LOADING -> "Loading model…"
    LocalInferenceActivity.GENERATING -> "Generating on $backend…"
    LocalInferenceActivity.BENCHMARKING -> "Benchmarking on $backend…"
    LocalInferenceActivity.IDLE -> backend?.let { "Loaded on ${it.name}" } ?: "Model unloaded"
}

/** Shows an advisory warning when the current RSS measurement exceeds the profile threshold. */
@Composable
internal fun AppMemoryWarning(resources: DesktopResources?, thresholdMiB: Int?) {
    if (resources?.exceedsMemoryWarning(thresholdMiB) == true) {
        Text("App resident memory exceeds the $thresholdMiB MiB warning threshold.", color = MaterialTheme.colorScheme.error)
    }
}

/** Displays native benchmark results for the model and backend that actually ran. */
@Composable
internal fun BenchmarkMeasurements(benchmark: CompletedLocalBenchmark) {
    val result = benchmark.result
    val speculative = if (result.speculativeDecoding) " · speculative decoding" else ""
    Text("Last benchmark · ${benchmark.modelName} · ${result.backend}$speculative",
        style = MaterialTheme.typography.titleSmall)
    val threads = benchmark.cpuThreads?.let { " · $it CPU threads" }.orEmpty()
    Text("${benchmark.contextTokens} context tokens$threads", style = MaterialTheme.typography.bodySmall)
    Text(result.initializationSeconds?.let { "Initialized in ${it.rounded()} s" } ?: "Reused loaded engine")
    Text("First token · ${result.firstTokenSeconds.rounded()} s")
    Text("Prefill · ${result.prefillTokens} tokens at ${result.prefillTokensPerSecond.rounded()} tok/s")
    Text("Decode · ${result.decodeTokens} tokens at ${result.decodeTokensPerSecond.rounded()} tok/s")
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
