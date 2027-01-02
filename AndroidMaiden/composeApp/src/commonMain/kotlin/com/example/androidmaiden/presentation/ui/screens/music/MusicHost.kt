package com.example.androidmaiden.presentation.ui.screens.music

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.example.androidmaiden.domain.service.MusicDirectory
import com.example.androidmaiden.presentation.ui.screens.music.library.AlbumReader
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTrack
import com.example.androidmaiden.presentation.ui.screens.fileSystem.LocalFileActions

internal val LocalMusic = staticCompositionLocalOf<MusicViewModel?> { null }

/** Installed once above navigation. No Activity or Composable is retained by the service. */
@Composable
internal fun MusicHost(session: MusicViewModel) {
    val files = LocalFileActions.current
    DisposableEffect(session, files) {
        session.beforePlay = files?.let { it::dismiss }
        onDispose { session.beforePlay = null }
    }
    BindMusicPlatform(session)
}

@Composable
internal expect fun BindMusicPlatform(session: MusicViewModel)

@Composable
internal expect fun rememberAlbumReader(): AlbumReader

@Composable
internal expect fun rememberMusicFolderPicker(result: (Result<MusicDirectory?>) -> Unit): () -> Unit

internal expect fun Modifier.musicResizeCursor(): Modifier

@Composable
internal expect fun rememberDurationReader(): (MusicTrack) -> Long?

@Composable
internal expect fun rememberLrcExport(done: (Boolean) -> Unit): (String) -> Unit

@Composable
internal expect fun rememberMusicPicker(onResult: (Result<List<MusicTrack>>) -> Unit): () -> Unit
