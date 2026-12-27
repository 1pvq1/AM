package com.example.androidmaiden.presentation.ui.screens.music

import androidx.compose.runtime.*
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
