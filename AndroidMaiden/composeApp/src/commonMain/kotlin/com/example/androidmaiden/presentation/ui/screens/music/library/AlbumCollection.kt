package com.example.androidmaiden.presentation.ui.screens.music.library

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.components.*
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTrack
import com.example.androidmaiden.presentation.ui.screens.music.rememberMusicCover
import com.example.androidmaiden.presentation.ui.theme.core.*
import kotlinx.coroutines.launch
import kotlin.collections.iterator

private sealed interface AlbumLoad {
    data class Reading(val done: Int) : AlbumLoad
    data class Ready(val nodes: List<AlbumNode>, val partial: Boolean) : AlbumLoad
    data object Cancelled : AlbumLoad
}

internal fun albumColumns(tier: PanelTier, width: Dp) = when (tier) {
    PanelTier.Peek -> 2
    PanelTier.Half -> 3
    PanelTier.Expanded -> maxOf(4, (width / MusicTokens.albumTile).toInt())
}

@Composable
internal fun AlbumCollection(
    tracks: List<MusicTrack>,
    current: String?,
    mode: MusicLibraryViewMode,
    expanded: List<String>,
    change: (List<String>) -> Unit,
    jump: String?,
    jumped: () -> Unit,
    selectMode: (MusicLibraryViewMode) -> Unit,
    command: AlbumCommand,
    row: @Composable (MusicTrack) -> Unit
) {
    val catalog = checkNotNull(LocalMusicCatalog.current)
    var load by remember(tracks, catalog) { mutableStateOf<AlbumLoad>(AlbumLoad.Reading(0)) }
    var revision by remember { mutableIntStateOf(0) }
    val cancelled = load == AlbumLoad.Cancelled
    LaunchedEffect(tracks, catalog, revision, cancelled) {
        if (!cancelled) {
            val nodes = catalog.albums(tracks) { load = AlbumLoad.Reading(it) }
            load = AlbumLoad.Ready(nodes, tracks.any { catalog.known(it)?.unavailable == true })
        }
    }
    val result = load
    if (result is AlbumLoad.Reading) {
        LinearProgressIndicator(progress = { result.done.toFloat() / tracks.size.coerceAtLeast(1) },
            modifier = Modifier.fillMaxWidth())
        Row(Modifier.padding(horizontal = AppSpacing.medium), verticalAlignment = Alignment.CenterVertically) {
            Text("${stringResource("music_indexing")} · ${result.done}/${tracks.size}", Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium.withTabularFigures())
            TextButton({ load = AlbumLoad.Cancelled }) { Text(stringResource("catalog_cancel")) }
        }
        return
    }
    if (result !is AlbumLoad.Ready || result.partial) {
        Row(Modifier.padding(horizontal = AppSpacing.medium), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(if (cancelled) "music_cancelled" else "music_tags_failed"), Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall)
            TextButton({
                catalog.retry()
                load = AlbumLoad.Reading(0)
                revision++
            }) { Text(stringResource("catalog_retry")) }
        }
    }
    if (result !is AlbumLoad.Ready) return
    val albums = result.nodes
    val active = remember(albums, current) { albums.find { it.tracks.any { t -> t.identity == current } }?.key }
    val tier = LocalPanelTier.current
    var reveal by remember { mutableStateOf<String?>(null) }
    if (mode == MusicLibraryViewMode.GRID) {
        val grid = rememberLazyGridState()
        LaunchedEffect(jump) {
            if (jump != null) {
                grid.scrollToItem(albums.indexOfFirst { it.tracks.any { t -> t.identity == jump } }.coerceAtLeast(0))
                jumped()
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            LazyVerticalGrid(GridCells.Fixed(albumColumns(tier, maxWidth)), state = grid,
                contentPadding = PaddingValues(AppSpacing.medium),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.large),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
                items(albums, key = { it.key }) { album ->
                    val selected = album.key == active
                    Column(Modifier.clickable {
                        reveal = album.key
                        change((expanded + album.key).distinct())
                        selectMode(MusicLibraryViewMode.TREE)
                    }) {
                        Box {
                            AlbumArt(album, Modifier.fillMaxWidth().aspectRatio(1f))
                            if (tier != PanelTier.Peek) Surface(Modifier.align(Alignment.BottomEnd).padding(AppSpacing.small),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.small) {
                                Text(album.tracks.size.toString(), Modifier.padding(horizontal = AppSpacing.small,
                                    vertical = AppSpacing.tiny), style = MaterialTheme.typography.labelMedium.withTabularFigures())
                            }
                            if (selected) Surface(Modifier.padding(AppSpacing.small), color = MaterialTheme.colorScheme.primary,
                                shape = MaterialTheme.shapes.small) {
                                Icon(Icons.Default.GraphicEq, null, Modifier.padding(AppSpacing.tiny))
                            }
                        }
                        Row(Modifier.padding(top = AppSpacing.tiny), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(album.name, style = MaterialTheme.typography.titleSmall.withTabularFigures(),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (tier != PanelTier.Peek) Text(album.artist ?: album.tracks.first().format,
                                    style = MaterialTheme.typography.bodySmall.withTabularFigures(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (tier == PanelTier.Expanded) AlbumAction(album.tracks, command)
                        }
                    }
                }
            }
            if (tier != PanelTier.Peek && albums.size > 20) {
                val anchors = remember(albums) { queueAnchors(albums.size) }
                val scope = rememberCoroutineScope()
                val index = anchors.indexOfLast { it.target <= grid.firstVisibleItemIndex }
                EdgeIndex(anchors, index, grid.isScrollInProgress, stringResource("music_index"),
                    handleWidth = MusicTokens.indexWidth) { scope.launch { grid.scrollToItem(it) } }
            }
        }
        return
    }
    val list = rememberLazyListState()
    fun toggle(key: String) = change(if (key in expanded) expanded - key else expanded + key)
    LaunchedEffect(jump) {
        if (jump != null) {
            val node = albums.firstOrNull { a -> a.tracks.any { it.identity == jump } }
            if (node != null) {
                val disc = node.discs.entries.first { it.value.any { t -> t.identity == jump } }
                change((expanded + node.key + node.discKey(disc.key)).distinct())
            } else jumped()
        }
    }
    val rows = remember(expanded, albums) { treeEntries(albums, expanded) }
    LaunchedEffect(rows, reveal) {
        reveal?.let { key ->
            list.scrollToItem(rows.indexOfFirst { it.key == key }.coerceAtLeast(0))
            reveal = null
        }
    }
    LaunchedEffect(rows, jump) {
        if (jump != null) {
            val index = rows.indexOfFirst { it is TreeEntry.Track && it.track.identity == jump }
            if (index >= 0) {
                list.scrollToItem(index)
                jumped()
            }
        }
    }
    val anchors = remember(rows, tier) {
        if (tier == PanelTier.Peek || rows.size < 20) emptyList()
        else rows.mapIndexedNotNull { i, entry ->
            if (entry is TreeEntry.Root) IndexAnchor(entry.key, entry.album.name.take(1), entry.album.name, i) else null
        }
    }
    IndexedTracks(list, anchors) {
        items(rows, key = { it.key }) { item ->
            Box(Modifier.animateItem()) {
                when (item) {
                    is TreeEntry.Track -> Box(Modifier.padding(start = AppSpacing.large)) { row(item.track) }
                    is TreeEntry.Root -> AlbumBranch(
                        item.album.name,
                        item.album.tracks,
                        item.album,
                        item.key in expanded,
                        item.album.key == active,
                        { toggle(item.key) },
                        command
                    )

                    is TreeEntry.Disc -> AlbumBranch(
                        item.name,
                        item.tracks,
                        null,
                        item.key in expanded,
                        false,
                        { toggle(item.key) },
                        command
                    )
                }
            }
        }
    }
}

internal sealed class TreeEntry(val key: String) {
    class Root(val album: AlbumNode) : TreeEntry(album.key)
    class Disc(key: String, val name: String, val tracks: List<MusicTrack>) : TreeEntry(key)
    class Track(val track: MusicTrack) : TreeEntry("track:" + track.identity)
}

private fun AlbumNode.discKey(name: String) = "disc:${key.length}:$key:$name"

internal fun treeEntries(albums: List<AlbumNode>, expanded: List<String>): List<TreeEntry> = buildList {
    val open = expanded.toSet()
    for (album in albums) {
        add(TreeEntry.Root(album))
        if (album.key !in open) continue
        for ((name, tracks) in album.discs) {
            if (album.discs.size > 1) {
                val key = album.discKey(name)
                add(TreeEntry.Disc(key, name, tracks))
                if (key !in open) continue
            }
            tracks.forEach { add(TreeEntry.Track(it)) }
        }
    }
}

@Composable
private fun AlbumBranch(
    name: String, tracks: List<MusicTrack>, album: AlbumNode?, open: Boolean, active: Boolean,
    toggle: () -> Unit, command: AlbumCommand
) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().background(if (active) colors.secondaryContainer else colors.surface)
        .clickable(onClick = toggle).padding(start = if (album == null) AppSpacing.section else AppSpacing.small,
            end = AppSpacing.large, top = AppSpacing.small, bottom = AppSpacing.small),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
        Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
            stringResource(if (open) "music_collapse" else "music_expand"))
        if (album != null) AlbumArt(album, Modifier.size(MusicTokens.albumThumbnail))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleSmall.withTabularFigures(),
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${stringResource("music_tracks")} · ${tracks.size}",
                style = MaterialTheme.typography.bodySmall.withTabularFigures(), color = colors.onSurfaceVariant)
        }
        AlbumAction(tracks, command)
    }
}

internal sealed class AlbumCommand(val enabled: Boolean, val run: (List<MusicTrack>) -> Unit) {
    class PlayAll(run: (List<MusicTrack>) -> Unit) : AlbumCommand(true, run)
    class AddAll(enabled: Boolean, run: (List<MusicTrack>) -> Unit) : AlbumCommand(enabled, run)
}

@Composable
private fun AlbumAction(tracks: List<MusicTrack>, command: AlbumCommand) {
    IconButton({ command.run(tracks) }, enabled = command.enabled) {
        when (command) {
            is AlbumCommand.PlayAll -> Icon(Icons.Default.PlayArrow, stringResource("music_play_all"))
            is AlbumCommand.AddAll -> Icon(Icons.AutoMirrored.Filled.PlaylistAdd, stringResource("music_add_all"))
        }
    }
}

@Composable
private fun AlbumArt(album: AlbumNode, modifier: Modifier) {
    val catalog = checkNotNull(LocalMusicCatalog.current)
    val bytes by produceState<ByteArray?>(null, album.key, catalog) { value = catalog.image(album.tracks.first()) }
    val painter = rememberMusicCover(bytes)
    val colors = MaterialTheme.colorScheme
    Box(modifier.clip(MaterialTheme.shapes.medium).background(colors.surfaceContainerHigh),
        contentAlignment = Alignment.Center) {
        if (painter != null) Image(painter, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Box(Modifier.fillMaxSize(MusicTokens.recordRatio).aspectRatio(1f).clip(CircleShape)
            .background(colors.inverseSurface), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val radius = size.minDimension / 2
                val gap = radius * (1f - MusicTokens.labelRatio) / (MusicTokens.grooveCount + 1)
                for (i in 1..MusicTokens.grooveCount) {
                    drawCircle(colors.inverseOnSurface.copy(alpha = MusicTokens.grooveOpacity),
                        radius - gap * i, style = Stroke(AppSpacing.hairline.toPx()))
                }
            }
            Box(Modifier.fillMaxSize(MusicTokens.labelRatio).clip(CircleShape)
                .background(colors.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.MusicNote, null, Modifier.fillMaxSize(MusicTokens.noteRatio), tint = colors.onPrimaryContainer)
            }
        }
    }
}
