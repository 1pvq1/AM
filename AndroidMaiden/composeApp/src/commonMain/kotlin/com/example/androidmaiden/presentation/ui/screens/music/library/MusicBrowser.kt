package com.example.androidmaiden.presentation.ui.screens.music.library

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.screens.fileSystem.classify.FileSortMenu
import com.example.androidmaiden.presentation.ui.screens.music.MusicSelection
import com.example.androidmaiden.presentation.ui.screens.music.MusicUiState
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTrack
import com.example.androidmaiden.presentation.ui.theme.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private sealed interface SearchResult {
    data object Loading : SearchResult
    data object Failure : SearchResult
    data class Ready(val listing: MusicListing) : SearchResult
}

@Composable
internal fun MusicBrowser(
    source: MusicLibraryState,
    location: LibraryLocation.Tracks,
    session: MusicUiState,
    sources: () -> Unit,
    refresh: () -> Unit,
    cancel: () -> Unit,
    send: (List<MusicTrack>, QueueAction) -> Unit,
    addFolder: (() -> Unit)? = null,
    files: (() -> Unit)? = null,
    selection: MusicSelection = MusicSelection.Idle,
    play: (MusicTrack) -> Unit
) {
    val tier = LocalPanelTier.current
    val peek = tier == PanelTier.Peek
    var mode by rememberSaveable { mutableStateOf(MusicLibraryViewMode.GROUPED) }
    var jump by remember { mutableStateOf<String?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    val folder = source.folders.find { it.directory.id == location.folderId }
    val search = key(location.folderId) { rememberTextFieldState() }
    val query = search.text.toString()
    var order by rememberSaveable { mutableStateOf(MusicOrder.Name) }
    var descending by rememberSaveable { mutableStateOf(false) }
    // Avoid hashing the entire library on every transport update.
    val revision = remember(source.folders) { Any() }
    var retry by remember { mutableIntStateOf(0) }
    val request = remember(revision, location, query, order, descending, retry) { Any() }
    var searchResult by remember(request) { mutableStateOf<SearchResult>(SearchResult.Loading) }
    LaunchedEffect(request) {
        // Retain selection and IME composition across partial edits. A superseded
        // request can only write to its own state, never the current result.
        val sort = order
        val reverse = descending
        val folders = source.folders
        if (query.isNotEmpty()) delay(150)
        searchResult = try {
            withContext(Dispatchers.Default) {
                SearchResult.Ready(listTracks(folders, location, query, sort, reverse))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            SearchResult.Failure
        }
    }
    val result = (searchResult as? SearchResult.Ready)?.listing
    val currentId = session.current?.identity
    val hasCurrent = remember(result, currentId) { result?.tracks?.any { it.identity == currentId } == true }
    val busy = source.busy || selection == MusicSelection.Picking
    val queued = remember(session.queue) { session.queue.mapTo(mutableSetOf()) { it.identity } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(sources) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource("music_folders")) }
        Text(folder?.directory?.name ?: stringResource("music_tracks"), Modifier.weight(1f),
            maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
        if (peek) IconButton({ searching = !searching }) {
            Icon(Icons.Default.Search, stringResource("catalog_find"))
        }
        if (hasCurrent) IconButton({ jump = currentId }) {
            Icon(Icons.Default.MyLocation, stringResource("music_jump"))
        }
        ViewPicker(mode) { mode = it }
        if (!peek || searching || source.busy) IconButton(if (source.busy) cancel else refresh) {
            if (source.busy) Icon(Icons.Default.Close, stringResource("catalog_cancel"))
            else Icon(Icons.Default.Refresh, stringResource("catalog_refresh"))
        }
    }
    if (!peek || searching || query.isNotEmpty()) MusicSearchField(search)
    if (!peek || searching) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = AppSpacing.medium),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.small), verticalAlignment = Alignment.CenterVertically) {
        FileSortMenu(MusicOrder.entries, order, descending, { stringResource(it.label) },
            { order = it; descending = it == MusicOrder.Date || it == MusicOrder.Size }, { descending = !descending })
        if (result != null && result.tracks.isNotEmpty()) {
            FilledTonalButton({ send(result.tracks, QueueAction.Add) }, enabled = !busy) {
                Text("${stringResource(if (tier == PanelTier.Expanded) "music_append" else "music_add_all")} · ${result.tracks.size}",
                    style = MaterialTheme.typography.labelLarge.withTabularFigures())
            }
            if (tier == PanelTier.Expanded) {
                if (session.current != null) TextButton({ send(result.tracks, QueueAction.Replace) }, enabled = !busy) {
                    Text(stringResource("music_replace"))
                }
            } else if (session.current != null) {
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton({ menu = true }, enabled = !busy) {
                        Icon(Icons.Default.MoreVert, stringResource("music_manage"))
                    }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource("music_replace")) }, onClick = {
                            menu = false
                            send(result.tracks, QueueAction.Replace)
                        })
                    }
                }
            }
        }
        if (tier == PanelTier.Expanded) {
            if (addFolder != null) OutlinedButton(addFolder, enabled = !busy) {
                Text(stringResource("music_add_folder"))
            }
            if (files != null) OutlinedButton(files, enabled = !busy) { Text(stringResource("music_pick")) }
        }
    }
    val message = when {
        selection == MusicSelection.Failed -> "music_pick_failure"
        selection == MusicSelection.Cancelled -> "music_cancelled"
        selection == MusicSelection.Picking -> "music_picking"
        source.status == LibraryStatus.Failed -> "music_folder_failure"
        source.status == LibraryStatus.Cancelled -> "music_cancelled"
        source.status == LibraryStatus.Duplicate -> "music_duplicate"
        folder?.contents?.partial == true -> "music_partial"
        else -> null
    }
    if (message != null) Text(stringResource(message), Modifier.padding(horizontal = AppSpacing.medium),
        style = MaterialTheme.typography.bodySmall)
    if (source.busy || searchResult == SearchResult.Loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (searchResult == SearchResult.Loading) return
    if (result == null) {
        Text(stringResource("music_folder_failure"), Modifier.padding(horizontal = AppSpacing.medium))
        TextButton({ retry++ }) { Text(stringResource("catalog_retry")) }
        return
    }
    if (result.tracks.isEmpty()) {
        Text(stringResource(if (query.isBlank()) "music_folder_empty" else "music_no_matches"),
            Modifier.padding(AppSpacing.large))
        return
    }
    MusicCollection(mode, result, session, jump, { jump = null }, { mode = it },
        AlbumCommand.AddAll(!busy) { send(it, QueueAction.Add) }) { track, index ->
        val added = track.identity in queued
        MusicTrackRow(track, index, session, track.identity in session.failedTracks, { play(track) }) {
            IconButton({ send(listOf(track), QueueAction.Add) }, enabled = !busy && !added) {
                if (added) Icon(Icons.Default.Check, stringResource("music_duplicate"))
                else Icon(Icons.AutoMirrored.Filled.PlaylistAdd, stringResource("music_append"))
            }
        }
    }
}

/** Keep edits in Compose's editor buffer, independent of the async listing and its layout. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MusicSearchField(state: TextFieldState) {
    val interaction = remember { MutableInteractionSource() }
    val colors = MaterialTheme.colorScheme
    BasicTextField(
        state = state,
        modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.medium)
            .heightIn(min = OutlinedTextFieldDefaults.MinHeight),
        interactionSource = interaction,
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        decorator = { inner ->
            OutlinedTextFieldDefaults.DecorationBox(
                value = state.text.toString(),
                innerTextField = inner,
                enabled = true,
                singleLine = true,
                visualTransformation = VisualTransformation.None,
                interactionSource = interaction,
                placeholder = { Text(stringResource("catalog_find")) },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = {
                    if (state.text.isNotEmpty()) IconButton({ state.clearText() }) {
                        Icon(Icons.Default.Close, stringResource("settings_clear_search"))
                    }
                }
            )
        }
    )
}
