package com.example.androidmaiden.presentation.ui.screens.music.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.screens.fileSystem.Playback
import com.example.androidmaiden.presentation.ui.screens.fileSystem.elapsed
import com.example.androidmaiden.presentation.ui.screens.music.MusicRepeat
import com.example.androidmaiden.presentation.ui.screens.music.MusicUiState
import com.example.androidmaiden.presentation.ui.screens.music.MusicActions
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import com.example.androidmaiden.presentation.ui.theme.core.MusicTokens as Tokens
import com.example.androidmaiden.presentation.ui.theme.core.withTabularFigures

/** Same touch target as a Material slider, with the fine track and round thumb in the player drafts. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerSlider(
    value: Float,
    label: String,
    change: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    finish: (() -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val highlight = if (enabled) colors.primary else colors.outline
    Slider(value = value, onValueChange = change, enabled = enabled, onValueChangeFinished = finish,
        modifier = modifier.semantics { contentDescription = label },
        thumb = { Box(Modifier.size(AppSpacing.medium).background(highlight, CircleShape)) },
        track = {
            Box(Modifier.fillMaxWidth().height(AppSpacing.tiny).background(colors.outlineVariant, CircleShape)) {
                Box(Modifier.fillMaxWidth(value).fillMaxHeight().background(highlight, CircleShape))
            }
        })
}

@Composable
internal fun PlayerTimeline(state: MusicUiState, actions: MusicActions, remaining: Boolean) {
    val audio = state.audio
    var drag by remember(audio.path, audio.duration) { mutableStateOf<Float?>(null) }
    val value = drag ?: (audio.position.toFloat() / audio.duration.coerceAtLeast(1)).coerceIn(0f, 1f)
    val position = drag?.let { (it * audio.duration).toLong() } ?: audio.position
    val duration = when {
        audio.duration <= 0 -> "–:––"
        remaining -> "−" + elapsed((audio.duration - position).coerceAtLeast(0)).padStart(5, '0')
        else -> elapsed(audio.duration).padStart(5, '0')
    }
    Box(Modifier.fillMaxWidth()) {
        PlayerSlider(value, stringResource("music_seek"), { drag = it }, Modifier.fillMaxWidth(),
            enabled = audio.duration > 0 && audio.phase in listOf(Playback.Playing, Playback.Paused),
            finish = {
                drag?.let { actions.seek((it * audio.duration).toLong()) }
                drag = null
            })
        Row(Modifier.fillMaxWidth().padding(top = Tokens.transportGap),
            horizontalArrangement = Arrangement.SpaceBetween) {
            val time = MaterialTheme.typography.labelMedium.withTabularFigures().copy(textDirection = TextDirection.Ltr)
            Text(elapsed(position).padStart(5, '0'), style = time)
            Text(duration, style = time)
        }
    }
}

@Composable
internal fun PlayerControls(state: MusicUiState, actions: MusicActions, vinyl: Boolean) {
    val phase = state.audio.phase
    if (phase == Playback.Loading || phase == Playback.Failed || phase == Playback.Interrupted) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) { MusicTransport(state, actions) }
        return
    }
    val playing = phase == Playback.Playing
    val colors = MaterialTheme.colorScheme
    val buttons = if (vinyl) IconButtonDefaults.iconButtonColors(contentColor = colors.onSurface)
        else IconButtonDefaults.filledTonalIconButtonColors()
    Row(Modifier.widthIn(max = Tokens.transportWidth).fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        if (vinyl) {
            IconButton({ actions.seek(0) }, enabled = phase != Playback.Ended) {
                Icon(Icons.Default.Replay, stringResource("music_cue"))
            }
        } else {
            FilledTonalIconToggleButton(checked = state.originalOrder != null, enabled = state.queue.size > 1,
                onCheckedChange = { actions.shuffle() }) {
                Icon(Icons.Default.Shuffle, stringResource("music_shuffle"))
            }
        }
        FilledTonalIconButton({ actions.select(state.index - 1) }, enabled = state.canGoBack,
            colors = buttons, modifier = Modifier.testTag("previous")) {
            Icon(Icons.Default.SkipPrevious, stringResource("music_previous"))
        }
        FilledIconButton(actions.toggle, Modifier.size(Tokens.primaryControl).testTag("play-pause"),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = colors.primary, contentColor = colors.onPrimary)) {
            Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                stringResource(if (playing) "theme_action_pause" else "theme_action_play"), Modifier.size(Tokens.playIcon))
        }
        FilledTonalIconButton({ actions.select(state.index + 1) }, enabled = state.canGoForward,
            colors = buttons, modifier = Modifier.testTag("next")) {
            Icon(Icons.Default.SkipNext, stringResource("music_next"))
        }
        if (vinyl) {
            IconButton(actions.lift, enabled = playing || (phase == Playback.Paused && state.audio.position > 0)) {
                Icon(Icons.Default.Eject, stringResource("music_lift"))
            }
        } else {
            val mode = state.repeat
            val label = when (mode) {
                MusicRepeat.Off -> "music_repeat_off"
                MusicRepeat.Queue -> "music_repeat_queue"
                MusicRepeat.Track -> "music_repeat_track"
            }
            FilledTonalIconButton(actions.repeat, colors = if (mode == MusicRepeat.Off) buttons
                else IconButtonDefaults.filledIconButtonColors()) {
                Icon(if (mode == MusicRepeat.Track) Icons.Default.RepeatOne else Icons.Default.Repeat, stringResource(label))
            }
        }
    }
}
