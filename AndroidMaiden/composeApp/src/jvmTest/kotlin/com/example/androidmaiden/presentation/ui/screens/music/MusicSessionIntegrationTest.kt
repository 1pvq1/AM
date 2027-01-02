package com.example.androidmaiden.presentation.ui.screens.music

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.viewModelScope
import com.example.androidmaiden.data.repository.SettingsRepository
import com.example.androidmaiden.domain.model.DisplayOption
import com.example.androidmaiden.domain.model.MusicPanelLayoutMode.*
import com.example.androidmaiden.presentation.ui.screens.fileSystem.AudioState
import com.example.androidmaiden.presentation.ui.screens.fileSystem.Playback
import com.example.androidmaiden.presentation.ui.screens.music.library.QueueAction
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicPlayer
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTags
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTrack
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlin.io.path.createTempDirectory
import kotlin.test.*

class MusicSessionIntegrationTest {
    @Test
    fun settingsControlPlaybackIndependentlyAndProtectionClosesTheSession() = runBlocking {
        val root = createTempDirectory("music-session").toFile()
        val storage = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val prefs = SettingsRepository(PreferenceDataStoreFactory.create(scope = storage) {
            root.resolve("test.preferences_pb")
        })
        prefs.saveChatDeveloperMode(false)
        var loads = 0
        val model = MusicViewModel(prefs) { loads++; TestPlayer() }
        val items = listOf(MusicTrack("one", "Track 1"), MusicTrack("two", "Track 2"))
        try {
            withTimeout(10_000) {
                model.options.first { it.enabled }
                withContext(Dispatchers.Main) {
                    model.enqueue(items, QueueAction.Add)
                    model.seek(12_345)
                    model.setBackground(true)
                    model.chooseLayout(MusicLayout.Vinyl)
                    model.setMini(true)
                }
                model.options.first { it.background && it.mini && it.layout == MusicLayout.Vinyl }
                assertEquals(OVERLAY_DRAWER, model.options.value.panel.mode)
                withContext(Dispatchers.Main) {
                    model.setPanelWidth(OVERLAY_DRAWER, 864f)
                    model.setPanelMode(RESIZABLE_SPLIT)
                    model.setPanelWidth(RESIZABLE_SPLIT, .55f)
                }
                model.options.first { it.panel.mode == RESIZABLE_SPLIT &&
                    it.panel.drawerWidthDp == 864f && it.panel.splitFraction == .55f }
                assertEquals(model.options.value.panel, prefs.musicPanel.first())
                withContext(Dispatchers.Main) {
                    model.foreground(false)
                    model.setMini(false)
                }
                model.options.first { !it.mini }
                assertEquals(Playback.Playing, model.uiState.value.audio.phase)
                assertEquals(12_345, model.uiState.value.audio.position)
                assertEquals(1, loads)
                prefs.saveMusicBackground(false)
                model.uiState.first { it.audio.phase == Playback.Paused }
                withContext(Dispatchers.Main) {
                    model.resume()
                    assertEquals(Playback.Paused, model.uiState.value.audio.phase)
                    model.foreground(true)
                    model.resume()
                }
                assertEquals(1, loads)
                assertEquals(Playback.Playing, model.uiState.value.audio.phase)
                prefs.saveDisplayOption(DisplayOption.PROTECT, true)
                model.uiState.first { it.current == null }
                assertNull(model.uiState.value.tags.artist)
                prefs.saveDisplayOption(DisplayOption.PROTECT, false)
                model.options.first { it.enabled }
                withContext(Dispatchers.Main) { model.enqueue(items, QueueAction.Add) }
                prefs.saveChatDeveloperMode(true)
                prefs.saveChatDeveloperMode(false)
                model.uiState.first { it.audio.phase == Playback.Playing }
                assertTrue(model.options.value.enabled)
            }
        } finally {
            model.viewModelScope.coroutineContext.job.cancelAndJoin()
            storage.coroutineContext.job.cancelAndJoin()
            root.deleteRecursively()
        }
        Unit
    }

    @Test
    fun macBridgeLoadsAndRoutesTransportToTheSharedQueue() = runBlocking {
        if (System.getenv("MAIDEN_MUSIC_SMOKE") != "1" || !System.getProperty("os.name").startsWith("Mac")) {
            return@runBlocking
        }
        val model = MusicViewModel { TestPlayer() }
        val bridge = MacNowPlaying(model.viewModelScope, model)
        try {
            withTimeout(5_000) {
                withContext(Dispatchers.Main) { bridge.start() }
                delay(150)
                withContext(Dispatchers.Main) {
                    bridge.onEvent("active", 0)
                    model.enqueue(listOf(MusicTrack("a", "First"), MusicTrack("b", "Second")), QueueAction.Add)
                }
                model.uiState.first { it.audio.phase == Playback.Playing }
                bridge.onEvent("next", 0)
                model.uiState.first { it.index == 1 && it.audio.phase == Playback.Playing }
                bridge.onEvent("seek", 5_000)
                bridge.onEvent("pause", 0)
                model.uiState.first { it.audio.phase == Playback.Paused && it.audio.position == 5_000L }
                bridge.onEvent("play", 0)
                model.uiState.first { it.audio.phase == Playback.Playing }
                bridge.onEvent("previous", 0)
                model.uiState.first { it.index == 0 }
            }
        } finally {
            withContext(Dispatchers.Main) {
                model.close()
                bridge.stop()
            }
            model.viewModelScope.coroutineContext.job.cancelAndJoin()
        }
    }

    private class TestPlayer : MusicPlayer {
        override var volume = 1f
        private lateinit var report: (AudioState, MusicTags) -> Unit
        private var audio = AudioState()

        override suspend fun play(track: MusicTrack, publish: (AudioState, MusicTags) -> Unit) {
            report = publish
            audio = AudioState(track.name, Playback.Playing, 0L, 60_000L, track.path)
            setPlaying(true)
            awaitCancellation()
        }

        override fun setPlaying(playing: Boolean) {
            audio = audio.copy(phase = if (playing) Playback.Playing else Playback.Paused)
            report(audio, MusicTags(artist = "Artist"))
        }

        override fun seek(position: Long) {
            audio = audio.copy(position = position)
            report(audio, MusicTags(artist = "Artist"))
        }
    }
}
