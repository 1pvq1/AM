package com.example.androidmaiden.presentation.ui.screens.interaction.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.screens.interaction.ChatTurnMetrics
import com.example.androidmaiden.presentation.ui.theme.core.*
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

internal enum class ContextSeverity {
    Empty, Normal, Warning, Critical;

    fun tint(colors: ColorScheme) = when (this) {
        Empty -> colors.onSurfaceVariant
        Normal -> colors.primary
        Warning -> colors.contextWarning
        Critical -> colors.error
    }

    companion object {
        fun of(fraction: Float?) = when {
            fraction == null || fraction <= 0f -> Empty
            fraction >= .90f -> Critical
            fraction >= .70f -> Warning
            else -> Normal
        }
    }
}

internal enum class GaugeFace { Layers, Percentage }
internal enum class GaugeMotion { Still, Pulse, Breathe }

internal data class ContextReading(val fraction: Float?) {
    val severity = ContextSeverity.of(fraction)
    val percent = fraction?.let { "${(it * 100).roundToInt()}%" }

    fun face(hovered: Boolean, revealed: Boolean) = when {
        severity == ContextSeverity.Empty -> GaugeFace.Layers
        hovered || revealed || (fraction ?: 0f) >= .85f -> GaugeFace.Percentage
        else -> GaugeFace.Layers
    }

    fun motion(generating: Boolean, crossedWarning: Boolean) = when {
        severity == ContextSeverity.Empty -> GaugeMotion.Still
        generating || severity == ContextSeverity.Critical -> GaugeMotion.Breathe
        crossedWarning && severity == ContextSeverity.Warning -> GaugeMotion.Pulse
        else -> GaugeMotion.Still
    }
}

internal data class GaugeEvent(
    val model: String?, val capacity: Int?, val used: Int?, val attachments: List<String>, val generating: Boolean
) {
    fun revealsAfter(before: GaugeEvent) = before != this && (!generating ||
        before.model != model || before.capacity != capacity || before.attachments != attachments)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ContextGauge(
    metrics: ChatTurnMetrics, model: String?, attachments: List<String>, generating: Boolean, open: () -> Unit
) {
    val reading = ContextReading(metrics.promptContextFraction)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    // Freeze token events during a turn. Attachment and target changes still deserve feedback.
    val event = GaugeEvent(model, metrics.capacity, metrics.contextTokens.takeUnless { generating }, attachments, generating)
    var previous by remember { mutableStateOf(event) }
    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(event) {
        val before = previous
        previous = event
        revealed = event.revealsAfter(before)
        if (revealed) {
            delay(ChatMotion.contextRevealMillis)
            revealed = false
        }
    }
    var previousSeverity by remember { mutableStateOf(reading.severity) }
    var crossing by remember { mutableStateOf(false) }
    LaunchedEffect(reading.severity) {
        crossing = !generating && previousSeverity < ContextSeverity.Warning && reading.severity == ContextSeverity.Warning
        previousSeverity = reading.severity
    }
    val motion = reading.motion(generating, crossing)
    val glow = remember { Animatable(0f) }
    LaunchedEffect(motion) {
        glow.snapTo(0f)
        if (motion == GaugeMotion.Still || coroutineContext[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        val half = if (motion == GaugeMotion.Breathe) ChatMotion.contextBreathHalfMillis else ChatMotion.contextPulseHalfMillis
        do {
            glow.animateTo(1f, tween(half))
            glow.animateTo(0f, tween(half))
        } while (motion == GaugeMotion.Breathe && coroutineContext[MotionDurationScale]?.scaleFactor != 0f)
        crossing = false
    }

    val title = stringResource("chat_context_title")
    val used = metrics.contextTokens
    val limit = metrics.capacity
    val description = if (used != null && limit != null) {
        val ratio = stringResource("chat_context_token_ratio", used, limit)
        (if (metrics.contextEstimated) "≈ " else "") + ratio + " · " + reading.percent
    } else stringResource("chat_metric_unreported")
    val tooltip = rememberTooltipState()
    TooltipBox(positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text("$title · $description", style = MaterialTheme.typography.labelMedium.withTabularFigures()) } },
        state = tooltip) {
        IconButton(onClick = { tooltip.dismiss(); open() }, modifier = Modifier.hoverable(interaction).semantics {
            contentDescription = title
            stateDescription = description
        }) {
            GaugeDial(reading, reading.face(hovered, revealed)) { glow.value }
        }
    }
}

@Composable
internal fun GaugeDial(reading: ContextReading, face: GaugeFace, glow: () -> Float) {
    val colors = MaterialTheme.colorScheme
    val arc = reading.severity.tint(colors)
    Box(Modifier.size(ChatLayout.contextSize).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val line = ChatSpacing.ringStroke.toPx()
            val radius = size.minDimension / 2 - line
            val alpha = glow() * ChatOpacity.gaugeGlow
            if (alpha > 0f) drawCircle(arc.copy(alpha = alpha), radius, style = Stroke(line * 3))
            drawCircle(colors.outlineVariant, radius, style = Stroke(line))
            val value = reading.fraction ?: 0f
            if (value > 0f) drawArc(arc, -90f, 360f * value, false, Offset(line, line),
                Size(radius * 2, radius * 2), style = Stroke(line))
        }
        Crossfade(face, animationSpec = tween(ChatMotion.emphasisMillis)) { current ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (current == GaugeFace.Layers) {
                    Icon(Icons.Default.Layers, null, Modifier.size(ChatLayout.contextGlyphSize), tint = colors.onSurfaceVariant)
                } else {
                    val style = MaterialTheme.typography.labelSmall.compactFigures()
                    val measurer = rememberTextMeasurer()
                    val density = LocalDensity.current
                    val fitted = remember(style, measurer, density) {
                        val widest = measurer.measure("100%", style, softWrap = false).size.width
                        val space = with(density) { ChatLayout.contextReadoutWidth.toPx() }
                        style.copy(fontSize = style.fontSize * (space / widest).coerceAtMost(1f))
                    }
                    Text(reading.percent.orEmpty(), color = arc, maxLines = 1, softWrap = false,
                        textAlign = TextAlign.Center, style = fitted)
                }
            }
        }
    }
}
