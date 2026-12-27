package com.example.androidmaiden.presentation.ui.screens.music

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.example.androidmaiden.domain.model.AppThemeType
import com.example.androidmaiden.domain.model.ThemeMode
import com.example.androidmaiden.domain.service.FolderTracks
import com.example.androidmaiden.domain.service.LocalTrack
import com.example.androidmaiden.domain.service.MusicDirectory
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import com.example.androidmaiden.presentation.ui.theme.core.*
import org.jetbrains.compose.ui.tooling.preview.Preview

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MusicLibraryPanel(
    state: MusicLibraryState,
    hasQueue: Boolean,
    selection: MusicSelection,
    files: () -> Unit,
    pick: (MusicDirectory?) -> Unit,
    setAction: (QueueAction) -> Unit,
    use: (MusicFolder?) -> Unit,
    remove: (MusicDirectory) -> Unit,
    refresh: () -> Unit,
    cancel: () -> Unit,
    browse: (MusicFolder?) -> Unit = {}
) {
    val peek = LocalPanelTier.current == PanelTier.Peek
    val busy = state.busy || selection == MusicSelection.Picking
    val empty = state.folders.isEmpty()
    val add = state.action == QueueAction.Add
    val action = when {
        add -> "music_append"
        else -> "music_replace"
    }
    val count = remember(state.folders) {
        state.folders.flatMap { it.contents?.tracks.orEmpty() }.distinctBy { it.identity }.size
    }
    LazyColumn(
        Modifier.widthIn(max = MusicTokens.transportWidth).fillMaxSize(),
        contentPadding = PaddingValues(AppSpacing.large),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AppSpacing.medium,
            if (empty) Alignment.CenterVertically else Alignment.Top)
    ) {
        item {
            if (empty) {
                Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.primaryContainer) {
                    Icon(Icons.Default.LibraryMusic, null, Modifier.padding(AppSpacing.large).size(MusicTokens.minimumControl))
                }
                Spacer(Modifier.height(AppSpacing.large))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource("music_folders"), Modifier.weight(1f),
                    style = if (peek) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
                    textAlign = if (empty) TextAlign.Center else TextAlign.Start)
                if (peek && !empty) {
                    IconButton({ pick(null) }, enabled = !busy) {
                        Icon(Icons.Default.CreateNewFolder, stringResource("music_add_folder"))
                    }
                    IconButton(files, enabled = !busy) { Icon(Icons.Default.AudioFile, stringResource("music_pick")) }
                }
                if (!empty) IconButton(refresh, enabled = !busy) {
                    Icon(Icons.Default.Refresh, stringResource("catalog_refresh"))
                }
            }

            if (!peek) Text(stringResource("music_folder_hint"), Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = if (empty) TextAlign.Center else TextAlign.Start)
        }
        if (hasQueue && !peek) item {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                QueueAction.entries.forEach { mode ->
                    val chosen = state.action == mode
                    FilterChip(selected = chosen, enabled = !busy, onClick = { setAction(mode) },
                        leadingIcon = if (chosen) ({ Icon(Icons.Default.Check, null) }) else null,
                        label = { Text(stringResource(if (mode == QueueAction.Add) "music_append" else "music_replace")) })
                }
            }
        }

        if (!peek || empty) item {
            FlowRow(Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.small, if (empty) Alignment.CenterHorizontally else Alignment.Start),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny)) {
                Button({ pick(null) }, enabled = !busy, modifier = Modifier.testTag("music-add-folder")) {
                    Icon(Icons.Default.CreateNewFolder, null)
                    Spacer(Modifier.width(AppSpacing.small))
                    Text(stringResource("music_add_folder"))
                }
                OutlinedButton(files, enabled = !busy, modifier = Modifier.testTag("music-pick")) {
                    Icon(Icons.Default.AudioFile, null)
                    Spacer(Modifier.width(AppSpacing.small))
                    Text(stringResource("music_pick"))
                }
            }
        }
        if (state.status != LibraryStatus.Ready || selection != MusicSelection.Idle) item {
            val message = when (state.status) {
                LibraryStatus.Scanning -> "music_scanning"
                LibraryStatus.Picking -> "music_picking"
                LibraryStatus.Failed -> "music_folder_failure"
                LibraryStatus.Cancelled -> "music_cancelled"
                LibraryStatus.Empty -> "music_folder_empty"
                LibraryStatus.Duplicate -> "music_duplicate"
                LibraryStatus.Ready -> when (selection) {
                    MusicSelection.Failed -> "music_pick_failure"
                    MusicSelection.Picking -> "music_picking"
                    else -> "music_cancelled"
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(message), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                if (state.status == LibraryStatus.Scanning) {
                    TextButton(cancel) { Text(stringResource("catalog_cancel")) }
                } else if (state.status == LibraryStatus.Failed) {
                    TextButton(refresh) { Text(stringResource("catalog_retry")) }
                }
            }
        }
        if (!empty) item {
            HorizontalDivider()
            Row(Modifier.padding(top = AppSpacing.small), verticalAlignment = Alignment.CenterVertically) {
                Text("${stringResource("music_tracks")} · $count", Modifier.weight(1f)
                    .clickable(!busy && count > 0, onClickLabel = stringResource("music_browse")) { browse(null) },
                    style = MaterialTheme.typography.titleMedium.withTabularFigures())
                IconButton({ browse(null) }, enabled = !busy && count > 0) {
                    Icon(Icons.Default.Search, stringResource("music_browse"))
                }
                if (!peek && state.folders.size > 1) {
                    FilledTonalButton({ use(null) }, enabled = !busy && count > 0) {
                        Icon(if (add) Icons.AutoMirrored.Filled.PlaylistAdd else Icons.Default.PlayArrow, null)
                        Spacer(Modifier.width(AppSpacing.small))
                        Text(stringResource(if (add) "music_add_all" else "music_replace"))
                    }
                }
            }
        }
        items(state.folders, key = { it.directory.id }) { folder ->
            val entry = folder.directory
            val available = folder.contents?.tracks?.size ?: 0
            val ready = !busy && available > 0
            val note = when {
                folder.contents == null -> stringResource("music_folder_unavailable")
                folder.contents.partial -> "$available · ${stringResource("music_partial")}"
                available == 0 -> stringResource("music_folder_empty")
                else -> "${stringResource("music_tracks")} · $available"
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clickable(ready, onClickLabel = stringResource("music_browse")) { browse(folder) }
                    .padding(vertical = AppSpacing.small), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Folder, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(AppSpacing.medium))
                    Column(Modifier.weight(1f)) {
                        Text(entry.name, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleSmall)
                        Text(note, style = MaterialTheme.typography.bodySmall.withTabularFigures(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (folder.contents == null) {
                    IconButton({ pick(entry) }, enabled = !busy) {
                        Icon(Icons.Default.FolderOpen, stringResource("music_reconnect"))
                    }
                } else {
                    IconButton({ use(folder) }, enabled = ready) {
                        Icon(if (add) Icons.AutoMirrored.Filled.PlaylistAdd else Icons.Default.PlayArrow, stringResource(action))
                    }
                }
                IconButton({ remove(entry) }, enabled = !busy) {
                    Icon(Icons.Default.RemoveCircleOutline, stringResource("music_forget"))
                }
            }
        }
    }
}

@Preview(name = "Music Library", widthDp = 360, heightDp = 640, showBackground = true)
@Composable
internal fun MusicLibraryPanelPreview() {
    val folder = MusicDirectory("library", "Acoustic sessions")
    val tracks = listOf(
        LocalTrack("track-1", "Morning Light.flac", directory = folder),
        LocalTrack("track-2", "The Quiet Room.mp3", directory = folder),
        LocalTrack("track-3", "Long Summer Recording.wav", directory = folder)
    )
    val state = MusicLibraryState(
        folders = listOf(
            MusicFolder(folder, FolderTracks(tracks)),
            MusicFolder(
                MusicDirectory("archive", "Archive of recordings"),
                FolderTracks(tracks.take(2), partial = true)
            )
        )
    )

    AppTheme(
        themeType = AppThemeType.DEFAULT,
        themeMode = ThemeMode.LIGHT,
        useDynamicColor = false
    ) {
        Surface {
            MusicLibraryPanel(
                state = state,
                hasQueue = true,
                selection = MusicSelection.Idle,
                files = {},
                pick = {},
                setAction = {},
                use = {},
                remove = {},
                refresh = {},
                cancel = {}
            )
        }
    }
}