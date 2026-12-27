package com.example.androidmaiden.presentation.ui.screens.music

import androidx.compose.runtime.Composable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

@Composable
internal actual fun BindMusicPlatform(session: MusicViewModel) {
    LifecycleEventEffect(Lifecycle.Event.ON_START) { session.foreground(true) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { session.foreground(false) }
}
