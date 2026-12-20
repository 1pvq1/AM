package com.example.androidmaiden.presentation.ui.screens.fileSystem

import androidx.compose.ui.text.style.TextDirection
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.FileItem
import com.example.androidmaiden.presentation.privacy.LocalPrivacy
import kotlinx.coroutines.flow.StateFlow

internal enum class Playback { Idle, Loading, Playing, Paused, Ended, Failed }
internal data class AudioState(val name: String = "", val phase: Playback = Playback.Idle,
    val position: Long = 0, val duration: Long = 0, val path: String? = null)

internal interface FileActions {
    val state: StateFlow<AudioState>
    fun open(file: FileItem)
    val miniPlayerEnabled: StateFlow<Boolean>
    fun setMiniPlayerEnabled(enabled: Boolean)
    fun prepareAudio(file: FileItem)
    fun toggle()
    fun seek(position: Long)
    fun dismiss()
}

internal val LocalFileActions = staticCompositionLocalOf<FileActions?> { null }

private fun elapsed(ms: Long) = "${ms / 60000}:${(ms / 1000 % 60).toString().padStart(2, '0')}"

@Composable
internal fun MiniPlayer() {
    val actions = LocalFileActions.current ?: return
    val enabled by actions.miniPlayerEnabled.collectAsState()
    if (!enabled || LocalPrivacy.current.active) return
    val state by actions.state.collectAsState()
    if (state.phase == Playback.Idle) return
    AudioBar(state, actions::toggle, actions::seek, actions::dismiss)
}

@Composable
internal fun AudioBar(state: AudioState, toggle: () -> Unit, seek: (Long) -> Unit, dismiss: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val playing = state.phase == Playback.Playing
            IconButton(toggle, enabled = state.phase !in listOf(Playback.Failed, Playback.Loading)) {
                Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (playing) "Pause" else "Play")
            }
            Column(Modifier.weight(1f)) {
                Text(if (state.phase == Playback.Failed) "Unable to play file" else state.name,
                    style = MaterialTheme.typography.labelLarge)
                if (state.phase == Playback.Loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                else if (state.duration > 0) {
                    AudioProgress(state, seek)
                }
            }
            IconButton(dismiss) { Icon(Icons.Default.Close, "Dismiss audio") }
        }
    }
}

@Composable
internal fun AudioProgress(state: AudioState, seek: (Long) -> Unit) {
    var drag by remember(state.path, state.duration) { mutableStateOf<Float?>(null) }
    Text("${elapsed(drag?.toLong() ?: state.position)} / ${elapsed(state.duration)}",
        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum", textDirection = TextDirection.Ltr))
    Slider(drag ?: state.position.toFloat(), { drag = it }, valueRange = 0f..state.duration.toFloat(),
        onValueChangeFinished = { drag?.let { seek(it.toLong()) }; drag = null })
}
