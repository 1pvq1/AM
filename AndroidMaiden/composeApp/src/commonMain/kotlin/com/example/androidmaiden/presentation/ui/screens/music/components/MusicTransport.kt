package com.example.androidmaiden.presentation.ui.screens.music.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.screens.fileSystem.AudioProgress
import com.example.androidmaiden.presentation.ui.screens.fileSystem.Playback
import com.example.androidmaiden.presentation.ui.screens.music.MusicUiState
import com.example.androidmaiden.presentation.ui.screens.music.MusicActions
import com.example.androidmaiden.presentation.ui.theme.core.MusicTokens

@Composable
internal fun MusicTransport(state: MusicUiState, actions: MusicActions, openQueue: (() -> Unit)? = null) {
    val compact = openQueue != null
    val audio = state.audio
    val playing = audio.phase == Playback.Playing
    val failed = audio.phase == Playback.Failed || audio.phase == Playback.Interrupted
    when {
        audio.phase == Playback.Loading -> {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(stringResource("music_loading"), style = MaterialTheme.typography.bodyMedium)
        }
        failed -> Text(stringResource(if (audio.phase == Playback.Failed) "music_failed" else "music_interrupted"),
            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        !compact && audio.duration > 0 -> AudioProgress(audio, actions.seek, enabled = audio.phase != Playback.Ended)
    }
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val extras = compact && !failed && audio.phase != Playback.Loading && maxWidth >= MusicTokens.minimumControl * 5
        Row(if (compact) Modifier else Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically) {
            if (extras) {
                IconToggleButton(checked = state.originalOrder != null, onCheckedChange = { actions.shuffle() },
                    enabled = state.queue.size > 1) {
                    Icon(Icons.Default.Shuffle, stringResource("music_shuffle"))
                }
            }
            IconButton({ actions.select(state.index - 1) }, enabled = state.canGoBack,
                modifier = Modifier.testTag("previous")) {
                Icon(Icons.Default.SkipPrevious, stringResource("music_previous"))
            }
            val playIcon = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow
            val playLabel = stringResource(if (playing) "theme_action_pause" else "theme_action_play")
            when {
                audio.phase == Playback.Loading -> TextButton(actions.interrupt) { Text(stringResource("catalog_cancel")) }
                failed -> TextButton(actions.toggle) { Text(stringResource("catalog_retry")) }
                compact -> IconButton(actions.toggle, Modifier.testTag("play-pause")) { Icon(playIcon, playLabel) }
                else -> FilledIconButton(actions.toggle, Modifier.size(MusicTokens.playButton).testTag("play-pause")) {
                    Icon(playIcon, playLabel, Modifier.size(MusicTokens.playIcon))
                }
            }
            IconButton({ actions.select(state.index + 1) }, enabled = state.canGoForward,
                modifier = Modifier.testTag("next")) {
                Icon(Icons.Default.SkipNext, stringResource("music_next"))
            }
            if (extras) {
                IconButton(openQueue) { Icon(Icons.AutoMirrored.Filled.QueueMusic, stringResource("music_queue")) }
            }
        }
    }
}
