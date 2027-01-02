package com.example.androidmaiden.presentation.ui.screens.music

import com.example.androidmaiden.presentation.ui.screens.fileSystem.AudioState
import com.example.androidmaiden.presentation.ui.screens.fileSystem.Playback
import com.example.androidmaiden.presentation.ui.screens.music.library.QueueAction
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicPlayer
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTags
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTrack
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class MusicViewModelTest {
    private val first = MusicTrack("one", "First.mp3")
    private val second = MusicTrack("two", "Second.flac")
    private val players = mutableListOf<FakePlayer>()
    private val model = MusicViewModel { FakePlayer().also { players.add(it) } }
    private val state get() = model.uiState.value

    @BeforeTest
    fun start() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun stop() {
        model.close()
        Dispatchers.resetMain()
    }

    @Test
    fun selectionDrivesPlaybackAndNaturalCompletionStopsAtTheEnd() = runTest {
        model.pick { model.picked(Result.success(listOf(first, first, second))) }
        assertEquals(Playback.Loading, state.audio.phase)
        assertEquals("First", state.title)
        runCurrent()
        assertEquals(listOf(first, second), state.queue)
        val engine = players.single()
        assertEquals(Playback.Playing, state.audio.phase)
        model.seek(200_000)
        assertEquals(90_000, engine.position)
        model.seek(-1)
        assertEquals(0, engine.position)
        model.toggle()
        assertEquals(Playback.Paused, state.audio.phase)
        model.toggle()
        assertEquals(Playback.Playing, state.audio.phase)
        engine.end.complete(Unit)
        runCurrent()
        assertEquals(second, state.current)
        assertTrue(engine.released)
        assertFalse(state.canGoForward)
        players.last().end.complete(Unit)
        runCurrent()
        assertEquals(Playback.Ended, state.audio.phase)
        assertEquals(state.audio.duration, state.audio.position)
        model.toggle()
        runCurrent()
        assertEquals(Playback.Playing, state.audio.phase)
        assertEquals(3, players.size)
        model.close()
        runCurrent()
        assertTrue(players.all { it.released })
        assertEquals(MusicUiState(), state)
    }

    @Test
    fun cancelledOrFailedSelectionKeepsPlaybackAndIgnoresStaleResults() = runTest {
        model.pick { model.picked(Result.success(listOf(first, second))) }
        runCurrent()
        val old = players.single()
        model.pick { model.picked(Result.success(emptyList())) }
        assertEquals(MusicSelection.Cancelled, state.selection)
        model.pick { error("picker unavailable") }
        assertEquals(MusicSelection.Failed, state.selection)
        assertEquals(first, state.current)
        assertFalse(old.released)
        model.select(1)
        runCurrent()
        old.seek(123)
        model.select(2)
        assertEquals("two", state.audio.path)
        assertEquals(0, state.audio.position)
        model.select(0)
        runCurrent()
        assertEquals(first, state.current)
        model.pause()
        assertEquals(Playback.Paused, state.audio.phase)
        model.pick {}
        model.close()
        model.picked(Result.success(listOf(second)))
        runCurrent()
        assertNull(state.current)
    }

    @Test
    fun failureAndInterruptionOfferARetryWithoutLosingQueue() = runTest {
        model.pick { model.picked(Result.success(listOf(first, second))) }
        model.interrupt()
        runCurrent()
        assertEquals(Playback.Interrupted, state.audio.phase)
        model.toggle()
        runCurrent()
        players.single().end.completeExceptionally(IllegalArgumentException())
        runCurrent()
        assertEquals(Playback.Failed, state.audio.phase)
        model.toggle()
        runCurrent()
        assertEquals(Playback.Playing, state.audio.phase)
        assertTrue(state.canGoForward)
    }

    @Test
    fun shuffleKeepsCurrentTrackAndChangesAutomaticAdvance() = runTest {
        model.pick { model.picked(Result.success(listOf(first, second))) }
        runCurrent()
        model.select(1)
        runCurrent()
        val current = players.last()
        model.seek(43_000)
        model.shuffle()
        assertEquals(43_000, state.audio.position)
        assertEquals(second, state.current)
        assertSame(current, players.last())
        assertEquals(listOf(second, first), state.queue)
        current.end.complete(Unit)
        runCurrent()
        assertEquals(first, state.current)
        model.shuffle()
        assertEquals(listOf(first, second), state.queue)
        assertEquals(first, state.current)
    }

    @Test
    fun volumeAndRepeatSurviveTrackChangesAndLiftResetsPausedPosition() = runTest {
        model.pick { model.picked(Result.success(listOf(first, second))) }
        runCurrent()
        model.setVolume(.35f)
        assertEquals(.35f, players.single().volume)
        model.cycleRepeat()
        assertEquals(MusicRepeat.Queue, state.repeat)
        model.select(1)
        runCurrent()
        assertEquals(.35f, players.last().volume)
        players.last().end.complete(Unit)
        runCurrent()
        assertEquals(first, state.current)
        model.cycleRepeat()
        assertEquals(MusicRepeat.Track, state.repeat)
        players.last().end.complete(Unit)
        runCurrent()
        assertEquals(first, state.current)
        assertEquals(4, players.size)
        model.seek(15_000)
        model.liftStylus()
        assertEquals(Playback.Paused, state.audio.phase)
        assertEquals(0, state.audio.position)
        model.cycleRepeat()
        assertEquals(MusicRepeat.Off, state.repeat)
        model.setVolume(-1f)
        assertEquals(0f, state.volume)
        model.setVolume(2f)
        assertEquals(1f, state.volume)
        model.setVolume(Float.NaN)
        assertEquals(1f, state.volume)
    }

    @Test
    fun loadingTimeoutAndInvalidFilesCanRecover() = runTest {
        val stalled = MusicViewModel {
            object : MusicPlayer {
                override var volume = 1f
                override suspend fun play(track: MusicTrack, publish: (AudioState, MusicTags) -> Unit) = awaitCancellation()
                override fun setPlaying(playing: Boolean) = Unit
                override fun seek(position: Long) = Unit
            }
        }
        stalled.pick { stalled.picked(Result.success(listOf(first))) }
        advanceTimeBy(30_001)
        assertEquals(Playback.Failed, stalled.uiState.value.audio.phase)
        stalled.toggle()
        assertEquals(Playback.Loading, stalled.uiState.value.audio.phase)
        stalled.close()
    }

    @Test
    fun appendingOverlappingTreesPreservesCurrentEnginePositionAndShuffleOrder() = runTest {
        model.enqueue(listOf(first, second), QueueAction.Add)
        runCurrent()
        model.seek(5_000)
        model.shuffle()
        val last = MusicTrack("three", "Three.mp3")
        assertTrue(model.enqueue(listOf(first.copy(path = "other-root"), last), QueueAction.Add))
        assertFalse(model.enqueue(listOf(first), QueueAction.Add))
        assertFalse(model.enqueue(emptyList(), QueueAction.Replace))
        model.shuffle()
        assertEquals(listOf(first, second, last), state.queue)
        assertEquals(first, state.current)
        assertEquals(5_000, state.audio.position)
        assertEquals(1, players.size)
        model.enqueue(listOf(second), QueueAction.Replace)
        runCurrent()
        assertEquals(second, state.current)
        assertEquals(2, players.size)
        assertTrue(players.first().released)
    }

    @Test
    fun backgroundOffGuardsRemoteResumeAndLateCommandsUntilForeground() = runTest {
        model.enqueue(listOf(first, second), QueueAction.Add)
        runCurrent()
        model.seek(15_000)
        model.foreground(false)
        model.resume()
        model.next()
        assertEquals(first, state.current)
        assertEquals(Playback.Paused, state.audio.phase)
        assertEquals(15_000, state.audio.position)
        model.foreground(true)
        assertEquals(Playback.Paused, state.audio.phase)
        model.resume()
        assertEquals(Playback.Playing, state.audio.phase)
        assertEquals(1, players.size)
        model.next()
        runCurrent()
        assertEquals(second, state.current)
        model.previous()
        runCurrent()
        assertEquals(first, state.current)
        model.pick {}
        model.setAllowed(false)
        model.picked(Result.success(listOf(second)))
        model.resume()
        runCurrent()
        assertEquals(MusicUiState(), state)
        assertTrue(players.all { it.released })
    }

    @Test
    fun movingAndRemovingOtherTracksKeepsLivePositionAndShuffleCannotRestoreRemovedItems() = runTest {
        val third = MusicTrack("three", "Third.wav")
        model.enqueue(listOf(first, second, third), QueueAction.Add)
        runCurrent()
        model.seek(12_345)
        model.moveTrack(first.identity, 1)
        assertEquals(1, state.index)
        model.removeTrack(second.identity)
        assertEquals(0, state.index)
        model.shuffle()
        model.removeTrack(third.identity)
        model.shuffle()
        assertNull(state.originalOrder)
        assertEquals(listOf(first), state.queue)
        assertEquals(12_345, state.positionMs)
        assertEquals(1, players.size)
        model.clearQueue()
        runCurrent()
        assertTrue(players.single().released)
        assertNull(state.current)
        assertEquals(-1, state.index)
    }

    @Test
    fun removingCurrentRespectsPausedAndPlayingStatesAndPlayNowReusesExistingEntries() = runTest {
        val third = MusicTrack("three", "Third.wav")
        model.enqueue(listOf(first, second, third), QueueAction.Add)
        runCurrent()
        model.removeTrack(first.identity)
        runCurrent()
        assertEquals(second, state.current)
        assertTrue(state.isPlaying)
        model.pause()
        model.removeTrack(second.identity)
        runCurrent()
        assertEquals(third, state.current)
        assertEquals(Playback.Paused, state.audio.phase)
        assertEquals(2, players.size)
        model.playNow(third)
        runCurrent()
        assertTrue(state.isPlaying)
        assertEquals(1, state.queue.size)
        model.playNow(first)
        runCurrent()
        model.playNow(third)
        runCurrent()
        assertEquals(listOf(third, first), state.queue)
        assertEquals(0, state.index)
        model.removeTrack(third.identity)
        model.removeTrack(first.identity)
        runCurrent()
        assertNull(state.current)
    }

    @Test
    fun unreadableBulkEntriesAreIsolatedAndExplicitRetryIsAvailable() = runTest {
        var missing = true
        val session = MusicViewModel {
            if (missing) {
                missing = false
                error("File moved")
            }
            FakePlayer()
        }
        try {
            session.enqueue(listOf(first, second), QueueAction.Add)
            runCurrent()
            val snapshot = session.uiState.value
            assertEquals(second, snapshot.current)
            assertEquals(setOf(first.identity), snapshot.failedTracks)
            assertTrue(snapshot.isPlaying)
            session.select(0)
            runCurrent()
            assertTrue(session.uiState.value.failedTracks.isEmpty())
            assertEquals(first, session.uiState.value.current)
        } finally {
            session.close()
        }
    }

    @Test
    fun playingAnAlbumGroupsItsTracksWithoutResettingAnAlreadyPlayingFirstTrack() = runTest {
        val third = MusicTrack("third", "Third.mp3")
        model.enqueue(listOf(first, second, third), QueueAction.Add)
        runCurrent()
        model.seek(12_000)
        model.playGroup(listOf(first, third))
        assertEquals(listOf(first, third, second), state.queue)
        assertEquals(12_000L, state.positionMs)
        assertEquals(1, players.size)
        players.first().end.complete(Unit)
        runCurrent()
        assertEquals(third, state.current)
    }

    private class FakePlayer : MusicPlayer {
        override var volume = 1f
        val end = CompletableDeferred<Unit>()
        var released = false
        var position = 0L
        private var playing = true
        private lateinit var emit: () -> Unit

        override suspend fun play(track: MusicTrack, publish: (AudioState, MusicTags) -> Unit) {
            emit = {
                val phase = if (playing) Playback.Playing else Playback.Paused
                publish(AudioState(track.name, phase, position, 90_000, track.path),
                    MusicTags(artist = "Artist")
                )
            }
            try {
                emit()
                end.await()
            } finally {
                released = true
            }
        }

        override fun setPlaying(playing: Boolean) {
            this.playing = playing
            emit()
        }

        override fun seek(position: Long) {
            this.position = position
            emit()
        }
    }
}
