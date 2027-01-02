package com.example.androidmaiden.presentation.ui.screens.music.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.screens.fileSystem.Playback
import com.example.androidmaiden.presentation.ui.screens.music.MusicUiState
import com.example.androidmaiden.presentation.ui.screens.music.MusicActions
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import com.example.androidmaiden.presentation.ui.theme.core.MusicTokens as Tokens
import com.example.androidmaiden.presentation.ui.theme.core.VinylPalette as Paint
import com.example.androidmaiden.presentation.ui.theme.core.withTabularFigures
import kotlinx.coroutines.isActive

internal enum class PlatterSpeed(val rpm: Float) {
    LP(100f / 3f), Single(45f);

    fun degreesPerSecond() = rpm * 6f
}

/** The switch sets the physical animation speed independently of the recording's pitch. */
@Composable
private fun rememberPlatterAngle(playing: Boolean, speed: PlatterSpeed): State<Float> {
    val angle = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing, speed) {
        if (!playing || coroutineContext[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        var previous = withFrameNanos { it }
        while (isActive) {
            withFrameNanos { now ->
                val seconds = (now - previous) / 1_000_000_000f
                angle.floatValue = (angle.floatValue + seconds * speed.degreesPerSecond()) % 360f
                previous = now
            }
        }
    }
    return angle
}

/** Deck geometry is fixed in physical space. Only the record and the tonearm layers move. */
@Composable
internal fun Turntable(state: MusicUiState, cover: Painter?, actions: MusicActions, width: Dp) {
    var speed by rememberSaveable { mutableStateOf(PlatterSpeed.LP) }
    val playing = state.audio.phase == Playback.Playing
    val paused = state.audio.phase == Playback.Paused
    val rotation = rememberPlatterAngle(playing, speed)
    val progress = state.audio.position.toFloat() / state.audio.duration.coerceAtLeast(1)
    val resting = !playing && (!paused || state.audio.position == 0L)
    val armAngle by animateFloatAsState(if (resting) -24f else progress.coerceIn(0f, 1f) * 21f,
        tween(Tokens.tonearmMs), label = "Stylus")
    val shape = RoundedCornerShape(width * .03f)
    val labelSize = width * .212f
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(Modifier.width(width).aspectRatio(Tokens.deckRatio).shadow(AppSpacing.medium, shape).clip(shape)) {
            DeckLayer(Modifier.matchParentSize().graphicsLayer()) { drawPlinth() }
            Box(Modifier.offset(x = width * .305f, y = width * .276f)
                .size(labelSize).graphicsLayer { rotationZ = rotation.value }.clip(CircleShape)
                .background(Paint.label), contentAlignment = Alignment.Center) {
                if (cover != null) Image(cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else {
                    Text("AM", style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = labelSize * .08f),
                        color = Paint.paper)
                    Box(Modifier.fillMaxWidth(.58f).height(AppSpacing.ringStroke)
                        .align(Alignment.BottomCenter).offset(y = -labelSize * .23f).background(Paint.gold))
                }
            }
            DeckLayer(Modifier.matchParentSize().graphicsLayer()) { drawSpindleAndPivot(playing) }
            DeckLayer(Modifier.matchParentSize().graphicsLayer {
                transformOrigin = TransformOrigin(.852f, .190f * Tokens.deckRatio)
                rotationZ = armAngle
            }) { drawTonearm() }

            val buttonSize = maxOf(Tokens.minimumControl, width * .09f)
            Box(Modifier.offset(width * .092f - buttonSize / 2, width * .738f - buttonSize / 2)
                .size(buttonSize), contentAlignment = Alignment.Center) {
                IconButton(actions.toggle, enabled = state.audio.phase != Playback.Loading,
                    modifier = Modifier.size(buttonSize)) {
                    Box(Modifier.fillMaxSize(.8f).background(Brush.verticalGradient(Paint.metal), MaterialTheme.shapes.small)
                        .border(AppSpacing.ringStroke, Paint.black, MaterialTheme.shapes.small),
                        contentAlignment = Alignment.Center) {
                        Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                            stringResource(if (playing) "theme_action_pause" else "theme_action_play"),
                            tint = Paint.base)
                    }
                }
            }
            PlatterSwitch(speed, Modifier.offset(x = width * .175f, y = width * .78f - Tokens.minimumControl / 2)
                .width(minOf(Tokens.deckSwitch, width * .30f))) {
                speed = if (it) PlatterSpeed.Single else PlatterSpeed.LP
            }
            DeckFader(state.volume, actions.volume, width)
        }
    }
}

@Composable
private fun PlatterSwitch(speed: PlatterSpeed, modifier: Modifier, change: (Boolean) -> Unit) {
    val label = stringResource("music_platter_speed")
    val single = speed == PlatterSpeed.Single
    Row(modifier.height(Tokens.minimumControl)
        .toggleable(single, role = Role.Switch, onValueChange = change)
        .semantics {
            contentDescription = label
            stateDescription = if (single) "45 RPM" else "33⅓ RPM"
        },
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(Paint.black).padding(AppSpacing.ringStroke)) {
            for (rate in PlatterSpeed.entries) {
                val selected = speed == rate
                Box(Modifier.weight(1f).background(if (selected) Paint.gold else Paint.black, MaterialTheme.shapes.extraSmall)
                    .padding(vertical = AppSpacing.ringStroke), contentAlignment = Alignment.Center) {
                    Text(if (rate == PlatterSpeed.LP) "33⅓" else "45",
                        color = if (selected) Paint.base else Paint.paper, maxLines = 1,
                        style = MaterialTheme.typography.labelSmall.withTabularFigures())
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DeckFader(volume: Float, change: (Float) -> Unit, width: Dp) {
    val travel = width * .246f
    val label = stringResource("music_volume")
    Box(Modifier.offset(width * .93f - Tokens.minimumControl / 2, width * .437f)
        .width(Tokens.minimumControl).height(travel), contentAlignment = Alignment.Center) {
        Slider(volume, change,
            Modifier.requiredWidth(travel).rotate(-90f).semantics { contentDescription = label },
            thumb = {
                Box(Modifier.width(width * .042f).height(width * .047f).clip(MaterialTheme.shapes.extraSmall)
                    .background(Brush.horizontalGradient(Paint.metal)).border(AppSpacing.hairline, Paint.black),
                    contentAlignment = Alignment.Center) {
                    Box(Modifier.width(AppSpacing.ringStroke).fillMaxHeight().background(Paint.black))
                }
            },
            track = { Box(Modifier.fillMaxWidth().height(AppSpacing.tiny).background(Paint.black, CircleShape)) })
    }
}

/** A 1000-unit-wide drawing keeps the bearing, arm and spindle in register at every density. */
@Composable
private fun DeckLayer(modifier: Modifier, draw: DrawScope.() -> Unit) {
    Canvas(modifier) {
        scale(size.width / 1000f, pivot = Offset.Zero) { draw() }
    }
}
