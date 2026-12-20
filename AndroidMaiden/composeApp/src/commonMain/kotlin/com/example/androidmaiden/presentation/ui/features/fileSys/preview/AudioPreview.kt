package com.example.androidmaiden.presentation.ui.features.fileSys.preview

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.example.androidmaiden.presentation.ui.screens.fileSystem.*
import com.example.androidmaiden.presentation.privacy.LocalPrivacy
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.FileItem

/**
 * Composable for previewing audio files with playback controls.
 */
@Composable
fun AudioPreview(file: FileItem) {
    if (LocalPrivacy.current.active) return
    val actions = LocalFileActions.current
    if (actions == null) {
        Surface { Text("Audio playback unavailable", Modifier.padding(16.dp)) }
        return
    }
    val current by actions.state.collectAsState()
    DisposableEffect(actions, file.path) {
        actions.prepareAudio(file)
        onDispose {
            if (!actions.miniPlayerEnabled.value) actions.dismiss()
        }
    }
    val state = current.takeIf { it.path == file.path } ?: AudioState(file.name, Playback.Loading)
    AudioPreviewCard(state, actions::toggle, actions::seek, retry = { actions.prepareAudio(file) })
}

@Composable
internal fun AudioPreviewCard(
    state: AudioState,
    toggle: () -> Unit,
    seek: (Long) -> Unit,
    retry: () -> Unit
) {
    val playing = state.phase == Playback.Playing
    Box(Modifier.fillMaxSize().safeDrawingPadding().padding(top = 72.dp)
        .verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
        Card(
            modifier = Modifier.padding(16.dp).widthIn(max = 480.dp).fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f)),
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(120.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.MusicNote, null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }

                Spacer(Modifier.height(24.dp))
                Text(state.name, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Local Audio File", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.outline)

                Spacer(Modifier.height(16.dp))
                when (state.phase) {
                    Playback.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    Playback.Failed -> {
                        Text("Unable to play file")
                        TextButton(retry) { Text("Retry") }
                    }
                    else -> {
                        if (state.duration > 0) AudioProgress(state, seek)
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton({ seek((state.position - 10_000).coerceAtLeast(0)) }, enabled = state.duration > 0) {
                                Icon(Icons.Default.Replay10, "Back 10 seconds")
                            }
                            FilledIconButton(toggle, Modifier.size(64.dp)) {
                                Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    if (playing) "Pause" else "Play", Modifier.size(32.dp))
                            }
                            IconButton({ seek((state.position + 10_000).coerceAtMost(state.duration)) }, enabled = state.duration > 0) {
                                Icon(Icons.Default.Forward10, "Forward 10 seconds")
                            }
                        }
                    }
                }
            }
        }
    }
}
