package com.example.androidmaiden.presentation.ui.features.fileSys.preview

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.FileItem
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.privacy.LocalPrivacy
import com.example.androidmaiden.presentation.ui.screens.fileSystem.*
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import com.example.androidmaiden.presentation.ui.theme.core.MusicTokens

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
        AudioPreviewPanel(state.name, stringResource("music_local")) {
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

/** Shared Files and Music Announcer card. The host owns player lifetime and transport actions. */
@Composable
internal fun AudioPreviewPanel(
    title: String,
    subtitle: String,
    cover: Painter? = null,
    coverSize: Dp = MusicTokens.previewCover,
    controls: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier.padding(AppSpacing.large).widthIn(max = MusicTokens.previewWidth).fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = MaterialTheme.shapes.extraLarge
    ) {
        Column(
            Modifier.fillMaxWidth().padding(AppSpacing.section),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                Modifier.size(if (cover == null) MusicTokens.previewIcon else coverSize)
                    .clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                if (cover == null) {
                    Icon(Icons.Default.MusicNote, null, Modifier.size(MusicTokens.playButton),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer)
                } else {
                    Image(cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
            }
            Spacer(Modifier.height(AppSpacing.section))
            Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
                maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(AppSpacing.large))
            controls()
        }
    }
}
