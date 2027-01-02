package com.example.androidmaiden.presentation.ui.screens.music

import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.MusicPanelLayoutMode.*
import com.example.androidmaiden.domain.model.MusicPanelPreferences
import com.example.androidmaiden.domain.service.MusicDirectory
import com.example.androidmaiden.presentation.ui.screens.music.library.AlbumReader
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicCatalog
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicOrder
import com.example.androidmaiden.presentation.ui.screens.music.library.PanelBounds
import com.example.androidmaiden.presentation.ui.screens.music.library.PanelTier
import com.example.androidmaiden.presentation.ui.screens.music.library.TreeEntry
import com.example.androidmaiden.presentation.ui.screens.music.library.albumColumns
import com.example.androidmaiden.presentation.ui.screens.music.library.groupTracks
import com.example.androidmaiden.presentation.ui.screens.music.library.treeEntries
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTags
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTrack
import kotlin.test.*
import kotlinx.coroutines.runBlocking

class MusicPanelTest {
    @Test
    fun drawerSnapsAndSplitClampsAtUsableWidths() {
        val drawer = PanelBounds(1200.dp, OVERLAY_DRAWER)
        assertEquals(496.dp, drawer.initial(MusicPanelPreferences()))
        assertEquals(320.dp, drawer.snap(360.dp))
        assertEquals(496.dp, drawer.snap(505.dp))
        assertEquals(864.dp, drawer.snap(700.dp))
        val split = PanelBounds(1200.dp, RESIZABLE_SPLIT)
        assertEquals(336.dp, split.snap(20.dp))
        assertEquals(864f, split.snap(990.dp).value, .001f)
        assertEquals(564.dp, split.snap(564.dp))
        assertEquals(320.dp, PanelBounds(840.dp, RESIZABLE_SPLIT).min)
        assertFalse(PanelBounds(360.dp, RESIZABLE_SPLIT).split)
        assertEquals(280.dp, PanelBounds(280.dp, OVERLAY_DRAWER).initial(MusicPanelPreferences()))
        assertEquals(2, albumColumns(PanelTier.Peek, 280.dp))
        assertEquals(3, albumColumns(PanelTier.Half, 480.dp))
        assertEquals(5, albumColumns(PanelTier.Expanded, 840.dp))
    }

    @Test
    fun coversMergeAcrossDiscsAndAlbumsFallbackWithoutRereads() = runBlocking {
        val tracks = List(7) {
            MusicTrack(
                "$it",
                "Song $it.mp3",
                directory = MusicDirectory("A", "Mix")
            )
        }
        var reads = 0
        val catalog = MusicCatalog(AlbumReader { track ->
            reads++
            when (track.path) {
                "0", "1" -> MusicTags(album = "Disc One", artwork = byteArrayOf(1))
                "2" -> MusicTags(album = "Disc Two", artwork = byteArrayOf(1))
                "3", "4" -> MusicTags(album = if (track.path == "3") "Album" else " album ")
                "5" -> MusicTags()
                else -> error("Moved")
            }
        })
        val albums = catalog.albums(tracks) {}
        assertEquals(listOf(3, 2, 2), albums.map { it.tracks.size })
        assertEquals(2, albums.first().discs.size)
        val expanded = listOf(albums.first().key)
        val children = treeEntries(albums, expanded).filterIsInstance<TreeEntry.Disc>()
        assertEquals(2, children.size)
        assertEquals(2, treeEntries(
            albums,
            expanded + children.first().key
        ).count { it is TreeEntry.Track })
        assertTrue(catalog.known(tracks.last())!!.unavailable)
        assertSame(albums, catalog.albums(tracks) {})
        assertEquals(7, reads)
        catalog.retry()
        catalog.albums(tracks) {}
        assertEquals(8, reads)
    }

    @Test
    fun sizeBucketsMatchTheFileManagerAtBoundaries() {
        val tracks = listOf(0L, 100L, 500L, 1024L).map {
            MusicTrack(
                "$it",
                "$it.wav",
                sizeBytes = it shl 20
            )
        }
        val sorted = groupTracks(tracks, MusicOrder.Size, true)
        assertEquals(tracks.reversed(), sorted.tracks)
        assertEquals(4, sorted.groups.size)
        assertEquals("≥ 1 GiB", sorted.groups.first().bucket.label)
    }
}
