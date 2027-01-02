package com.example.androidmaiden.presentation.ui.screens.music

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.viewModelScope
import com.example.androidmaiden.data.local.AttachmentMember
import com.example.androidmaiden.data.repository.*
import com.example.androidmaiden.domain.model.ChatMessage
import com.example.androidmaiden.domain.model.LocalAiModel
import com.example.androidmaiden.domain.repository.LocalModelRepository
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.presentation.ui.screens.fileSystem.AudioState
import com.example.androidmaiden.presentation.ui.screens.fileSystem.Playback
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.LocalLyricSync
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.SyncStatus
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicPlayer
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTags
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTrack
import kotlin.io.path.createTempDirectory
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class LocalLyricSyncTest {
    private val device = LocalAiModel("audio", "Audio", "fixture")
    private val repository = object : LocalModelRepository {
        override val availableModels = flowOf(listOf(device))
        override val activeModel = flowOf(device)
        override val grantedFolderUris = flowOf(emptySet<String>())
        override suspend fun discoverLocalModels() = listOf(device)
        override suspend fun registerModelUri(uriString: String, sourceTag: String) = error("Unexpected import")
        override suspend fun addGrantedFolderUri(uriString: String) = error("Unexpected grant")
        override suspend fun removeGrantedFolderUri(uriString: String) = error("Unexpected revoke")
        override suspend fun setActiveModel(modelId: String) = error("Unexpected change")
        override suspend fun unregisterModel(modelId: String) = error("Unexpected removal")
    }

    @Test
    fun remoteIsRejectedAndLocalRetryPublishesOnlyTheMatchedSourceText() = runBlocking {
        val folder = createTempDirectory().toFile()
        val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val prefs = SettingsRepository(PreferenceDataStoreFactory.create(scope = io) {
            folder.resolve("test.preferences_pb")
        })
        val track = MusicTrack("a", "Test.mp3")
        val store = AttachmentStore(folder.path, object : AttachmentProcessor {
            override suspend fun prepare(item: AttachmentMember, path: String) = error("Unexpected import")
            override fun windows(path: String): Flow<AudioWindow> {
                assertEquals(track.path, path)
                val pcm = ByteArray(44 + 32000 * 3)
                for (i in 0..1599) pcm[45 + 32000 + i * 2] = 6
                return flowOf(AudioWindow(0, 3000, pcm))
            }
        })
        val calls = mutableListOf<String?>()
        val service = object : LlmService {
            override suspend fun modelCapabilities(modelId: String?) =
                LlmModelCapabilities(inputs = ModelInputCapabilities(audio = 1, segmentedAudio = true))
            override fun streamTurn(request: LlmTurnRequest): Flow<LlmTurnEvent> {
                calls += request.providerId
                return flowOf(LlmTurnEvent.TextDelta("[00:01.000]FIRST LINE"), LlmTurnEvent.Finished())
            }
            override fun generateContentStream(prompt: String, history: List<ChatMessage>) = emptyFlow<String>()
            override suspend fun validate() = true
            override suspend fun getAvailableModels() = listOf(device.id)
        }
        val sync = LocalLyricSync(service, prefs, store, repository)
        val player = MusicViewModel(documents = store.companionFiles, aligner = sync) {
            object : MusicPlayer {
                override var volume = 0f
                override suspend fun play(track: MusicTrack, publish: (AudioState, MusicTags) -> Unit) {
                    publish(AudioState(track.name, Playback.Playing, 1250, 3000, track.path),
                        MusicTags(lyrics = "First line!\nUnmatched")
                    )
                    awaitCancellation()
                }
                override fun setPlaying(playing: Boolean) = Unit
                override fun seek(position: Long) = Unit
            }
        }
        try {
            withTimeout(10_000) {
                prefs.saveSelectedProviderId("local")
                withContext(Dispatchers.Main) { player.playNow(track) }
                player.uiState.first { it.isPlaying }
                withContext(Dispatchers.Main) { player.syncLyrics("AI") }
                sync.state.first { it is SyncStatus.Failed }
                assertTrue(calls.isEmpty())
                prefs.saveSelectedProviderId("on_device")
                withContext(Dispatchers.Main) { player.syncLyrics("AI") }
                val updated = player.uiState.first { it.tags.parsedLyrics.timed }
                assertEquals(listOf<String?>("on_device"), calls)
                assertEquals(1250L, updated.positionMs)
                assertEquals(listOf("First line!", "Unmatched"), updated.lyricLines.map { it.text })
                val sidecar = folder.walkTopDown().single { it.extension == "lrc" }
                assertEquals("[00:01.000]First line!", sidecar.readText())
                assertEquals(1, store.companionFiles.lyrics(trackKey(track.identity)).editions.single().matchedLines)
            }
        } finally {
            player.viewModelScope.coroutineContext.job.cancelAndJoin()
            io.coroutineContext.job.cancelAndJoin()
            folder.deleteRecursively()
        }
        Unit
    }
}
