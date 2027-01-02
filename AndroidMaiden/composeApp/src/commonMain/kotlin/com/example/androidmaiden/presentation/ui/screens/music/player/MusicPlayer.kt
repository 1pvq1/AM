package com.example.androidmaiden.presentation.ui.screens.music.player

import androidx.compose.runtime.Composable
import com.example.androidmaiden.domain.service.LocalTrack
import com.example.androidmaiden.presentation.ui.screens.fileSystem.AudioState
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.MusicLyrics
import kotlin.concurrent.Volatile

internal typealias MusicTrack = LocalTrack

internal data class MusicTags(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val composer: String? = null,
    val source: String? = null,
    val lyrics: String? = null,
    val translation: String? = null,
    val artwork: ByteArray? = null
) {
    val parsedLyrics by lazy { MusicLyrics(lyrics, translation) }
}

internal const val MAX_COVER_BYTES = 4 * 1024 * 1024
internal const val PROGRESS_INTERVAL = 200L

/** One instance per load. Return on natural completion, release native resources on cancellation. */
internal interface MusicPlayer {
    val meter: MusicMeter? get() = null
    /** Per-player linear gain. This never modifies system volume. */
    var volume: Float
    suspend fun play(track: MusicTrack, publish: (AudioState, MusicTags) -> Unit)
    fun setPlaying(playing: Boolean)
    fun seek(position: Long)
}

@Composable
internal expect fun rememberMusicPicker(onResult: (Result<List<MusicTrack>>) -> Unit): () -> Unit

/** Keep only recent peak levels, never the audio buffers themselves. Each decoder has one writer. */
internal class MusicMeter {
    @Volatile
    var peaks: List<Float> = emptyList()
        private set

    fun add(peak: Float) {
        peaks = peaks.takeLast(79) + peak.coerceIn(0f, 1f)
    }
}
