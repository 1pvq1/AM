package com.example.androidmaiden.presentation.ui.screens.music.library

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.components.StickySectionHeader
import com.example.androidmaiden.presentation.ui.screens.fileSystem.classify.cells.AudioListRow
import com.example.androidmaiden.presentation.ui.screens.music.MusicUiState
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTrack
import com.example.androidmaiden.presentation.ui.theme.core.*
import kotlinx.coroutines.delay
import kotlin.collections.get

internal enum class MusicLibraryViewMode(val label: String, val icon: ImageVector) {
    LIST("music_list", Icons.AutoMirrored.Filled.ViewList),
    GROUPED("music_grouped", Icons.Default.ViewAgenda),
    GRID("music_grid", Icons.Default.GridView),
    TREE("music_tree", Icons.Default.AccountTree)
}

@Composable
internal fun ViewPicker(mode: MusicLibraryViewMode, choose: (MusicLibraryViewMode) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        IconButton({ menu = true }) {
            Icon(mode.icon, stringResource("music_views") + " · " + stringResource(mode.label))
        }
        DropdownMenu(menu, { menu = false }) {
            MusicLibraryViewMode.entries.forEach { option ->
                DropdownMenuItem(text = { Text(stringResource(option.label)) },
                    leadingIcon = { Icon(option.icon, null) },
                    trailingIcon = { if (option == mode) Icon(Icons.Default.Check, null) },
                    onClick = { menu = false; choose(option) })
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MusicCollection(
    mode: MusicLibraryViewMode,
    listing: MusicListing,
    session: MusicUiState,
    jump: String?,
    jumped: () -> Unit,
    selectMode: (MusicLibraryViewMode) -> Unit,
    command: AlbumCommand,
    row: @Composable (MusicTrack, Int) -> Unit
) {
    val tracks = listing.tracks
    val positions = remember(tracks) { tracks.mapIndexed { i, track -> track.identity to i }.toMap() }
    val peek = LocalPanelTier.current == PanelTier.Peek
    var expanded by rememberSaveable { mutableStateOf(listOf<String>()) }
    when (mode) {
        MusicLibraryViewMode.GRID, MusicLibraryViewMode.TREE -> AlbumCollection(
            tracks, session.current?.identity, mode, expanded, { expanded = it }, jump, jumped, selectMode, command
        ) { track -> row(track, positions.getValue(track.identity)) }
        MusicLibraryViewMode.LIST, MusicLibraryViewMode.GROUPED -> {
            val grouped = mode == MusicLibraryViewMode.GROUPED
            val anchors = remember(listing, peek, grouped) {
                when {
                    peek -> emptyList()
                    grouped -> listing.anchors
                    else -> queueAnchors(tracks.size)
                }
            }
            fun target(id: String?): Int {
                val pos = positions[id] ?: return 0
                return if (grouped) pos + listing.groups.count { it.start <= pos } else pos
            }
            val list = key(mode, listing.order) {
                rememberLazyListState(if (command is AlbumCommand.PlayAll) target(session.current?.identity) else 0)
            }
            LaunchedEffect(jump) {
                if (jump != null) {
                    list.scrollToItem(target(jump))
                    jumped()
                }
            }
            IndexedTracks(list, anchors) {
                if (!grouped) {
                    itemsIndexed(tracks, key = { _, t -> t.identity }) { i, track -> row(track, i) }
                } else listing.groups.forEach { group ->
                    stickyHeader(key = "section:" + group.bucket.label) {
                        StickySectionHeader(group.bucket.label, group.bucket.total)
                    }
                    items(
                        group.bucket.total,
                        key = { "track:" + tracks[group.start + it].identity }) { offset ->
                        val i = group.start + offset
                        row(tracks[i], i)
                    }
                }
            }
        }
    }
}

@Composable
internal fun MusicTrackRow(
    track: MusicTrack,
    index: Int,
    state: MusicUiState,
    failed: Boolean,
    play: () -> Unit,
    trailing: @Composable () -> Unit
) {
    val current = track.identity == state.current?.identity
    val tier = LocalPanelTier.current
    val colors = MaterialTheme.colorScheme
    val leading: @Composable () -> Unit = {
        Text((index + 1).toString(), maxLines = 1, style = MaterialTheme.typography.labelLarge.withTabularFigures(),
            color = if (current) colors.primary else colors.onSurfaceVariant)
    }
    val click = Modifier.clickable(onClickLabel = stringResource("music_play_now"), onClick = play)
    if (tier == PanelTier.Peek) {
        Row(Modifier.fillMaxWidth().heightIn(min = MusicTokens.minimumControl).background(if (current) colors.secondaryContainer else colors.surface)
            .then(click).padding(start = AppSpacing.medium, end = AppSpacing.tiny),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
            leading()
            Text(track.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium.withTabularFigures())
            if (failed) Icon(Icons.Default.ErrorOutline, stringResource("music_unavailable"), tint = colors.error)
            trailing()
        }
        return
    }
    val catalog = LocalMusicCatalog.current
    val tags by produceState(catalog?.known(track), track, tier, catalog) {
        if (tier == PanelTier.Expanded && value == null) {
            delay(MusicTokens.coverLoadDelay)
            value = catalog?.read(track)
        }
    }
    AudioListRow(name = if (tier == PanelTier.Expanded) tags?.title ?: track.name else track.name,
        modifier = click, selected = current, leadingContent = leading, trailingContent = trailing,
        supportingContent = {
            Column {
                if (tier == PanelTier.Expanded) {
                    val detail = listOfNotNull(tags?.artist, tags?.album).joinToString(" · ")
                    if (detail.isNotBlank()) Text(detail, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall.withTabularFigures())
                }
                TrackDetails(track, state, failed)
            }
        })
}
