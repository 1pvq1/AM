package com.example.androidmaiden.presentation.ui.screens.hardware

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.hardware.model.*
import com.example.androidmaiden.presentation.ui.screens.settings.llm.components.AppMemoryWarning
import com.example.androidmaiden.presentation.viewmodel.*
import kotlin.math.*

/** Displays every source on the same CPU timeline and memory panels. */
@Composable
internal fun DesktopResourceCanvas(state: DesktopHardwareState, display: HardwareDisplay) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = maxWidth >= 650.dp
        val panelHeight = if (wide) Modifier.heightIn(min = 290.dp) else Modifier
        if (wide) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CpuHistoryPanel(state, display, panelHeight.weight(1.15f))
                MemoryPanel(state, display, panelHeight.weight(1f))
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CpuHistoryPanel(state, display)
                MemoryPanel(state, display, Modifier.heightIn(min = 250.dp))
            }
        }
    }
}

/** Plots each selected CPU series against the same 0–100% scale. */
@Composable
private fun CpuHistoryPanel(
    state: DesktopHardwareState,
    display: HardwareDisplay,
    modifier: Modifier = Modifier
) {
    val system = MaterialTheme.colorScheme.primary
    val app = MaterialTheme.colorScheme.tertiary
    MetricPanel("CPU usage", Icons.Default.Speed, modifier) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (display != HardwareDisplay.APP) CpuLegend("System", state.sample?.systemCpu, system)
            if (display != HardwareDisplay.SYSTEM) CpuLegend("App", state.sample?.appCpu, app)
        }
        val grid = MaterialTheme.colorScheme.outlineVariant
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(
                Modifier.height(124.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                listOf("100%", "50%", "0%").forEach { label ->
                    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Canvas(
                Modifier.weight(1f).height(124.dp).padding(vertical = 6.dp)
                    .semantics { contentDescription = "Recent CPU usage on a scale from zero to one hundred percent" }
            ) {
                for (fraction in listOf(0f, 0.5f, 1f)) {
                    val y = size.height * fraction
                    drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                }
                if (display != HardwareDisplay.APP) drawCpuSeries(state.cpuHistory.map { it.system }, system)
                if (display != HardwareDisplay.SYSTEM) drawCpuSeries(state.cpuHistory.map { it.app }, app)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Earlier", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Now", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Draws a bounded time series, leaving gaps where a measurement was unavailable. */
private fun DrawScope.drawCpuSeries(values: List<Double?>, color: Color) {
    val path = Path()
    val step = size.width / (DESKTOP_CPU_HISTORY_LIMIT - 1)
    var previous: Offset? = null
    values.forEachIndexed { index, value ->
        if (value == null) {
            previous = null
        } else {
            val point = Offset(
                size.width - step * (values.lastIndex - index),
                size.height * (1f - value.toFloat().coerceIn(0f, 1f))
            )
            if (previous == null) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
            if (index == values.lastIndex) drawCircle(color, 3.dp.toPx(), point)
            previous = point
        }
    }
    drawPath(path, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
}

/** Labels a CPU trace with its latest measured value. */
@Composable
private fun CpuLegend(label: String, value: Double?, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Text(label, style = MaterialTheme.typography.labelLarge)
        Text(value.asPercent(), style = MaterialTheme.typography.labelLarge, color = color)
    }
}

/** Compares each measured memory value to the available capacity for its source. */
@Composable
private fun MemoryPanel(
    state: DesktopHardwareState,
    display: HardwareDisplay,
    modifier: Modifier = Modifier
) {
    val sample = state.sample
    val capacity = sample?.totalMemory
    MetricPanel("Memory usage", Icons.Default.Memory, modifier) {
        if (display != HardwareDisplay.APP) {
            val nonFree = capacity?.let { total ->
                sample?.freeMemory?.let { free -> (total - free).coerceAtLeast(0) }
            }
            MemoryMeter("Non-free physical RAM", nonFree, capacity, MaterialTheme.colorScheme.primary)
        }
        if (display != HardwareDisplay.SYSTEM) {
            MemoryMeter("App resident memory", sample?.appRss, capacity, MaterialTheme.colorScheme.tertiary)
            MemoryMeter("JVM heap", sample?.heapUsed, sample?.heapMax, MaterialTheme.colorScheme.secondary)
            AppMemoryWarning(sample, state.warningMiB)
        }
    }
}

/** Renders a memory reading and animates the capacity meter when actual values are available. */
@Composable
internal fun MemoryMeter(label: String, value: Long?, capacity: Long?, color: Color) {
    val fraction = capacity?.takeIf { it > 0 }?.let { total -> value?.toDouble()?.div(total) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(
                if (value != null && capacity != null) "${value.asMemory()} / ${capacity.asMemory()}" else value.asMemory(),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        if (fraction != null) {
            val progress by animateFloatAsState(fraction.toFloat().coerceIn(0f, 1f), label = label)
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = color)
        } else {
            Box(Modifier.fillMaxWidth().height(4.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape))
        }
    }
}

/** Uses the active Material theme to frame a chart and its readings. */
@Composable
private fun MetricPanel(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}

/** Formats a nullable CPU fraction as a percentage. */
private fun Double?.asPercent(): String = this?.let { "${(it * 100).roundToInt()}%" } ?: "Unavailable"

/** Formats byte readings, including small changes in resident memory. */
internal fun Long?.asMemory(): String = when {
    this == null -> "Unavailable"
    this >= (1L shl 30) -> "${round(this / (1L shl 30).toDouble() * 100) / 100} GiB"
    else -> "${round(this / (1L shl 20).toDouble() * 100) / 100} MiB"
}
