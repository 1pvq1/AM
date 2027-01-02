package com.example.androidmaiden.presentation.ui.screens.music

import com.example.androidmaiden.domain.service.FolderTracks
import com.example.androidmaiden.domain.service.LocalTrack
import com.example.androidmaiden.domain.service.MusicDirectory
import com.example.androidmaiden.presentation.ui.screens.fileSystem.AudioState
import com.example.androidmaiden.presentation.ui.screens.fileSystem.Playback
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicFolder
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicLibraryState
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTags

internal object MusicPreviewFixtures {
    val libraryFolder = MusicDirectory("library", "Acoustic sessions")
    val tracks = listOf(
        LocalTrack("track-1", "Morning Light.flac", directory = libraryFolder, relativeFolder = "Studio/Disc 1"),
        LocalTrack("track-2", "The Quiet Room.mp3", directory = libraryFolder, relativeFolder = "Studio/Disc 1"),
        LocalTrack("track-3", "Long Summer Recording.wav", directory = libraryFolder, relativeFolder = "Studio/Disc 2")
    )
    val libraryState = MusicLibraryState(
        folders = listOf(
            MusicFolder(libraryFolder, FolderTracks(tracks)),
            MusicFolder(
                MusicDirectory("archive", "Archive of recordings"),
                FolderTracks(tracks.take(2), partial = true)
            )
        )
    )
    val lyrics = """
        [00:04.00]Morning light across the floor
        [00:11.00]The quiet house begins to glow
        [00:18.00]Every little sound becomes a song
        [00:26.00]And carries us along
    """.trimIndent()
    val translation = """
        [00:04.00]A new day fills the room
        [00:11.00]The house slowly wakes
        [00:18.00]Each small sound becomes a song
        [00:26.00]That carries us forward
    """.trimIndent()
    val playerState = MusicUiState(
        queue = tracks,
        index = 0,
        audio = AudioState(
            name = tracks.first().name,
            phase = Playback.Playing,
            position = 72_000,
            duration = 249_000,
            path = tracks.first().path
        ),
        tags = MusicTags(
            title = "Morning Light",
            artist = "Nora Vale",
            album = "Acoustic Sessions",
            composer = "Nora Vale",
            source = "Studio session",
            lyrics = lyrics,
            translation = translation
        ),
        levels = listOf(.12f, .28f, .72f, .46f, .9f, .35f, .64f, .18f, .54f, .8f, .3f, .66f),
        volume = .64f,
        audibleVolume = .64f,
        durations = tracks.associate { it.identity to 249_000L }
    )
    val pausedPlayerState = playerState.copy(audio = playerState.audio.copy(phase = Playback.Paused))
    val failedPlayerState = playerState.copy(audio = playerState.audio.copy(phase = Playback.Failed))
    val actions = MusicActions(
        pick = {},
        select = {},
        toggle = {},
        seek = {},
        interrupt = {}
    )
}
