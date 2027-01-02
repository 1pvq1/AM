package com.example.androidmaiden.presentation.ui.screens.music.library

import androidx.compose.runtime.*
import com.example.androidmaiden.domain.service.artworkSignature
import com.example.androidmaiden.presentation.ui.screens.music.player.MAX_COVER_BYTES
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTags
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTrack
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal fun interface AlbumReader {
    fun read(track: MusicTrack): MusicTags
}

@Composable
internal expect fun rememberAlbumReader(): AlbumReader

internal data class AlbumTags(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val signature: String? = null,
    val unavailable: Boolean = false
)

internal data class AlbumNode(
    val key: String,
    val name: String,
    val artist: String?,
    val tracks: List<MusicTrack>,
    val discs: Map<String, List<MusicTrack>>
)

private fun MusicTrack.parentKey() =
    directory?.let { it.id + "/" + relativeFolder } ?: path.substringBeforeLast('/', "")

internal fun albumNodes(tracks: List<MusicTrack>, metadata: Map<MusicTrack, AlbumTags>): List<AlbumNode> {
    val groups = tracks.groupBy { track ->
        val tags = metadata[track]
        tags?.signature?.let { "cover:$it" }
            ?: tags?.album?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let { "album:$it" }
            ?: "folder:${track.parentKey()}"
    }
    return groups.map { (key, items) ->
        val first = items.first()
        val tags = metadata[first]
        val name = tags?.album ?: first.folderName.ifBlank { first.name.substringBeforeLast('.') }
        val discs = items.groupBy { track ->
            listOfNotNull(metadata[track]?.album, track.folderName.takeIf { it.isNotBlank() })
                .distinct().joinToString(" · ").ifBlank { name }
        }
        AlbumNode(key, name, tags?.artist, items, discs)
    }
}

internal val LocalMusicCatalog = staticCompositionLocalOf<MusicCatalog?> { null }

/** Composition-scoped metadata, independent of playback. Only retain a bounded set of unique images. */
internal class MusicCatalog(private val reader: AlbumReader) {
    private val metadata = mutableMapOf<MusicTrack, AlbumTags>()
    private val covers = linkedMapOf<String, ByteArray>()
    private val slots = Semaphore(2)
    private var bytes = 0
    private var cachedTracks: List<MusicTrack>? = null
    private var cachedNodes = emptyList<AlbumNode>()

    fun known(track: MusicTrack) = metadata[track]

    fun retry() {
        metadata.entries.removeAll { it.value.unavailable }
        cachedTracks = null
    }

    suspend fun read(track: MusicTrack, image: Boolean = false): AlbumTags {
        val known = metadata[track]
        if (known != null && (!image || known.signature == null || known.signature in covers)) return known
        return slots.withPermit {
            try {
                val (tags, picture) = withContext(Dispatchers.Default) {
                    val raw = reader.read(track)
                    val art = raw.artwork?.takeIf { it.isNotEmpty() && it.size <= MAX_COVER_BYTES }
                    AlbumTags(raw.title?.takeIf(String::isNotBlank), raw.artist?.takeIf(String::isNotBlank),
                        raw.album?.trim()?.takeIf(String::isNotBlank), art?.let(::artworkSignature)) to art
                }
                if (picture != null && tags.signature != null && tags.signature !in covers) {
                    while (bytes + picture.size > MAX_COVER_BYTES * 4) {
                        bytes -= covers.remove(covers.keys.first())!!.size
                    }
                    covers[tags.signature] = picture
                    bytes += picture.size
                }
                metadata[track] = tags
                tags
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                AlbumTags(unavailable = true).also { metadata[track] = it }
            }
        }
    }

    suspend fun image(track: MusicTrack): ByteArray? = read(track, image = true).signature?.let(covers::get)

    suspend fun albums(tracks: List<MusicTrack>, progress: (Int) -> Unit): List<AlbumNode> {
        if (tracks == cachedTracks) return cachedNodes
        val tags = mutableMapOf<MusicTrack, AlbumTags>()
        tracks.chunked(2).forEach { batch ->
            currentCoroutineContext().ensureActive()
            coroutineScope { batch.map { async { it to read(it) } }.awaitAll() }.forEach { (track, data) ->
                tags[track] = data
            }
            progress(tags.size)
        }
        val nodes = withContext(Dispatchers.Default) { albumNodes(tracks, tags) }
        cachedNodes = nodes
        cachedTracks = tracks
        return nodes
    }
}
