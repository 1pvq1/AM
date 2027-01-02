package com.example.androidmaiden.presentation.ui.screens.music

import android.content.Context
import android.media.MediaMetadataRetriever
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.media3.extractor.metadata.id3.BinaryFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import com.example.androidmaiden.platform.documentName
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.screens.fileSystem.AudioState
import com.example.androidmaiden.presentation.ui.screens.fileSystem.Playback
import com.example.androidmaiden.presentation.ui.screens.fileSystem.audioSnapshot
import com.example.androidmaiden.presentation.ui.screens.fileSystem.prepareLocalAudio
import com.example.androidmaiden.presentation.ui.screens.music.library.AlbumReader
import com.example.androidmaiden.presentation.ui.screens.music.player.MAX_COVER_BYTES
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicMeter
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicPlayer
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTags
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTrack
import com.example.androidmaiden.presentation.ui.screens.music.player.PROGRESS_INTERVAL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.*

@Composable
internal actual fun rememberMusicPicker(onResult: (Result<List<MusicTrack>>) -> Unit): () -> Unit {
    val resolver = LocalContext.current.contentResolver
    val callback by rememberUpdatedState(onResult)
    val fallback = stringResource("dev_audio")
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    uris.map { uri ->
                        ensureActive()
                        require(uri.scheme == "content")
                        MusicTrack(uri.toString(), resolver.documentName(uri).ifBlank { fallback })
                    }
                }
            }
            callback(result)
        }
    }
    return { launcher.launch(arrayOf("audio/*")) }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class AndroidMusicPlayer(private val context: Context) : MusicPlayer {
    override val meter = MusicMeter()
    private var engine: ExoPlayer? = null
    override var volume = 1f
        set(value) {
            field = value
            engine?.volume = value
        }

    override suspend fun play(track: MusicTrack, publish: (AudioState, MusicTags) -> Unit) {
        val uri = track.path.toUri()
        require(uri.scheme == "content")
        val renderers = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean) =
                DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf(TeeAudioProcessor(PeakSink(meter))))
                    .build()
        }
        val player = ExoPlayer.Builder(context, renderers).build()
        engine = player
        try {
            player.setWakeMode(C.WAKE_MODE_LOCAL)
            player.volume = volume
            player.prepareLocalAudio(uri, autoplay = true)
            var lyrics: Pair<String?, String?>? = null
            while (currentCoroutineContext().isActive) {
                val audio = player.audioSnapshot(track.name, track.path)
                if (audio.phase == Playback.Ended) return
                if (lyrics == null && audio.phase != Playback.Loading) lyrics = player.lyricTags()
                val tags = with(player.mediaMetadata) {
                    MusicTags(
                        title = title?.toString(),
                        artist = (artist ?: albumArtist)?.toString(),
                        album = albumTitle?.toString(),
                        composer = composer?.toString(),
                        source = subtitle?.toString(),
                        lyrics = lyrics?.first,
                        translation = lyrics?.second,
                        artwork = artworkData?.takeIf { it.size <= MAX_COVER_BYTES }
                    )
                }
                publish(audio, tags)
                delay(PROGRESS_INTERVAL)
            }
        } finally {
            engine = null
            player.release()
        }
    }

    override fun setPlaying(playing: Boolean) { engine?.playWhenReady = playing }
    override fun seek(position: Long) { engine?.seekTo(position) }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private class PeakSink(private val meter: MusicMeter) : TeeAudioProcessor.AudioBufferSink {
    private var pcm16 = false

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        pcm16 = encoding == C.ENCODING_PCM_16BIT
    }

    override fun handleBuffer(buffer: ByteBuffer) {
        if (!pcm16) return
        val samples = buffer.order(ByteOrder.nativeOrder()).asShortBuffer()
        var peak = 0
        for (index in 0 until samples.remaining() step 8) {
            peak = maxOf(peak, kotlin.math.abs(samples[index].toInt()))
        }
        meter.add(peak / 32768f)
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun ExoPlayer.lyricTags(): Pair<String?, String?> {
    var lyrics: String? = null
    var translation: String? = null
    for (group in currentTracks.groups) {
        if (!group.isSelected || group.type != C.TRACK_TYPE_AUDIO) continue
        val metadata = group.getTrackFormat(0).metadata ?: continue
        for (i in 0 until metadata.length()) {
            val (key, value) = when (val entry = metadata[i]) {
                is VorbisComment -> entry.key to entry.value
                is TextInformationFrame -> entry.description to entry.values.firstOrNull()
                is BinaryFrame -> if (entry.id == "USLT") "LYRICS" to decodeLyrics(entry.data) else continue
                else -> continue
            }
            when (key?.uppercase()) {
                "LYRICS", "UNSYNCEDLYRICS" -> lyrics = value
                "TRANSLATION" -> translation = value
            }
        }
    }
    return lyrics to translation
}

/** ID3 USLT has an encoding byte, language code, terminated descriptor, then the lyrics. */
private fun decodeLyrics(bytes: ByteArray): String? {
    if (bytes.size !in 5..262144) return null
    val charset = when (bytes[0].toInt()) {
        0 -> Charsets.ISO_8859_1
        1 -> Charsets.UTF_16
        2 -> Charsets.UTF_16BE
        3 -> Charsets.UTF_8
        else -> return null
    }
    return String(bytes, 4, bytes.size - 4, charset).substringAfter('\u0000', "")
        .trim('\uFEFF', '\u0000').ifBlank { null }
}

@Composable
internal actual fun rememberDurationReader(): (MusicTrack) -> Long? {
    val context = LocalContext.current.applicationContext
    return { track ->
        val uri = track.path.toUri()
        require(uri.scheme == "content")
        val reader = android.media.MediaMetadataRetriever()
        try {
            reader.setDataSource(context, uri)
            reader.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } finally {
            reader.release()
        }
    }
}

@Composable
internal actual fun rememberAlbumReader(): AlbumReader {
    val context = LocalContext.current.applicationContext
    return AlbumReader { track ->
        val reader = MediaMetadataRetriever()
        try {
            val uri = track.path.toUri()
            require(uri.scheme == "content")
            reader.setDataSource(context, uri)
            MusicTags(
                title = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE),
                artist = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                album = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                artwork = reader.embeddedPicture?.takeIf { it.size <= MAX_COVER_BYTES }
            )
        } finally {
            reader.release()
        }
    }
}
