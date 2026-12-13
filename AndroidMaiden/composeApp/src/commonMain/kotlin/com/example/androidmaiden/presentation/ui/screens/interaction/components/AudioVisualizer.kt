package com.example.androidmaiden.presentation.ui.screens.interaction.components

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import com.example.androidmaiden.domain.service.WaveformFrame
import com.example.androidmaiden.presentation.ui.theme.core.ChatSpacing
import kotlin.math.sin
import kotlin.math.sqrt

internal enum class VoiceWaveformStyle { BARS, RIBBON }

private const val BAND_COUNT = 16
private const val RIBBON_SUBDIVISIONS = 3

/** Reads the meter in the draw phase, so frames don't recompose the composer. */
@Composable
internal fun AudioVisualizer(
    frames: State<WaveformFrame>,
    style: VoiceWaveformStyle,
    limitMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val color = MaterialTheme.colorScheme.primary
    val axis = MaterialTheme.colorScheme.outlineVariant
    val path = remember { Path() }
    val baseline = with(LocalDensity.current) { ChatSpacing.hairline.toPx() }
    val outline = remember(baseline) { Stroke(baseline) }

    Canvas(modifier) {
        val center = size.height / 2f
        drawLine(axis, Offset(0f, center), Offset(size.width, center), strokeWidth = baseline)
        if (limitMotion) return@Canvas

        val frame = frames.value
        val slot = size.width / BAND_COUNT
        val bar = slot * 0.48f
        val radius = CornerRadius(bar / 2f)
        val height = center * 0.90f
        when (style) {
            VoiceWaveformStyle.BARS -> {
                for (band in 0 until BAND_COUNT) {
                    val amplitude = frame.amplitude(band) * height
                    val span = maxOf(baseline, amplitude)
                    drawRoundRect(
                        color = color.copy(alpha = if (amplitude < baseline) 0.30f else 0.88f),
                        topLeft = Offset(slot * (band + 0.5f) - bar / 2f, center - span),
                        size = Size(bar, span * 2),
                        cornerRadius = radius
                    )
                }
            }
            VoiceWaveformStyle.RIBBON -> {
                path.rewind()
                path.moveTo(0f, center)
                val steps = (BAND_COUNT - 1) * RIBBON_SUBDIVISIONS
                for (step in 1..steps) {
                    val x = size.width * step / steps
                    path.lineTo(x, center - frame.ribbonAmplitude(step, steps) * height)
                }
                for (step in steps downTo 1) {
                    val x = size.width * step / steps
                    path.lineTo(x, center + frame.ribbonAmplitude(step, steps) * height)
                }
                path.close()
                drawPath(path, color.copy(alpha = 0.16f))
                drawPath(path, color.copy(alpha = 0.82f), style = outline)
            }
        }
    }
}

private fun WaveformFrame.amplitude(band: Int): Float {
    bands.getOrNull(band)?.let { return it.coerceIn(0f, 1f) }
    val envelope = sqrt(level.coerceIn(0f, 1f))
    val harmonic = 0.58f + 0.42f * sin(band * 0.68f + (elapsedMillis % 6_000L) / 155f)
    return envelope * harmonic
}

private fun WaveformFrame.ribbonAmplitude(step: Int, steps: Int): Float {
    val position = step.toFloat() / RIBBON_SUBDIVISIONS
    val lower = position.toInt()
    val fraction = position - lower
    val blend = fraction * fraction * (3f - 2f * fraction)
    val amplitude = amplitude(lower) * (1f - blend) + amplitude((lower + 1).coerceAtMost(BAND_COUNT - 1)) * blend
    return amplitude * sin(step.toFloat() / steps * kotlin.math.PI).toFloat()
}
