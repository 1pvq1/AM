package com.example.androidmaiden.presentation.ui.screens.hardware

import androidx.compose.foundation.*
import com.example.androidmaiden.domain.models.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.hardware.model.*
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.presentation.ui.screens.settings.llm.components.*
import org.jetbrains.compose.ui.tooling.preview.*

internal enum class HardwareDisplay(val label: String) { SYSTEM("System"), APP("App"), BOTH("Both") }

/** Displays measured host and app resources beside native model activity on desktop. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DesktopHardwareContent(
    state: DesktopHardwareState,
    display: HardwareDisplay,
    onDisplay: (HardwareDisplay) -> Unit,
    onBack: () -> Unit,
    onModelSettings: () -> Unit
) {
    Scaffold(topBar = {
        BoxWithConstraints {
            val compact = maxWidth < 510.dp
            TopAppBar(
                title = {
                    Text(
                        "Hardware Monitor",
                        style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = { HardwareDisplaySelector(display, onDisplay, compact) }
            )
        }
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DesktopResourceCanvas(state, display)

            if (display != HardwareDisplay.APP) {
                SystemHardwareDetails(state.sample)
            }
            if (display != HardwareDisplay.SYSTEM) {
                ModelResourceCard(state, onModelSettings)
            } else {
                TextButton(onClick = onModelSettings) { Text("Model settings") }
            }
        }
    }
}

/** Places the same source control in the title bar across desktop window sizes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HardwareDisplaySelector(
    display: HardwareDisplay,
    onDisplay: (HardwareDisplay) -> Unit,
    compact: Boolean
) {
    SingleChoiceSegmentedButtonRow(Modifier.padding(end = if (compact) 8.dp else 16.dp)) {
        HardwareDisplay.entries.forEachIndexed { index, option ->
            SegmentedButton(
                selected = display == option,
                onClick = { onDisplay(option) },
                shape = SegmentedButtonDefaults.itemShape(index, HardwareDisplay.entries.size),
                icon = if (compact) ({}) else ({ SegmentedButtonDefaults.Icon(display == option) })
            ) { Text(option.label, maxLines = 1) }
        }
    }
}

/** Shows hardware details that only apply to the host. */
@Composable
private fun SystemHardwareDetails(sample: DesktopResources?) {
    ResourceCard("System details") {
        ResourceRow("Logical processors", sample?.logicalProcessors?.toString() ?: "Unavailable")
        ResourceRow("Physical memory", sample?.totalMemory.asMemory())
        ResourceRow("Free physical memory", sample?.freeMemory.asMemory())
        val battery = sample?.battery
        ResourceRow("Battery", battery?.let { "${it.percentage}% · ${it.powerStatus}" } ?: "Unavailable")
        if (battery != null) {
            LinearProgressIndicator(
                progress = { battery.percentage / 100f },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Shows model phases and identifies all measured memory as total app memory. */
@Composable
private fun ModelResourceCard(state: DesktopHardwareState, onModelSettings: () -> Unit) {
    ResourceCard("Local model activity", action = {
        TextButton(onClick = onModelSettings) { Text("Model settings") }
    }) {
        Text("App measurements during model activity", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        val status = state.runtime
        ResourceRow("Active model", status.modelName ?: "None loaded")
        ResourceRow("Runtime", status.summary())
        state.routing?.let { ResourceRow("Routing", listOfNotNull(it.stateLabel, it.tier?.name).joinToString(" · ")) }
        status.notice?.let { Text(it) }
        state.operations.values.sortedBy { it.activity.ordinal }.forEach { operation ->
            HorizontalDivider()
            val phase = when (operation.activity) {
                LocalInferenceActivity.LOADING -> "Load"
                LocalInferenceActivity.GENERATING -> "Generation"
                LocalInferenceActivity.BENCHMARKING -> "Benchmark"
                LocalInferenceActivity.IDLE -> "Idle"
            }
            Text("$phase · ${operation.modelName}", style = MaterialTheme.typography.titleSmall)
            ResourceRow("Outcome", operation.outcome.name.lowercase().replaceFirstChar { it.uppercase() })
            ResourceRow("Elapsed", "${operation.elapsedSeconds.rounded()} s")
            ResourceRow("Baseline RSS", operation.baselineRss.asMemory())
            MemoryMeter("Sampled peak RSS", operation.peakRss, state.sample?.totalMemory, MaterialTheme.colorScheme.tertiary)
            ResourceRow("Peak increase", operation.rssIncrease.asMemory())
        }
        state.benchmark?.let {
            HorizontalDivider()
            BenchmarkMeasurements(it)
        }
    }
}

/** Groups related measurements with a consistent title and spacing. */
@Composable
private fun ResourceCard(
    title: String,
    action: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                action?.invoke()
            }
            content()
        }
    }
}

/** Displays one resource label and readable value. */
@Composable
private fun ResourceRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

private val exampleHardwareState = DesktopHardwareState(
    routing = ModelSnapshot(Residency.Ready, "Gemma 4 E4B", DispatchMode.Quality),
    sample = DesktopResources(10, 0.14, 0.08, 16L shl 30, 2L shl 30, 4L shl 30, 256L shl 20, 3L shl 30,
        DesktopBattery(85, "AC attached")),
    runtime = LocalInferenceStatus(LocalInferenceActivity.GENERATING, LocalBackend.GPU, modelName = "Gemma 4 E4B"),
    operations = mapOf(LocalInferenceActivity.LOADING to ModelResourceUsage(
        "Gemma 4 E4B", LocalInferenceActivity.LOADING, 512L shl 20, 4L shl 30, 6.2, ModelOperationOutcome.COMPLETED
    )),
    cpuHistory = listOf(0.10, 0.23, 0.35, 0.16, 0.32, 0.43, 0.24, 0.14).map {
        DesktopCpuReading(it, it * 0.57)
    }
)

/** Previews host readings with the system filter. */
@Preview
@Composable
private fun DesktopSystemPreview() {
    MaterialTheme { DesktopHardwareContent(exampleHardwareState, HardwareDisplay.SYSTEM, {}, {}, {}) }
}

/** Previews app readings and a model phase. */
@Preview
@Composable
internal fun DesktopAppPreview() {
    MaterialTheme { DesktopHardwareContent(exampleHardwareState, HardwareDisplay.APP, {}, {}, {}) }
}

/** Previews both resource groups with missing metrics. */
@Preview
@Composable
private fun DesktopBothPreview() {
    MaterialTheme {
        DesktopHardwareContent(DesktopHardwareState(DesktopResources(10)), HardwareDisplay.BOTH, {}, {}, {})
    }
}


/** Previews the title-bar selector at a narrow desktop window size. */
@Preview(widthDp = 360, heightDp = 640)
@Composable
private fun DesktopCompactPreview() {
    MaterialTheme { DesktopHardwareContent(exampleHardwareState, HardwareDisplay.BOTH, {}, {}, {}) }
}
