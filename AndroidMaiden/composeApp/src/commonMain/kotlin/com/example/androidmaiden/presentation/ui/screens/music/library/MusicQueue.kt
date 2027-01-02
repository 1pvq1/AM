package com.example.androidmaiden.presentation.ui.screens.music.library

import com.example.androidmaiden.presentation.ui.screens.music.rememberDurationReader
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import com.example.androidmaiden.presentation.ui.screens.fileSystem.classify.FileSortMenu
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.components.EdgeIndex
import com.example.androidmaiden.presentation.ui.components.IndexAnchor
import com.example.androidmaiden.presentation.ui.screens.fileSystem.Playback
import com.example.androidmaiden.presentation.ui.screens.fileSystem.formatWorkspaceSize
import com.example.androidmaiden.presentation.ui.screens.fileSystem.elapsed
import com.example.androidmaiden.presentation.ui.screens.music.MusicUiState
import com.example.androidmaiden.presentation.ui.screens.music.MusicActions
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicBadge
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTrack
import com.example.androidmaiden.presentation.ui.theme.core.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
internal fun MusicQueue(state: MusicUiState, actions: MusicActions, browse: () -> Unit, selected: () -> Unit) {
    if (state.queue.isEmpty()) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource("music_queue_empty"))
            TextButton(browse) { Text(stringResource("music_browse")) }
        }
        return
    }
    var mode by rememberSaveable { mutableStateOf(MusicLibraryViewMode.LIST) }
    var order by rememberSaveable { mutableStateOf(MusicOrder.Name) }
    var descending by rememberSaveable { mutableStateOf(false) }
    var jump by remember { mutableStateOf<String?>(null) }
    val positions = remember(state.queue) { state.queue.mapIndexed { i, t -> t.identity to i }.toMap() }
    val listing = remember(state.queue, order, descending, mode) {
        if (mode == MusicLibraryViewMode.GROUPED) groupTracks(state.queue, order, descending)
        else MusicListing(state.queue, emptyList(), order)
    }
    var confirm by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = AppSpacing.medium),
        verticalAlignment = Alignment.CenterVertically) {
        Text("${state.index + 1}/${state.queue.size}", Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium.withTabularFigures())
        ViewPicker(mode) { mode = it }
        IconButton({ jump = state.current?.identity }) {
            Icon(Icons.Default.MyLocation, stringResource("music_jump"))
        }
        IconButton({ confirm = true }) { Icon(Icons.Default.ClearAll, stringResource("music_clear")) }
    }
    if (mode == MusicLibraryViewMode.GROUPED) {
        FileSortMenu(
            MusicOrder.entries, order, descending, { stringResource(it.label) },
            { order = it; descending = it == MusicOrder.Date || it == MusicOrder.Size }, { descending = !descending })
    }
    fun select(track: MusicTrack) {
        val index = positions.getValue(track.identity)
        if (index != state.index || state.audio.phase == Playback.Failed) actions.select(index)
        selected()
    }
    MusicCollection(
        mode,
        listing,
        state,
        jump,
        { jump = null },
        { mode = it },
        AlbumCommand.PlayAll {
            actions.playGroup(it)
            selected()
        }) { track, _ ->
        val index = positions.getValue(track.identity)
        val failed = track.identity in state.failedTracks ||
                (index == state.index && state.audio.phase == Playback.Failed)
        val play = { select(track) }
        MusicTrackRow(track, index, state, failed, play) {
            var expanded by remember { mutableStateOf(false) }
            Box {
                IconButton({ expanded = true }) {
                    Icon(
                        Icons.Default.MoreVert,
                        stringResource("music_manage")
                    )
                }
                DropdownMenu(expanded, { expanded = false }) {
                    if (failed) DropdownMenuItem(
                        text = { Text(stringResource("catalog_retry")) },
                        onClick = { expanded = false; play() })
                    DropdownMenuItem(
                        text = { Text(stringResource("music_up")) }, enabled = index > 0,
                        onClick = { expanded = false; actions.move(track.identity, -1) })
                    DropdownMenuItem(
                        text = { Text(stringResource("music_down")) },
                        enabled = index < state.queue.lastIndex,
                        onClick = { expanded = false; actions.move(track.identity, 1) })
                    DropdownMenuItem(
                        text = { Text(stringResource("chat_action_remove")) },
                        onClick = { expanded = false; actions.remove(track.identity) })
                }
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(stringResource("music_clear_question")) },
        confirmButton = { TextButton({ confirm = false; actions.clear() }) { Text(stringResource("music_clear")) } },
        dismissButton = { TextButton({ confirm = false }) { Text(stringResource("catalog_cancel")) } }
    )
}

@Composable
internal fun TrackDetails(track: MusicTrack, state: MusicUiState, failed: Boolean) {
    val current = track.identity == state.current?.identity
    val known = state.durationMs.takeIf { current && it > 0 } ?: state.durations[track.identity]
    val duration = known ?: if (failed) null else trackDuration(track)
    val expanded = LocalPanelTier.current == PanelTier.Expanded
    val style = MaterialTheme.typography.labelSmall.withTabularFigures()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
        if (current) Icon(Icons.Default.GraphicEq, null,
            Modifier.size(AppSpacing.large), tint = MaterialTheme.colorScheme.primary)
        MusicBadge(track.format.take(8), compact = true)
        Text(duration?.takeIf { it > 0 }?.let(::elapsed) ?: "–:––", style = style, maxLines = 1)
        if (expanded) track.sizeBytes?.let {
            Text(formatWorkspaceSize(it), style = style, maxLines = 1)
        }
        if (failed) Text(stringResource("music_unavailable"), color = MaterialTheme.colorScheme.error,
            style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
        else Text(if (expanded) track.folderName else track.folderName.substringAfterLast('/'), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}


private val metadataSlots = Semaphore(2)

/** Probe only settled, visible rows. A missing duration never prevents opening the track. */
@Composable
private fun trackDuration(track: MusicTrack): Long? {
    val read = rememberDurationReader()
    var duration by rememberSaveable(track.path, track.modifiedMs) { mutableStateOf<Long?>(null) }
    LaunchedEffect(track) {
        if (duration != null) return@LaunchedEffect
        delay(MusicTokens.coverLoadDelay)
        duration = metadataSlots.withPermit {
            try {
                withContext(Dispatchers.Default) { read(track) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }
    }
    return duration
}

@Composable
internal fun IndexedTracks(
    list: LazyListState,
    anchors: List<IndexAnchor<Int>>,
    content: LazyListScope.() -> Unit
) {
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = list, content = content)
        if (list.canScrollForward || list.canScrollBackward) {
            val active by remember(anchors, list) {
                derivedStateOf { anchors.indexOfLast { it.target <= list.firstVisibleItemIndex }.coerceAtLeast(0) }
            }
            val scope = rememberCoroutineScope()
            var jump by remember { mutableStateOf<Job?>(null) }
            // Keep the row action at the trailing edge reachable underneath the floating index.
            EdgeIndex(anchors, active, list.isScrollInProgress, stringResource("music_index"),
                handleWidth = MusicTokens.indexWidth) { target ->
                jump?.cancel()
                jump = scope.launch { list.scrollToItem(target) }
            }
        }
    }
}
