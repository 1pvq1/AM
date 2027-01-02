package com.example.androidmaiden.presentation.ui.screens.music.library

import com.example.androidmaiden.core.util.formatDateTime
import com.example.androidmaiden.data.local.FileBucket
import com.example.androidmaiden.presentation.ui.screens.fileSystem.classify.cells.sizeBucketLabel
import com.example.androidmaiden.presentation.ui.components.IndexAnchor
import com.example.androidmaiden.presentation.ui.screens.fileSystem.classify.cells.Section
import com.example.androidmaiden.presentation.ui.screens.fileSystem.classify.cells.sections
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTrack

internal enum class MusicOrder(val label: String) {
    Name("music_name"), Folder("dev_folder"), Date("music_date"), Format("music_format"), Size("music_size")
}

internal val MusicTrack.format get() = name.substringAfterLast('.', "").uppercase().ifBlank { "—" }
internal val MusicTrack.folderName get() =
    listOfNotNull(directory?.name, relativeFolder.takeIf { it.isNotBlank() }).joinToString("/")

internal data class MusicListing(val tracks: List<MusicTrack>, val groups: List<Section>, val order: MusicOrder) {
    val anchors = groups.map {
        val title = it.bucket.label
        val short = if (order == MusicOrder.Date) title.takeLast(2) else title.substringAfterLast('/').take(3)
        IndexAnchor(title, short, title, it.header)
    }
}

internal fun listTracks(
    folders: List<MusicFolder>,
    location: LibraryLocation.Tracks,
    query: String,
    order: MusicOrder,
    descending: Boolean
): MusicListing {
    val search = query.trim()
    val tracks = folders.asSequence()
        .filter { location.folderId == null || location.folderId == it.directory.id }
        .flatMap { it.contents?.tracks.orEmpty() }
        .filter { it.name.contains(search, true) || it.folderName.contains(search, true) }
        .distinctBy { it.identity }
    return groupTracks(tracks.toList(), order, descending)
}

internal fun groupTracks(tracks: List<MusicTrack>, order: MusicOrder, descending: Boolean): MusicListing {
    val grouped = tracks.groupBy { track ->
        when (order) {
            MusicOrder.Name -> track.name.firstOrNull()?.uppercaseChar()?.takeIf { it in 'A'..'Z' }?.toString() ?: "#"
            MusicOrder.Size -> track.sizeBytes?.let { size ->
                when {
                    size >= 1073741824L -> "3"
                    size >= 524288000L -> "2"
                    size >= 104857600L -> "1"
                    else -> "0"
                }
            } ?: "—"
            MusicOrder.Format -> track.format
            MusicOrder.Folder -> track.folderName.ifBlank { "—" }
            MusicOrder.Date -> track.modifiedMs?.let { formatDateTime(it).take(7) } ?: "—"
        }
    }
    val labels = grouped.keys.sortedWith(compareBy<String> { it.lowercase() }.thenBy { it })
    val byName = compareBy<MusicTrack> { it.name.lowercase() }.thenBy { it.identity }
    val comparator = when (order) {
        MusicOrder.Date -> compareBy<MusicTrack> { it.modifiedMs }.then(byName)
        MusicOrder.Size -> compareBy<MusicTrack> { it.sizeBytes }.then(byName)
        else -> byName
    }
    val buckets = mutableListOf<FileBucket>()
    val sorted = buildList {
        for (label in if (descending) labels.asReversed() else labels) {
            val entries = grouped.getValue(label)
            val title = if (order == MusicOrder.Size && label != "—") sizeBucketLabel(label) else label
            buckets += FileBucket(title, entries.size)
            addAll(entries.sortedWith(if (descending) comparator.reversed() else comparator))
        }
    }
    return MusicListing(sorted, sections(buckets), order)
}

internal fun queueAnchors(size: Int): List<IndexAnchor<Int>> {
    if (size <= 20) return emptyList()
    val interval = maxOf(10, (size + 29) / 30)
    return (0 until size step interval).map {
        val first = (it + 1).toString()
        IndexAnchor(first, first, "$first–${minOf(it + interval, size)}", it)
    }
}
