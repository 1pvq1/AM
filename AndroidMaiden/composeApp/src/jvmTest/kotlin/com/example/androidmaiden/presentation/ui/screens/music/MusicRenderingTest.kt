package com.example.androidmaiden.presentation.ui.screens.music

import androidx.compose.material3.Surface
import com.example.androidmaiden.domain.model.MusicPanelLayoutMode
import com.example.androidmaiden.domain.model.MusicPanelPreferences
import com.example.androidmaiden.presentation.ui.screens.settings.appearance.MusicPanelPicker
import com.example.androidmaiden.presentation.ui.assistant.*
import com.example.androidmaiden.presentation.ui.screens.interaction.components.RecordingCard
import com.example.androidmaiden.domain.model.ChatMessage
import com.example.androidmaiden.domain.service.*
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.viewModelScope
import com.example.androidmaiden.core.experimental.time.SystemTimeProvider
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.example.androidmaiden.data.local.AppDatabase
import kotlinx.coroutines.flow.*
import kotlin.io.path.createTempDirectory
import com.example.androidmaiden.data.repository.*
import com.example.androidmaiden.presentation.ui.markdown.MarkdownRenderer
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.presentation.ui.screens.fileSystem.AudioBar
import com.example.androidmaiden.presentation.ui.screens.settings.appearance.DisplaySwitch
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import java.awt.event.KeyEvent as AwtKeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.example.androidmaiden.domain.model.DeveloperDisplaySettings
import com.example.androidmaiden.domain.model.Screen
import com.example.androidmaiden.domain.model.ThemeMode
import com.example.androidmaiden.presentation.privacy.LocalDeveloperDisplay
import com.example.androidmaiden.presentation.ui.adaptive.*
import com.example.androidmaiden.presentation.ui.screens.fileSystem.AudioState
import com.example.androidmaiden.presentation.ui.screens.fileSystem.Playback
import com.example.androidmaiden.presentation.ui.screens.music.library.AlbumCommand
import com.example.androidmaiden.presentation.ui.screens.music.library.AlbumReader
import com.example.androidmaiden.presentation.ui.screens.music.library.LibraryLocation
import com.example.androidmaiden.presentation.ui.screens.music.library.LibraryStatus
import com.example.androidmaiden.presentation.ui.screens.music.library.LocalMusicCatalog
import com.example.androidmaiden.presentation.ui.screens.music.library.LocalPanelTier
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicBrowser
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicCatalog
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicCollection
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicFolder
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicLibraryPanel
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicLibraryState
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicLibraryViewMode
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicListing
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicOrder
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicQueue
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicTrackRow
import com.example.androidmaiden.presentation.ui.screens.music.library.PanelTier
import com.example.androidmaiden.presentation.ui.screens.music.library.QueueAction
import com.example.androidmaiden.presentation.ui.screens.music.library.panelTier
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.LyricReader
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.LyricSyncControls
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.MusicLyrics
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.SyncStatus
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicPlayer
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTags
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTrack
import com.example.androidmaiden.presentation.ui.screens.skills.SkillsScreen
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import java.io.File
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class)
class MusicRenderingTest {
    @Test
    fun phraseColorFollowsPlaybackAndRewinds() {
        val lyrics = MusicLyrics(
            "[00:01.00]<00:01.00>One two <00:03.00>three four <00:04.00>five six\n[00:06.00]Next line",
            null
        )
        var now by mutableStateOf(1500L)
        val scene = ImageComposeScene(320, 160, density = Density(1f)) {
            AppTheme(themeMode = ThemeMode.LIGHT) {
                Surface { LyricReader(lyrics, now, duration = 9000L) }
            }
        }
        try {
            scene.capture("phrase-start")
            now = 3200L
            scene.capture("phrase-middle")
            now = 1500L
            scene.capture("phrase-rewind")
            val start = output.resolve("phrase-start.png").readBytes()
            assertFalse(start.contentEquals(output.resolve("phrase-middle.png").readBytes()))
            assertContentEquals(start, output.resolve("phrase-rewind.png").readBytes())
        } finally {
            scene.close()
        }
    }

    private val output = File("build/reports/music").apply { mkdirs() }
    private val queue = listOf(MusicTrack("a", "Autumn.mp3"), MusicTrack("b", "Wind.wav"))
    private val playing = MusicUiState(queue, 0,
        AudioState(queue.first().name, Playback.Playing, 72_000, 249_000, "a"),
        MusicTags(title = "Autumn", artist = "Aster", album = "Daybreak")
    )
    private val actions =
        MusicActions(
            {},
            {},
            {},
            {},
            {})

    @Composable
    private fun emptyLibrary(pickFiles: () -> Unit) {
        Surface {
            MusicLibraryPanel(
                MusicLibraryState(),
                false,
                MusicSelection.Idle,
                pickFiles,
                {},
                {},
                {},
                {},
                {},
                {})
        }
    }

    @Test
    fun previewStatesAndEmptyAction() {
        var picks = 0
        val scene = ImageComposeScene(360, 640, density = Density(1f)) {
            AppTheme(themeMode = ThemeMode.LIGHT) {
                emptyLibrary { picks++ }
            }
        }
        try {
            scene.capture("empty")
            scene.click(255f, 405f)
            assertEquals(1, picks)
        } finally {
            scene.close()
        }
        for (phase in listOf(Playback.Playing, Playback.Loading, Playback.Interrupted, Playback.Failed)) {
            val state = playing.copy(audio = playing.audio.copy(phase = phase))
            render("preview-$phase", 360, 640) {
                MusicContent(
                    state,
                    actions,
                    {})
            }
        }
        render("preview-long", 320, 600, 1.3f, LayoutDirection.Rtl) {
            MusicContent(
                playing.copy(
                    tags = MusicTags(
                        title = "An exceptionally long track title ".repeat(
                            5
                        )
                    )
                ), actions, {})
        }
    }

    @Test
    fun coverAdaptsToLandscapePhonesAndLongMetadata() {
        val levels = List(80) { i -> ((i * 27) % 31) / 70f }
        val tagged = playing.copy(levels = levels, tags = MusicTags(
            title = "KARMA",
            artist = "KOKIA",
            album = "EVOLVE to LOVE",
            composer = "KOKIA",
            source = "TV animation 〈Phantom ～Requiem for the Phantom～〉 OP1",
            lyrics = "[01:12.00]The light beyond the window",
            translation = "[01:12.00]窓の向こうの光"
        )
        )
        render("cover-wide", 1024, 559) {
            MusicContent(
                tagged,
                actions,
                {},
                initialLayout = MusicLayout.Cover
            )
        }
        render("cover-phone", 360, 720) {
            MusicContent(
                tagged,
                actions,
                {},
                initialLayout = MusicLayout.Cover
            )
        }
        render("cover-rtl", 320, 620, 1.3f, LayoutDirection.Rtl) {
            MusicContent(
                playing.copy(
                    tags = MusicTags(
                        title = "A long title ".repeat(10),
                        artist = "Artist ".repeat(8), lyrics = "One long line ".repeat(10)
                    )
                ),
                actions,
                {},
                initialLayout = MusicLayout.Cover
            )
        }
        render("cover-failed", 740, 400) {
            MusicContent(
                playing.copy(
                    audio = playing.audio.copy(phase = Playback.Failed),
                    tags = MusicTags()
                ),
                actions,
                {},
                initialLayout = MusicLayout.Cover
            )
        }
        val sample = System.getenv("MAIDEN_MUSIC_SAMPLE") ?: return
        val (duration, metadata) = readMusicTags(File(sample))
        assertNotNull(metadata.title)
        val cover = BitmapPainter(assertNotNull(metadata.artwork).decodeToImageBitmap())
        val track = tagged.copy(audio = tagged.audio.copy(duration = duration), tags = metadata)
        render("sample-cover", 1024, 559) {
            MusicContent(
                track,
                actions,
                {},
                cover = cover,
                initialLayout = MusicLayout.Cover
            )
        }
        render("sample-preview", 360, 720) {
            MusicContent(
                track,
                actions,
                {},
                cover = cover
            )
        }
        render("sample-desktop", 720, 516) {
            MusicContent(
                track,
                actions,
                {},
                cover = cover
            )
        }
        render("sample-phone", 360, 720) {
            MusicContent(
                track,
                actions,
                {},
                cover = cover,
                initialLayout = MusicLayout.Cover
            )
        }
        render("cover-reference", 1344, 756) {
            MusicContent(
                tagged,
                actions,
                {},
                cover = cover,
                initialLayout = MusicLayout.Cover
            )
        }
    }

    @Test
    fun classicAndVinylRenderArtworkResponsiveMetadataAndPlaybackStates() {
        val cues = listOf("The hills behind the house", "A thousand miles away", "An echo in the hall",
            "The light beyond the window", "A quiet city wakes", "A letter on the table", "A step outside the door")
        val lyrics = cues.mapIndexed { i, cue -> "[01:${(i + 9).toString().padStart(2, '0')}]$cue" }.joinToString("\n")
        val tagged = playing.copy(tags = playing.tags.copy(lyrics = lyrics, translation = "[01:12]窓の向こうの光"))
        val sample = System.getenv("MAIDEN_MUSIC_SAMPLE")?.let { readMusicTags(File(it)) }
        val art = sample?.second?.artwork?.let { BitmapPainter(it.decodeToImageBitmap()) }
        val track = if (sample == null) tagged else playing.copy(tags = sample.second,
            audio = playing.audio.copy(duration = sample.first))
        for (layout in listOf(MusicLayout.Classic, MusicLayout.Vinyl)) {
            val name = layout.name.lowercase()
            render("$name-wide", 1344, 756) {
                MusicContent(
                    track.copy(
                        tags = track.tags.copy(
                            lyrics = lyrics,
                            translation = tagged.tags.translation
                        )
                    ),
                    actions,
                    {},
                    art,
                    layout
                )
            }
            render("$name-desktop", 720, 516) {
                MusicContent(
                    track,
                    actions,
                    {},
                    art,
                    layout
                )
            }
            render("$name-phone", 360, 720) {
                MusicContent(
                    tagged,
                    actions,
                    {},
                    art,
                    layout
                )
            }
            render("$name-rtl", 320, 640, 1.3f, LayoutDirection.Rtl) {
                MusicContent(
                    playing.copy(
                        tags = MusicTags(title = "A longer title ".repeat(5)),
                        audio = playing.audio.copy(phase = Playback.Paused)
                    ),
                    actions,
                    {},
                    null,
                    layout
                )
            }
            for (phase in listOf(Playback.Loading, Playback.Failed, Playback.Interrupted)) {
                render("$name-$phase", 720, 516) {
                    MusicContent(
                        playing.copy(audio = playing.audio.copy(phase = phase)),
                        actions,
                        {},
                        null,
                        layout
                    )
                }
            }
        }
    }

    @Test
    fun musicDestinationAvailableInBothModes() {
        var developer by mutableStateOf(false)
        var destination: Screen? = null
        val scene = ImageComposeScene(1024, 920, density = Density(1f)) {
            CompositionLocalProvider(
                LocalDeveloperDisplay provides DeveloperDisplaySettings(developer = developer),
                LocalWindowSizeClass provides WindowSizeClass(WindowSizeCategory.Expanded, WindowSizeCategory.Expanded)
            ) {
                AppTheme(themeMode = ThemeMode.LIGHT) {
                    Surface { SkillsScreen { destination = it } }
                }
            }
        }
        try {
            scene.capture("skills-disabled")
            scene.click(175f, 620f)
            assertEquals(Screen.MusicAnnouncer, destination)
            destination = null
            developer = true
            scene.capture("skills-enabled")
            scene.click(175f, 620f)
            assertEquals(Screen.MusicAnnouncer, destination)
            scene.click(986f, 30f)
            scene.capture("skills-tree")
        } finally { scene.close() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun playerSwitchesLayoutsWithoutRestartingOrLosingItsTransport() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        var loads = 0
        val model = MusicViewModel {
            loads++
            object : MusicPlayer {
                override var volume = 1f
                lateinit var emit: (Playback, Long) -> Unit
                var position = 72_000L
                var phase = Playback.Playing
                override suspend fun play(track: MusicTrack, publish: (AudioState, MusicTags) -> Unit) {
                    emit = { phase, value ->
                        publish(AudioState(track.name, phase, value, 249_000, track.path),
                            MusicTags(artist = "Aster")
                        )
                    }
                    emit(Playback.Playing, position)
                    awaitCancellation()
                }
                override fun setPlaying(playing: Boolean) {
                    phase = if (playing) Playback.Playing else Playback.Paused
                    emit(phase, position)
                }
                override fun seek(position: Long) {
                    this.position = position
                    emit(phase, position)
                }
            }
        }
        val callbacks =
            MusicActions(
                { model.pick { model.picked(Result.success(queue)) } }, model::select,
                model::toggle, model::seek, model::interrupt, model::shuffle, model::cycleRepeat,
                model::setVolume, model::liftStylus
            )
        val scene = ImageComposeScene(360, 640, density = Density(1f)) {
            AppTheme(themeMode = ThemeMode.LIGHT) {
                val state by model.uiState.collectAsState()
                if (state.current == null) emptyLibrary(callbacks.pick) else MusicContent(
                    state,
                    callbacks,
                    {})
            }
        }
        try {
            scene.capture("flow-start")
            scene.click(255f, 405f)
            assertEquals(Playback.Playing, model.uiState.value.audio.phase)
            scene.click(148f, 80f)
            scene.capture("flow-cover")
            assertEquals(1, loads)
            assertEquals(72_000L, model.uiState.value.audio.position)
            scene.click(210f, 347f)
            val sought = model.uiState.value.audio.position
            assertTrue(sought in 120_000L..195_000L)
            scene.click(210f, 80f)
            scene.capture("flow-classic")
            scene.click(307f, 516f)
            assertEquals(MusicRepeat.Queue, model.uiState.value.repeat)
            scene.click(301f, 592f)
            assertTrue(model.uiState.value.volume in 0.4f..0.6f)
            scene.click(240f, 592f)
            assertEquals(0f, model.uiState.value.volume)
            scene.click(148f, 80f)
            scene.click(210f, 80f)
            scene.click(240f, 592f)
            assertTrue(model.uiState.value.volume in 0.4f..0.6f)
            scene.click(277f, 80f)
            scene.capture("flow-vinyl")
            assertEquals(sought, model.uiState.value.audio.position)
            assertEquals(1, loads)
            scene.click(290f, 275f)
            assertTrue(model.uiState.value.volume < 0.4f, "The vertical fader adjusts player gain")
            scene.click(152f, 315f)
            scene.capture("flow-45")
            scene.click(76f, 304f)
            assertEquals(Playback.Paused, model.uiState.value.audio.phase)
            scene.click(180f, 588f)
            assertEquals(Playback.Playing, model.uiState.value.audio.phase)
            scene.click(82f, 80f)
            scene.capture("flow-preview")
            scene.click(180f, 504f)
            assertEquals(Playback.Paused, model.uiState.value.audio.phase)
            assertEquals(sought, model.uiState.value.audio.position)
            assertEquals(1, loads)
            scene.click(260f, 504f)
            assertEquals(queue.last(), model.uiState.value.current)
            assertEquals(2, loads)
            scene.click(270f, 28f)
            scene.capture("flow-queue")
            scene.click(180f, 118f)
            assertEquals(queue.first(), model.uiState.value.current)
            assertEquals(3, loads)
            scene.click(277f, 80f)
            scene.click(301f, 588f)
            assertEquals(Playback.Paused, model.uiState.value.audio.phase)
            assertEquals(0L, model.uiState.value.audio.position)
            assertEquals(MusicRepeat.Queue, model.uiState.value.repeat)
            assertEquals(3, loads)
        } finally {
            model.close()
            scene.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun libraryHandlesEmptyBusyRecoveryAndOverlappingFoldersAtCompactWidths() {
        val folders = listOf(
            MusicFolder(MusicDirectory("a", "Acoustic sessions"), FolderTracks(queue)),
            MusicFolder(
                MusicDirectory("b", "Archive of recordings from a very long summer"),
                FolderTracks(queue, true)
            ),
            MusicFolder(MusicDirectory("c", "External drive")),
            MusicFolder(MusicDirectory("d", "New music"), FolderTracks(emptyList()))
        )
        fun panel(s: MusicLibraryState, playing: Boolean = false): @Composable () -> Unit = {
            Surface {
                MusicLibraryPanel(s, playing, MusicSelection.Idle, {}, {}, {}, {}, {}, {}, {})
            }
        }
        render("folders-empty", 360, 640, content = panel(MusicLibraryState()))
        render("folders-scan", 360, 640, content = panel(MusicLibraryState(status = LibraryStatus.Scanning)))
        render("folders-failure", 320, 640, 1.2f, content = panel(MusicLibraryState(status = LibraryStatus.Failed)))
        render("folders-library", 740, 600, content = panel(MusicLibraryState(folders), true))
        render("folders-recovery", 360, 720, content = panel(MusicLibraryState(folders)))
        render("folders-rtl", 320, 720, 1.3f, LayoutDirection.Rtl, panel(MusicLibraryState(folders), true))
        render("music-settings", 360, 420) {
            Surface {
                Column {
                    MusicPanelPicker(MusicPanelLayoutMode.OVERLAY_DRAWER, {})
                    DisplaySwitch("settings_music_background", false, {})
                    DisplaySwitch("settings_mini_player", true, {})
                    AudioBar(playing.audio, {}, {}, {})
                }
            }
        }
    }

    @Test
    fun overlayAndCompactDrawerShowTheSameSessionAndBrowseSources() {
        val folder = MusicDirectory("root", "Summer recordings")
        val tracks = List(80) { index ->
            MusicTrack(
                "track$index",
                "${'A' + index / 4} · Recording ${index + 1} from the summer sessions.flac",
                directory = folder,
                relativeFolder = "Live"
            )
        }
        val extra = MusicTrack("extra", "A new recording.mp3", directory = folder)
        val library = MusicLibraryState(listOf(MusicFolder(folder, FolderTracks(tracks + extra))))
        val session = playing.copy(queue = tracks, index = 33, failedTracks = setOf("track34"))
        for (width in listOf(360, 1180)) {
            var selected = -1
            var added: List<MusicTrack> = emptyList()
            val scene = ImageComposeScene(width, 720, density = Density(1f)) {
                AppTheme(themeMode = ThemeMode.LIGHT) {
                    MusicContent(
                        session,
                        MusicActions(
                            {},
                            { selected = it },
                            {},
                            {},
                            {}),
                        {}) { played ->
                        MusicBrowser(
                            library,
                            LibraryLocation.Tracks(folder.id),
                            session,
                            {},
                            {},
                            {},
                            { items, mode -> assertEquals(QueueAction.Add, mode); added = items },
                            play = { played() })
                    }
                }
            }
            try {
                scene.settle()
                scene.click(width - 94f, 28f)
                scene.capture("queue-$width")
                scene.click(width - 132f, 24f)
                repeat(10) {
                    Thread.sleep(15)
                    scene.settle()
                }
                scene.capture("browser-$width")
                assertEquals(-1, selected)
                assertTrue(added.isEmpty())
                scene.click(width - 40f, if (width == 360) 162f else 278f)
                assertEquals(listOf(extra), added)
                scene.click(width - 270f, 24f)
                scene.click(width - 240f, if (width == 360) 164f else 200f)
                assertEquals(34, selected)
            } finally {
                scene.close()
            }
        }
        render("empty-queue", 360, 640) {
            Surface { Column { MusicQueue(MusicUiState(), actions, {}, {}) } }
        }
    }

    @Test
    fun lyricReaderFollowsPlaybackAndReturnsToTopBeforeTheFirstCue() {
        val lyrics = MusicLyrics((1..55).joinToString("\n") {
            "[00:${
                it.toString().padStart(2, '0')
            }]Phrase $it"
        }, null)
        var now by mutableStateOf(0L)
        var clicked = -1L
        val scene = ImageComposeScene(360, 480, density = Density(1f)) {
            AppTheme(themeMode = ThemeMode.DARK) {
                Surface { LyricReader(lyrics, now, { clicked = it }, 60_000) }
            }
        }
        try {
            scene.settle()
            now = 35_000
            scene.capture("lyric-follow")
            scene.click(150f, 76f)
            assertTrue(clicked in 22_000..35_000, "Expected rows around the active cue, got $clicked")
            now = 0
            scene.capture("lyric-rewind")
            scene.click(150f, 76f)
            assertTrue(clicked in 1000..3000, "Expected the intro, got $clicked")
        } finally {
            scene.close()
        }
        val plain = MusicLyrics((1..55).joinToString("\n") { "Phrase $it" }, null)
        render("lyric-estimate", 320, 480) {
            Surface { LyricReader(plain, 30_000, duration = 55_000) }
        }
    }

    @Test
    fun readableLyricsInChatAndAssistant() {
        val lines = "[00:01]First phrase\n[00:04.500]Second phrase\n\n[00:09]First phrase"
        val edition = LyricEdition("FR", lines, "Première phrase\nDeuxième phrase\nPremière phrase")
        val model = MusicViewModel { error("No playback in a preview") }
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            val scene = ImageComposeScene(360, 640, density = Density(1f)) {
                AppTheme(themeMode = mode) {
                    Surface { Column(Modifier.fillMaxSize().padding(16.dp)) {
                        LyricReader(MusicLyrics(lines, edition.translation), 5500)
                        AssistantTurn(AssistantExchange("Music", "1", "Translate the recording", complete = true,
                            track = "track", edition = edition), model, {}, {})
                    } }
                }
            }
            try { scene.capture("lyric-$mode") } finally { scene.close() }
        }
        for (rich in listOf(false, true)) render("lyrics-markdown-$rich", 460, 320) {
            Surface { MarkdownRenderer("```lyrics\n$lines\n```", richMarkdown = rich) }
        }
    }

    @Test
    fun sentRecordingAndContextPanelStayInteractive() = runBlocking {
        val folder = createTempDirectory().toFile()
        val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val preferences = SettingsRepository(PreferenceDataStoreFactory.create(scope = io) {
            folder.resolve("assistant.preferences_pb")
        })
        val files = AttachmentStore(folder.path, object : AttachmentProcessor {
            override suspend fun prepare(item: com.example.androidmaiden.data.local.AttachmentMember, path: String) =
                error("No media in a translation")
            override fun windows(path: String) = error("Unexpected audio")
        })
        val requests = mutableListOf<LlmTurnRequest>()
        val complete = CompletableDeferred<Unit>()
        val service = object : LlmService {
            override fun generateContentStream(prompt: String, history: List<ChatMessage>) = emptyFlow<String>()
            override fun streamTurn(request: LlmTurnRequest): Flow<LlmTurnEvent> {
                requests.add(request)
                return flow {
                    complete.await()
                    emit(LlmTurnEvent.TextDelta("1. Un\n2. Deux"))
                    emit(LlmTurnEvent.Finished())
                }
            }
            override suspend fun validate() = true
            override suspend fun getAvailableModels() = emptyList<String>()
        }
        val db = Room.inMemoryDatabaseBuilder<AppDatabase>().setDriver(BundledSQLiteDriver()).build()
        val chats = ChatRepository(db.chatDao(), SystemTimeProvider(), files)
        val model = AssistantViewModel(service, preferences, files, null, chats)
        val music = MusicViewModel(documents = files.companionFiles) {
            object : MusicPlayer {
                override var volume = 1f
                override fun setPlaying(playing: Boolean) = Unit
                override fun seek(position: Long) = Unit
                override suspend fun play(track: MusicTrack, publish: (AudioState, MusicTags) -> Unit) {
                    publish(playing.audio.copy(path = track.path), MusicTags())
                    awaitCancellation()
                }
            }
        }
        val context = AssistantContext(Screen.MusicAnnouncer, "one", track = queue.first(),
            source = "[00:01]One\n[00:04]Two")
        try {
            preferences.saveSelectedProviderId("local")
            withTimeout(10000) {
                withContext(Dispatchers.Main) { model.restore() }
                model.uiState.first { it.ready }
                withContext(Dispatchers.Main) {
                    music.playNow(queue.first())
                    model.send(context, "Translate", Task.Translate, "fr", "local", null)
                    music.playNow(queue.last())
                    complete.complete(Unit)
                }
                assertEquals(queue.last(), music.uiState.value.current)
                val result = model.uiState.first { it.pending == null && it.history.isNotEmpty() }.history.single()
                assertEquals(trackKey(queue.first().identity), result.track)
                assertEquals("Un\nDeux", result.edition?.translation)
                assertTrue(requests.single().parts.isEmpty())
                assertNull(requests.single().tools)
                assertEquals(result, files.companionFiles.history().single())
                val session = chats.getAllSessions().first().single()
                assertEquals("project:default", session.folderId)
                assertEquals(session.id, result.sessionId)
                assertEquals(2, chats.observeMessages(session.id, 50).first().size)
                assertEquals(session, Screen.MusicAnnouncer.project().latest(listOf(session)))
                assertNull(Screen.Files.project().latest(listOf(session)))
                assertNull(Screen.MusicAnnouncer.project().latest(listOf(session.copy(archived = true))))
                assertNotEquals(Screen.FileAnalysis.project().prefix, Screen.FileClean.project().prefix)
            }
            var paused = false
            val scene = ImageComposeScene(360, 720, density = Density(1f)) {
                AppTheme(themeMode = ThemeMode.LIGHT) {
                    Surface { Column(Modifier.fillMaxSize().padding(12.dp)) {
                        RecordingCard(queue.first(), playing, {}, { paused = true }, {}, {})
                        AssistantPanel(context, model, music, true, {}, {})
                    } }
                }
            }
            try {
                scene.capture("recording-assistant")
                scene.click(36f, 55f)
                assertTrue(paused)
                scene.click(36f, 680f)
                scene.capture("recording-assistant-expanded")
            } finally { scene.close() }
            val original = chats.getAllSessions().first().single()
            val next = context.copy(boundary = "second-visit")
            suspend fun ask(id: String?, count: Int) {
                withContext(Dispatchers.Main) { model.send(next, "Follow up", Task.Ask, "fr", "local", null, id) }
                withTimeout(5000) { model.uiState.first { it.pending == null && it.history.size == count } }
            }
            ask(original.id, 2)
            assertEquals(2, requests.last().history.size)
            assertEquals(4, chats.observeMessages(original.id, 50).first().size)
            ask(null, 3)
            assertTrue(requests.last().history.isEmpty())
            assertEquals(2, chats.getAllSessions().first().size)
            chats.deleteFolder("project:default")
            assertEquals("project:default", chats.session(original.id)?.folderId)
            chats.deleteSession(original.id)
            assertFails { chats.startProjectTurn(original.id, defaultProjectFolder, "Retry", true) }
            assertNull(chats.session(original.id))
            assertTrue(files.companionFiles.history().none { it.sessionId == original.id })
            val legacy = AssistantExchange(Screen.Files.title, "old", "Folder", "Details", true)
            files.companionFiles.save(legacy)
            files.companionFiles.save(legacy.copy(id = "second", question = "Another"))
            repeat(2) { ChatRepository(db.chatDao(), SystemTimeProvider(), files).prepareProjects() }
            val imported = requireNotNull(Screen.Files.project().latest(chats.getAllSessions().first()))
            assertEquals(4, chats.observeMessages(imported.id, 50).first().size)
            assertEquals("project:default", imported.folderId)
            assertEquals(2, chats.getAllSessions().first().size)
        } finally {
            model.viewModelScope.cancel()
            db.close()
            music.viewModelScope.cancel()
            io.coroutineContext.job.cancelAndJoin()
            folder.deleteRecursively()
        }
        Unit
    }

    @Test
    fun dragDrawerAndSplitWithoutChangingPlayer() {
        val width = 1200
        var prefs by mutableStateOf(MusicPanelPreferences())
        var writes = 0
        val scene = ImageComposeScene(width, 720, density = Density(1f)) {
            AppTheme(themeMode = ThemeMode.LIGHT) {
                MusicContent(
                    playing,
                    actions,
                    {},
                    panelPrefs = prefs,
                    resize = { mode, value ->
                        writes++
                        prefs = if (mode == MusicPanelLayoutMode.OVERLAY_DRAWER) prefs.copy(
                            drawerWidthDp = value
                        )
                        else prefs.copy(splitFraction = value)
                    })
            }
        }
        try {
            scene.settle()
            scene.click(1106f, 28f)
            scene.capture("drawer-standard")
            scene.drag(716f, 901f)
            scene.capture("drawer-peek")
            assertEquals(320f, prefs.drawerWidthDp)
            scene.drag(892f, 353f)
            scene.capture("drawer-expanded")
            assertEquals(864f, prefs.drawerWidthDp)
            scene.click(100f, 360f)
            scene.capture("drawer-closed")
            prefs = prefs.copy(mode = MusicPanelLayoutMode.RESIZABLE_SPLIT)
            scene.settle()
            scene.click(1106f, 28f)
            scene.sendPointerEvent(PointerEventType.Move, Offset(732f, 360f), type = PointerType.Mouse)
            scene.capture("split-hover")
            scene.drag(732f, 562f)
            scene.capture("split-resized")
            assertTrue(prefs.splitFraction in .5f.. .6f)
            assertEquals(3, writes)
        } finally {
            scene.close()
        }
    }

    private fun ImageComposeScene.drag(from: Float, to: Float) {
        val held = PointerButtons(isPrimaryPressed = true)
        sendPointerEvent(PointerEventType.Press, Offset(from, 360f), type = PointerType.Mouse,
            buttons = held, button = PointerButton.Primary)
        for (step in 1..12) {
            sendPointerEvent(PointerEventType.Move, Offset(from + (to - from) * step / 12, 360f),
                type = PointerType.Mouse, buttons = held)
            frame += 16_000_000L
            render(frame).close()
        }
        sendPointerEvent(PointerEventType.Release, Offset(to, 360f), type = PointerType.Mouse,
            button = PointerButton.Primary)
        settle()
    }

    @Test
    fun albumModesShareTheIndexAndExposeNestedRows() = runBlocking {
        val art = System.getenv("MAIDEN_MUSIC_SAMPLE")?.let { readMusicTags(File(it), thumbnail = true).second.artwork }
        val songs = List(12) {
            MusicTrack(
                "$it",
                "Track ${it + 1}.flac",
                relativeFolder = "Studio"
            )
        }
        val catalog = MusicCatalog(AlbumReader { track ->
            val i = track.path.toInt()
            MusicTags(
                artist = "Aster",
                album = if (i < 2) "Daybreak" else if (i == 2) "Disc 2" else "Sessions $i",
                artwork = art?.takeIf { i < 3 })
        })
        catalog.albums(songs) {}
        val session = playing.copy(queue = songs)
        for (w in listOf(320, 496, 864)) {
            var mode by mutableStateOf(MusicLibraryViewMode.GRID)
            val scene = ImageComposeScene(w, 650, density = Density(1f)) {
                AppTheme(themeMode = ThemeMode.DARK) {
                    CompositionLocalProvider(LocalMusicCatalog provides catalog, LocalPanelTier provides panelTier(
                        w.dp
                    )
                    ) {
                        Surface {
                            Column {
                                MusicCollection(
                                    mode,
                                    MusicListing(songs, emptyList(), MusicOrder.Name),
                                    session,
                                    null,
                                    {},
                                    { mode = it },
                                    AlbumCommand.AddAll(true) {}) { song, i ->
                                    MusicTrackRow(song, i, session, false, {}) {}
                                }
                            }
                        }
                    }
                }
            }
            try {
                scene.settle()
                Thread.sleep(180)
                scene.capture("albums-$w")
                scene.click(72f, 65f)
                assertEquals(MusicLibraryViewMode.TREE, mode)
                scene.capture("tree-$w")
                scene.click(70f, 91f)
                scene.capture("tree-children-$w")
            } finally {
                scene.close()
            }
        }
    }

    @Test
    fun localSyncShowsProgressRetryAndPartialCoverage() {
        val source = MusicLyrics("First phrase\nSecond phrase\nThird phrase", null)
        val partial = MusicLyrics("[00:02]First phrase\nSecond phrase\n[00:09]Third phrase", null)
        val states = listOf(
            SyncStatus.Idle, SyncStatus.Running("track", 12500, 30000),
            SyncStatus.Failed("track", "music_sync_unmatched"), SyncStatus.Idle)
        states.forEachIndexed { index, status ->
            render("sync-$index", 320, 385, 1.15f) {
                Surface {
                    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val lyrics = if (index == 3) partial else source
                        LyricReader(lyrics, 2500, duration = 30000)
                        LyricSyncControls(lyrics, if (index == 3) 2 else 0, status, "track", {}, {})
                    }
                }
            }
        }
    }

    @Test
    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    fun partialSearchInputWhilePlayingKeepsOnlyTheLatestResult() {
        val directory = MusicDirectory("source", "Library")
        val tracks = List(59) {
            MusicTrack(
                "item$it",
                if (it == 40) "Autumn.mp3" else "Morning $it.mp3",
                directory = directory
            )
        }
        val library = MusicLibraryState(listOf(MusicFolder(directory, FolderTracks(tracks))))
        var added = emptyList<MusicTrack>()
        val scene = ImageComposeScene(864, 620, density = Density(1f)) {
            AppTheme(themeMode = ThemeMode.LIGHT) {
                CompositionLocalProvider(LocalPanelTier provides PanelTier.Expanded) {
                    Surface { Column {
                        MusicBrowser(
                            library, LibraryLocation.Tracks(), playing, {}, {}, {},
                            { rows, _ -> added = rows }, play = {})
                    } }
                }
            }
        }
        try {
            scene.settle()
            scene.click(120f, 76f)
            val source = java.awt.Canvas()
            for (letter in "Aut") {
                val typed = AwtKeyEvent(source, AwtKeyEvent.KEY_TYPED, 0, 0, AwtKeyEvent.VK_UNDEFINED, letter)
                scene.sendKeyEvent(KeyEvent(Key.Unknown, KeyEventType.Unknown, letter.code,
                    false, false, false, false, typed))
                scene.settle()
            }
            repeat(8) {
                Thread.sleep(45)
                scene.settle()
            }
            scene.capture("search-partial")
            scene.click(185f, 130f)
            assertEquals(listOf(tracks[40]), added)
        } finally {
            scene.close()
        }
    }

    @Test
    fun expandedToolbarAndLargeTextInRtl() {
        val source = MusicDirectory("album", "Acoustic archive · Special edition")
        val tracks = List(8) {
            MusicTrack(
                "item$it", "Nocturne, live in the concert hall, recording $it.flac",
                directory = source, relativeFolder = "Studio/Disc 1", sizeBytes = 31566892
            )
        }
        val library = MusicLibraryState(listOf(MusicFolder(source, FolderTracks(tracks))))
        val session = playing.copy(queue = tracks)
        for (width in listOf(320, 864)) {
            val catalog = MusicCatalog(AlbumReader { MusicTags("Nocturne", "Aster", "Daybreak") })
            val scene = ImageComposeScene(width, 720, density = Density(1f, if (width == 320) 1.35f else 1f)) {
                AppTheme(themeMode = ThemeMode.LIGHT) {
                    CompositionLocalProvider(
                        LocalMusicCatalog provides catalog, LocalPanelTier provides panelTier(width.dp),
                        LocalLayoutDirection provides if (width == 320) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                        Surface { Column {
                            MusicBrowser(
                                library,
                                LibraryLocation.Tracks(source.id),
                                session,
                                {},
                                {},
                                {},
                                { _, _ -> },
                                addFolder = {},
                                files = {},
                                play = {})
                        } }
                    }
                }
            }
            try {
                repeat(6) {
                    scene.settle()
                    Thread.sleep(40)
                }
                scene.capture("library-detail-$width")
            } finally {
                scene.close()
            }
        }
    }

    private fun render(name: String, width: Int, height: Int, scale: Float = 1f,
                       direction: LayoutDirection = LayoutDirection.Ltr, content: @Composable () -> Unit) {
        val scene = ImageComposeScene(width, height, density = Density(1f, scale)) {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                AppTheme(themeMode = ThemeMode.DARK) { content() }
            }
        }
        try { scene.capture(name) } finally { scene.close() }
    }

    private var frame = 0L

    private fun ImageComposeScene.settle() {
        repeat(6) {
            frame += 100_000_000L
            render(frame).close()
        }
    }

    private fun ImageComposeScene.capture(name: String) {
        settle()
        render(frame).use { image ->
            requireNotNull(image.encodeToData(EncodedImageFormat.PNG)).use {
                assertTrue(it.size > 2000)
                output.resolve("$name.png").writeBytes(it.bytes)
            }
        }
    }

    private fun ImageComposeScene.click(x: Float, y: Float) {
        val point = Offset(x, y)
        sendPointerEvent(PointerEventType.Press, point, type = PointerType.Mouse,
            buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
        sendPointerEvent(PointerEventType.Release, point, type = PointerType.Mouse, button = PointerButton.Primary)
        settle()
    }
}
