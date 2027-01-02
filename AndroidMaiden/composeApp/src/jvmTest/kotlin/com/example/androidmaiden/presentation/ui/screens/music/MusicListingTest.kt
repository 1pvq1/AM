package com.example.androidmaiden.presentation.ui.screens.music

import com.example.androidmaiden.domain.service.FolderTracks
import com.example.androidmaiden.domain.service.MusicDirectory
import com.example.androidmaiden.presentation.ui.screens.music.library.LibraryLocation
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicFolder
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicOrder
import com.example.androidmaiden.presentation.ui.screens.music.library.format
import com.example.androidmaiden.presentation.ui.screens.music.library.listTracks
import com.example.androidmaiden.presentation.ui.screens.music.library.queueAnchors
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTags
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTrack
import kotlin.test.*

class MusicListingTest {
    private val album = MusicDirectory("music", "Music")
    private val all = LibraryLocation.Tracks()
    private val tracks = List(3000) {
        MusicTrack(
            "track$it",
            "${'A' + it % 26} title $it.${if (it % 2 == 0) "mp3" else "flac"}",
            directory = album,
            relativeFolder = "Season ${it % 4}",
            modifiedMs = 1672531200000 + it * 86400000L
        )
    }
    private val folders = listOf(
        MusicFolder(album, FolderTracks(tracks)),
        MusicFolder(MusicDirectory("other", "Other"), FolderTracks(tracks.take(5)))
    )

    @Test
    fun filteredAndReversedSectionsIncludeStickyHeaderOffsetsAndDeduplicateSources() {
        val listing = listTracks(folders, all, "", MusicOrder.Name, false)
        assertEquals(3000, listing.tracks.size)
        val z = listing.anchors.last()
        assertEquals("Z", z.fullLabel)
        assertEquals(listing.tracks.indexOfFirst { it.name.startsWith("Z") } + 25, z.target)
        val reverse = listTracks(folders, all, "FLAC", MusicOrder.Name, true)
        assertEquals(1500, reverse.tracks.size)
        assertEquals("Z", reverse.anchors.first().shortLabel)
        assertEquals(0, reverse.anchors.first().target)
        assertTrue(reverse.tracks.all { it.format == "FLAC" })
        assertTrue(listTracks(folders, all, "not present", MusicOrder.Name, true).anchors.isEmpty())
    }

    @Test
    fun snapshotExposesSourceAndLyricsWithoutReparsingOnProgressChanges() {
        val state = MusicUiState(tracks, 12, tags = MusicTags(lyrics = "[00:01]Hello"))
        assertEquals("music", state.sourceId)
        assertEquals("Hello", state.lyricLines.single().text)
        assertSame(state.lyricLines, state.copy(audio = state.audio.copy(position = 2000)).lyricLines)
    }

    @Test
    fun folderDateAndFormatGroupsNeverChangeTheQueueOrder() {
        val original = tracks.toList()
        assertEquals(4, listTracks(folders, all, "", MusicOrder.Folder, false).groups.size)
        assertEquals(2, listTracks(folders, all, "", MusicOrder.Format, false).groups.size)
        assertEquals(5, listTracks(
            folders,
            LibraryLocation.Tracks("other"),
            "",
            MusicOrder.Name,
            false
        ).tracks.size)
        assertEquals(tracks.last(), listTracks(folders, all, "", MusicOrder.Date, true).tracks.first())
        assertEquals(original, tracks)
        assertEquals(0, queueAnchors(3000).first().target)
        assertEquals(2900, queueAnchors(3000).last().target)
        assertTrue(queueAnchors(8).isEmpty())
    }
}
