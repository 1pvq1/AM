package com.example.androidmaiden.presentation.ui.screens.fileSystem

import androidx.compose.ui.text.style.TextDirection
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.example.androidmaiden.domain.model.FileItem
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.privacy.LocalPrivacy
import kotlinx.coroutines.flow.StateFlow
import com.example.androidmaiden.presentation.ui.screens.music.LocalMusic
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import androidx.compose.ui.text.style.TextOverflow

internal enum class Playback { Idle, Loading, Playing, Paused, Ended, Failed, Interrupted }
internal data class AudioState(val name: String = "", val phase: Playback = Playback.Idle,
    val position: Long = 0, val duration: Long = 0, val path: String? = null)

internal interface FileActions {
    val state: StateFlow<AudioState>
    fun open(file: FileItem)
    val miniPlayerEnabled: StateFlow<Boolean>
    fun prepareAudio(file: FileItem)
    fun toggle()
    fun seek(position: Long)
    fun dismiss()
}

internal val LocalFileActions = staticCompositionLocalOf<FileActions?> { null }

internal fun elapsed(ms: Long) = "${ms / 60000}:${(ms / 1000 % 60).toString().padStart(2, '0')}"

@Composable
internal fun MiniPlayer() {
    if (LocalPrivacy.current.active) return
    val music = LocalMusic.current
    val actions = LocalFileActions.current
    if (music != null) {
        val options by music.options.collectAsState()
        if (!options.mini || !options.enabled) return
        val playback by music.uiState.collectAsState()
        val file = actions?.state?.collectAsState()?.value
        if (playback.current != null && file?.phase != Playback.Playing) {
            AudioBar(playback.audio.copy(name = playback.title), music::toggle, music::seek, { music.setMini(false) })
            return
        }
    }
    if (actions == null) return
    val enabled by actions.miniPlayerEnabled.collectAsState()
    if (!enabled) return
    val state by actions.state.collectAsState()
    if (state.phase == Playback.Idle) return
    AudioBar(state, actions::toggle, actions::seek, actions::dismiss)
}

@Composable
internal fun AudioBar(state: AudioState, toggle: () -> Unit, seek: (Long) -> Unit, dismiss: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.fillMaxWidth().padding(horizontal = AppSpacing.small), verticalAlignment = Alignment.CenterVertically) {
            val playing = state.phase == Playback.Playing
            IconButton(toggle, enabled = state.phase !in listOf(Playback.Failed, Playback.Loading)) {
                Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, stringResource(if (playing) "theme_action_pause" else "theme_action_play"))
            }
            Column(Modifier.weight(1f)) {
                Text(if (state.phase == Playback.Failed) stringResource("music_failed") else state.name,
                    style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (state.phase == Playback.Loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                else if (state.duration > 0) {
                    AudioProgress(state, seek)
                }
            }
            IconButton(dismiss) { Icon(Icons.Default.Close, stringResource("catalog_close")) }
        }
    }
}

@Composable
internal fun AudioProgress(state: AudioState, seek: (Long) -> Unit, enabled: Boolean = true) {
    var drag by remember(state.path, state.duration) { mutableStateOf<Float?>(null) }
    Text("${elapsed(drag?.toLong() ?: state.position)} / ${elapsed(state.duration)}",
        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum", textDirection = TextDirection.Ltr))
    Slider(drag ?: state.position.toFloat(), { drag = it }, valueRange = 0f..state.duration.toFloat(), enabled = enabled,
        onValueChangeFinished = { drag?.let { seek(it.toLong()) }; drag = null })
}
