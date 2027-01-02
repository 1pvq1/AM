package com.example.androidmaiden.presentation.ui.screens.music.components

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.screens.fileSystem.Playback
import com.example.androidmaiden.presentation.ui.screens.music.MusicUiState
import com.example.androidmaiden.presentation.ui.screens.music.MusicActions
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import com.example.androidmaiden.presentation.ui.theme.core.MusicTokens as Tokens
import com.example.androidmaiden.presentation.ui.theme.core.withTabularFigures
import kotlin.math.sqrt

@Composable
internal fun RecordJacket(
    state: MusicUiState,
    cover: Painter?,
    width: Dp,
    actions: MusicActions,
    openQueue: () -> Unit
) {
    val binding = width * .083f
    Box(Modifier.width(width).aspectRatio(Tokens.coverRatio).clip(MaterialTheme.shapes.medium)
        .background(MaterialTheme.colorScheme.surfaceVariant)) {
        if (cover != null) {
            Image(cover, null, Modifier.fillMaxSize().padding(start = binding), contentScale = ContentScale.Crop)
        } else {
            Icon(Icons.Default.Album, null, Modifier.align(Alignment.Center).size(width * .42f),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .6f))
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            .48f to Color.Transparent, .78f to Tokens.shadow.copy(alpha = .64f),
            1f to Tokens.shadow.copy(alpha = .87f)
        )))
        Spine(Modifier.fillMaxHeight().width(binding))
        Box(Modifier.align(Alignment.TopEnd).padding(top = width * .085f).rotate(-5f),
            contentAlignment = Alignment.Center) {
            Box(Modifier.width(width * .36f).height(AppSpacing.small).background(Tokens.seal))
            Text("${stringResource("music_stamp")}  ${(state.index + 1).toString().padStart(2, '0')}",
                Modifier.widthIn(max = width * .48f).background(Tokens.shadow.copy(alpha = .48f))
                    .padding(horizontal = AppSpacing.small), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge.withTabularFigures().copy(
                    fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Bold))
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .padding(start = binding, bottom = width * .035f),
            horizontalAlignment = Alignment.CenterHorizontally) {
            val phase = state.audio.phase
            if (phase == Playback.Playing || phase == Playback.Paused || phase == Playback.Ended) {
                CoverProgress(state, actions.seek)
            }
            MusicTransport(state, actions, openQueue)
        }
    }
}

@Composable
private fun Spine(modifier: Modifier) {
    Box(modifier.background(Tokens.spine), contentAlignment = Alignment.Center) {
        val line = Tokens.ink.copy(alpha = .22f)
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val edge = AppSpacing.hairline.toPx()
            for (x in listOf(w * .09f, w * .91f)) {
                drawLine(line, Offset(x, 0f), Offset(x, h), edge)
            }
            val count = (h * .32f / w).toInt()
            for (i in 0 until count) {
                for (center in listOf(w * (i + .6f), h - w * (i + .6f))) {
                    for (side in listOf(-1, 1)) {
                        val corner = Offset(w * .5f, center + side * w * .4f)
                        drawLine(line, Offset(w * .13f, center), corner, edge)
                        drawLine(line, Offset(w * .87f, center), corner, edge)
                    }
                    drawCircle(line, w * .09f, Offset(w * .5f, center))
                }
            }
        }
        Text(stringResource("music_title"), Modifier.requiredWidth(Tokens.spineLabelWidth).rotate(-90f),
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic),
            color = Tokens.ink.copy(alpha = .85f), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CoverProgress(state: MusicUiState, seek: (Long) -> Unit) {
    val audio = state.audio
    val duration = audio.duration.coerceAtLeast(1)
    var drag by remember(audio.path, duration) { mutableStateOf<Float?>(null) }
    val label = stringResource("music_seek")
    val fraction = drag ?: (audio.position.toFloat() / duration).coerceIn(0f, 1f)
    Slider(
        value = fraction,
        onValueChange = { drag = it },
        modifier = Modifier.fillMaxWidth(.75f).semantics { contentDescription = label },
        enabled = audio.duration > 0 && audio.phase != Playback.Ended,
        onValueChangeFinished = {
            drag?.let { seek((it * duration).toLong()) }
            drag = null
        },
        thumb = { Box(Modifier.width(AppSpacing.ringStroke).height(AppSpacing.section).background(Tokens.ink)) },
        track = { SignalMeter(state, Modifier.fillMaxWidth().height(Tokens.signal), fraction) }
    )
}

/** A rolling peak trace. Elapsed progress changes its tint, the thumb carries the seek position. */
@Composable
internal fun SignalMeter(state: MusicUiState, modifier: Modifier, fraction: Float? = null) {
    val vertical = fraction == null
    val elapsed = fraction ?: state.audio.position.toFloat() / state.audio.duration.coerceAtLeast(1)
    Canvas(modifier) {
        val length = if (vertical) size.height else size.width
        val breadth = if (vertical) size.width else size.height
        val stroke = AppSpacing.hairline.toPx()
        val steps = (length / (stroke * 2.5f)).toInt().coerceAtLeast(1)
        for (i in 0 until steps) {
            val f = (i + .5f) / steps
            val peak = state.levels.getOrNull((f * state.levels.size).toInt()) ?: 0f
            val radius = stroke + sqrt(peak) * breadth * (if (vertical) .24f else .30f)
            val center = if (vertical) Offset(breadth / 2, length * (1 - f)) else Offset(f * length, breadth / 2)
            val delta = if (vertical) Offset(radius, 0f) else Offset(0f, radius)
            drawLine(Tokens.ink.copy(alpha = if (f < elapsed) .98f else .56f),
                center - delta, center + delta, stroke, StrokeCap.Round)
        }
    }
}
