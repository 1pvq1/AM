package com.example.androidmaiden.presentation.ui.screens.music

import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.presentation.ui.screens.music.library.LibraryLocation
import com.example.androidmaiden.presentation.ui.screens.music.library.LibraryStatus
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicLibrary
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicLibraryState
import com.example.androidmaiden.presentation.ui.screens.music.library.QueueAction
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTrack
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class MusicLibraryTest {
    private val folder = MusicDirectory("root", "Album")
    private val track = MusicTrack("one", "One.mp3")
    private val source = object : MusicFolders {
        var scanResult: suspend () -> FolderTracks = { FolderTracks(listOf(track)) }
        override suspend fun saved() = listOf(folder)
        override suspend fun register(folder: MusicDirectory, replacing: MusicDirectory?) = folder
        override suspend fun remove(folder: MusicDirectory) = Unit
        override suspend fun scan(folder: MusicDirectory) = scanResult()
    }

    @Test
    fun refreshingNeverStartsPlaybackAndOnlySuccessfulImportsChangeTheQueue() = runTest {
        val imports = mutableListOf<QueueAction>()
        val library =
            MusicLibrary(source, this, StandardTestDispatcher(testScheduler)) { tracks, action ->
                assertEquals(listOf(track), tracks)
                imports.add(action)
            }
        library.refresh()
        advanceUntilIdle()
        assertTrue(imports.isEmpty())
        assertEquals(track, library.state.value.folders.single().contents?.tracks?.single())
        library.use()
        assertEquals(listOf(QueueAction.Add), imports)
        fun choose() = library.pick({ library.picked(Result.success(folder)) })
        library.action(QueueAction.Replace)
        source.scanResult = { FolderTracks(emptyList()) }
        choose()
        advanceUntilIdle()
        assertEquals(LibraryLocation.Tracks(folder.id), library.state.value.location)
        assertTrue(library.state.value.folders.single().contents!!.tracks.isEmpty())
        source.scanResult = { error("access revoked") }
        choose()
        advanceUntilIdle()
        assertNull(library.state.value.folders.single().contents)
        assertEquals(1, imports.size)
        source.scanResult = { FolderTracks(listOf(track)) }
        library.action(QueueAction.Replace)
        choose()
        advanceUntilIdle()
        assertEquals(listOf(QueueAction.Add), imports)
        assertEquals(LibraryLocation.Tracks(folder.id), library.state.value.location)
        assertEquals(QueueAction.Add, library.state.value.action)
        library.action(QueueAction.Replace)
        library.use()
        assertEquals(listOf(QueueAction.Add, QueueAction.Replace), imports)
        assertEquals(QueueAction.Add, library.state.value.action)
        library.remove(folder)
        advanceUntilIdle()
        assertTrue(library.state.value.folders.isEmpty())
    }

    @Test
    fun cancellationAndPrivacyRejectLateResults() = runTest {
        val library = MusicLibrary(source, this) { _, _ -> fail("unexpected playback") }
        source.scanResult = { awaitCancellation() }
        library.refresh()
        runCurrent()
        library.cancel()
        assertEquals(LibraryStatus.Cancelled, library.state.value.status)
        library.pick({ error("no picker") })
        assertEquals(LibraryStatus.Failed, library.state.value.status)
        library.pick({})
        library.setEnabled(false)
        library.picked(Result.success(folder))
        advanceUntilIdle()
        assertEquals(MusicLibraryState(), library.state.value)
        library.setEnabled(true)
        library.pick({ library.picked(Result.success(null)) })
        assertEquals(LibraryStatus.Cancelled, library.state.value.status)
    }
}
