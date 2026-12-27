package com.example.androidmaiden.presentation.ui.screens.music

import androidx.compose.runtime.*
import com.example.androidmaiden.presentation.ui.screens.fileSystem.Playback
import java.awt.KeyboardFocusManager
import java.beans.PropertyChangeListener
import java.io.File
import kotlinx.coroutines.*

@Composable
internal actual fun BindMusicPlatform(session: MusicViewModel) {
    val scope = rememberCoroutineScope()
    DisposableEffect(session) {
        val bridge = if (System.getProperty("os.name").startsWith("Mac")) {
            try {
                MacNowPlaying(scope, session).also { it.start() }
            } catch (failure: LinkageError) {
                System.err.println("Now Playing unavailable: ${failure.message}")
                null
            }
        } else null
        val focus = KeyboardFocusManager.getCurrentKeyboardFocusManager()
        val listener = PropertyChangeListener { session.foreground(it.newValue != null) }
        if (bridge == null) focus.addPropertyChangeListener("activeWindow", listener)
        onDispose {
            bridge?.stop()
            focus.removePropertyChangeListener("activeWindow", listener)
            session.close()
        }
    }
}

/** JNI calls back on AppKit's queue. All session mutations run on the Compose dispatcher. */
internal class MacNowPlaying(private val scope: CoroutineScope, private val session: MusicViewModel) {
    private var collection: Job? = null
    private var last: MusicUiState? = null
    private external fun listen()
    private external fun publish(title: String?, artist: String?, album: String?, cover: ByteArray?,
        duration: Long, position: Long, playing: Boolean, index: Int, count: Int)
    private external fun clear(dispose: Boolean)

    fun start() {
        val path = System.getProperty("maiden.nowPlaying")
            ?: File(System.getProperty("compose.application.resources.dir"), "libMaidenNowPlaying.dylib").absolutePath
        System.load(path)
        listen()
        collection = scope.launch { session.uiState.collect(::update) }
    }

    fun stop() {
        collection?.cancel()
        collection = null
        clear(true)
    }

    // Called from NowPlaying.m. Keep the JVM signature stable.
    fun onEvent(action: String, value: Long) {
        scope.launch {
            if (collection == null) return@launch
            when (action) {
                "active" -> session.foreground(true)
                "inactive" -> session.foreground(false)
                "wake" -> session.foreground(KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow != null)
                "play" -> session.resume()
                "pause" -> session.pause()
                "toggle" -> session.toggle()
                "previous" -> session.previous()
                "next" -> session.next()
                "seek" -> session.seek(value)
            }
        }
    }

    private fun update(state: MusicUiState) {
        val previous = last
        val audio = state.audio
        val playing = audio.phase == Playback.Playing
        if (!playing && audio.phase != Playback.Paused) {
            if (previous != null && audio.phase != Playback.Loading) {
                clear(false)
                last = null
            }
            return
        }
        val changed = previous == null || previous.current != state.current || previous.tags != state.tags
        // The OS interpolates position from elapsed time and rate. Avoid resending artwork on ticks.
        if (!changed && previous.audio.phase == audio.phase &&
            previous.index == state.index && previous.queue.size == state.queue.size &&
            previous.audio.duration == audio.duration &&
            (previous.audio.position == audio.position ||
                playing && audio.position - previous.audio.position in 1..1_500)) return
        publish(state.title.takeIf { changed }, state.tags.artist, state.tags.album,
            if (changed) state.tags.artwork else null, audio.duration, audio.position, playing,
            state.index, state.queue.size)
        last = state
    }
}
