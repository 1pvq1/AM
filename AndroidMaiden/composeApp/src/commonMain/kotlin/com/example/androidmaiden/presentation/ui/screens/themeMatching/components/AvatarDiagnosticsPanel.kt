package com.example.androidmaiden.presentation.ui.screens.themeMatching.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.AvatarPhase
import com.example.androidmaiden.domain.character.CharacterRenderState
import com.example.androidmaiden.platform.stringResource
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AvatarDiagnosticsPanel(
    readFrame: () -> CharacterRenderState,
    simulatedPhase: AvatarPhase,
    onPhaseSelected: (AvatarPhase) -> Unit,
    onReply: () -> Unit,
    onTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(stringResource(id = "avatar_diagnostics_simulate"), style = MaterialTheme.typography.labelLarge)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FilterChip(
                selected = simulatedPhase == AvatarPhase.Idle,
                onClick = { onPhaseSelected(AvatarPhase.Idle) },
                label = { Text(stringResource(id = "avatar_diagnostics_idle")) }
            )
            FilterChip(
                selected = simulatedPhase == AvatarPhase.Thinking,
                onClick = { onPhaseSelected(AvatarPhase.Thinking) },
                label = { Text(stringResource(id = "avatar_diagnostics_thinking")) }
            )
            FilledTonalButton(onClick = onReply) { Text(stringResource(id = "avatar_diagnostics_reply")) }
            FilledTonalButton(onClick = onTap) { Text(stringResource(id = "avatar_diagnostics_tap")) }
        }
        HorizontalDivider()
        DiagnosticsMeters(
            readFrame = readFrame,
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())
        )
    }
}

@Composable
private fun DiagnosticsMeters(readFrame: () -> CharacterRenderState, modifier: Modifier) {
    val frame = readFrame()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "${frame.body.action} · ${frame.phase.name}",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                "${frame.body.positionMs.roundToInt()} ms · ${frame.body.progress.asPercent()}",
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace
            )
        }
        LinearProgressIndicator(progress = { readFrame().body.progress }, modifier = Modifier.fillMaxWidth())
        Text(
            "${frame.body.stage.name.lowercase().replaceFirstChar { it.uppercaseChar() }} · ${frame.face.expression.name.lowercase()}",
            style = MaterialTheme.typography.labelMedium
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(id = "avatar_diagnostics_gaze"), style = MaterialTheme.typography.labelLarge)
                val grid = MaterialTheme.colorScheme.outlineVariant
                val marker = MaterialTheme.colorScheme.primary
                Canvas(
                    Modifier.fillMaxWidth().height(64.dp).clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                ) {
                    drawLine(grid, Offset(0f, center.y), Offset(size.width, center.y))
                    drawLine(grid, Offset(center.x, 0f), Offset(center.x, size.height))
                    val gaze = readFrame().face.gaze
                    val radius = 4.dp.toPx()
                    drawCircle(
                        marker,
                        radius,
                        Offset(
                            center.x + gaze.x * (center.x - radius),
                            center.y + gaze.y * (center.y - radius)
                        )
                    )
                }
                MotionValue("X", frame.face.gaze.x.asPercent())
                MotionValue("Y", frame.face.gaze.y.asPercent())
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MotionValue(stringResource(id = "avatar_diagnostics_roll"), frame.body.headRollDegrees.asDegrees())
                MotionValue(stringResource(id = "avatar_diagnostics_nod"), frame.body.replyNod.asPercent())
                MotionValue(stringResource(id = "avatar_diagnostics_breathing"), frame.base.breathing.asPercent())
                MotionValue(stringResource(id = "avatar_diagnostics_blink"), frame.face.blink.asPercent())
            }
        }
    }
}

@Composable
private fun MotionValue(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        Text(value, style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace)
    }
}

private fun Float.asPercent(): String = "${(this * 100f).roundToInt()}%"

private fun Float.asDegrees(): String {
    val tenths = (this * 10f).roundToInt()
    val magnitude = abs(tenths)
    val sign = if (tenths < 0) "−" else ""
    return "$sign${magnitude / 10}.${magnitude % 10}°"
}
