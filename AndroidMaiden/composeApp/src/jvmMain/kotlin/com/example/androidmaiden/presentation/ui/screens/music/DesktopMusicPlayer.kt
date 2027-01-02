package com.example.androidmaiden.presentation.ui.screens.music

import androidx.compose.runtime.Composable
import com.example.androidmaiden.domain.service.isSupportedMusic
import com.example.androidmaiden.platform.chooseDesktopFiles
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.screens.fileSystem.AudioState
import com.example.androidmaiden.presentation.ui.screens.fileSystem.Playback
import com.example.androidmaiden.presentation.ui.screens.music.library.AlbumReader
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.MusicLyrics
import com.example.androidmaiden.presentation.ui.screens.music.player.MAX_COVER_BYTES
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicMeter
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicPlayer
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTags
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTrack
import com.example.androidmaiden.presentation.ui.screens.music.player.PROGRESS_INTERVAL
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import java.io.File
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem

@Composable
internal actual fun rememberMusicPicker(onResult: (Result<List<MusicTrack>>) -> Unit): () -> Unit {
    val title = stringResource("music_pick")
    return {
        onResult(runCatching {
            chooseDesktopFiles(title, ::isMusicFile).map {
                // A native FileDialog may ignore its filename filter.
                require(isMusicFile(it.name))
                MusicTrack(it.absolutePath, it.name)
            }
        })
    }
}

internal fun isMusicFile(name: String) = isSupportedMusic(name)

/** Stream stereo PCM to Java Sound. Seeking replaces only the decoder, never the queue. */
internal class DesktopMusicPlayer : MusicPlayer {
    override val meter = MusicMeter()
    @Volatile override var volume = 1f
    @Volatile private var playing = true
    @Volatile private var position = 0L
    private var requestedPosition: Long? = null

    override fun setPlaying(playing: Boolean) { this.playing = playing }
    override fun seek(position: Long) { requestedPosition = position }

    override suspend fun play(track: MusicTrack, publish: (AudioState, MusicTags) -> Unit) = coroutineScope {
        val file = File(track.path)
        val (duration, tags) = withContext(Dispatchers.IO) { readMusicTags(file) }
        do {
            position = requestedPosition ?: 0L
            requestedPosition = null
            val decoder = async(Dispatchers.IO) { stream(file, position) }
            try {
                while (requestedPosition == null && !decoder.isCompleted) {
                    val phase = if (playing) Playback.Playing else Playback.Paused
                    publish(AudioState(track.name, phase, position.coerceAtMost(duration), duration, track.path), tags)
                    delay(PROGRESS_INTERVAL)
                }
                if (decoder.isCompleted) decoder.await()
            } finally {
                decoder.cancelAndJoin()
            }
        } while (requestedPosition != null)
    }

    private suspend fun stream(file: File, start: Long) {
        val format = AudioFormat(44100f, 16, 2, true, false)
        AudioSystem.getSourceDataLine(format).use { line ->
            line.open(format, 17640)
            val process = mediaProcess("ffmpeg", "-nostdin", "-ss", (start / 1000.0).toString(),
                "-i", file.absolutePath, "-map", "0:a:0", "-vn", "-ac", "2", "-ar", "44100",
                "-f", "s16le", "pipe:1")
            try {
                val buffer = ByteArray(4096)
                var decoded = false
                process.inputStream.buffered().use { input ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        if (!playing) {
                            line.stop()
                            while (!playing) delay(50)
                        }
                        if (!line.isRunning) line.start()
                        val count = input.readNBytes(buffer, 0, buffer.size)
                        if (count == 0) break
                        check(count % format.frameSize == 0)
                        meter.add(applyMusicGain(buffer, count, volume))
                        line.write(buffer, 0, count)
                        decoded = true
                        position = start + line.longFramePosition * 1000 / 44100
                    }
                }
                check(process.waitFor() == 0 && (decoded || start > 0))
                line.drain()
            } finally {
                process.destroyForcibly()
            }
        }
    }
}

/** Apply gain to both channels of signed, little-endian 16-bit PCM and return its peak. */
internal fun applyMusicGain(buffer: ByteArray, count: Int, volume: Float): Float {
    var peak = 0
    for (i in 0 until count step 2) {
        val sample = (buffer[i + 1].toInt() shl 8) or (buffer[i].toInt() and 255)
        val scaled = (sample * volume).toInt()
        if (volume != 1f) {
            buffer[i] = scaled.toByte()
            buffer[i + 1] = (scaled shr 8).toByte()
        }
        peak = maxOf(peak, kotlin.math.abs(scaled))
    }
    return peak / 32768f
}

/** Use the same local FFmpeg installation and file-only protocol policy as media preparation. */
private fun mediaProcess(tool: String, vararg args: String): Process {
    val executable = listOfNotNull(System.getenv("MAIDEN_FFMPEG")?.let { File(it).parent },
        "/opt/homebrew/bin", "/usr/local/bin", "/usr/bin")
        .map { File(it, tool) }.first { it.canExecute() }
    return ProcessBuilder(executable.path, "-v", "error", "-protocol_whitelist", "file,pipe", *args)
        .redirectError(ProcessBuilder.Redirect.DISCARD).start()
}

private fun readOutput(limit: Int, tool: String, vararg args: String): ByteArray {
    val process = mediaProcess(tool, *args)
    try {
        val bytes = process.inputStream.use { it.readNBytes(limit + 1) }
        check(bytes.size in 1..limit && process.waitFor() == 0)
        return bytes
    } finally {
        process.destroyForcibly()
    }
}

internal fun readMusicTags(file: File, thumbnail: Boolean = false): Pair<Long, MusicTags> {
    require(file.isFile && file.canRead())
    val data = readOutput(512 * 1024, "ffprobe", "-show_entries",
        "format=duration:format_tags=title,artist,album,composer,show,lyrics,lyrics-eng,translation:stream=codec_type:stream_disposition=attached_pic",
        "-of", "json", file.absolutePath)
    val info = Json.parseToJsonElement(data.decodeToString()).jsonObject
    val format = info.getValue("format").jsonObject
    val streams = info.getValue("streams").jsonArray
    require(streams.any { it.jsonObject["codec_type"]?.jsonPrimitive?.content == "audio" })
    val duration = (format.getValue("duration").jsonPrimitive.double * 1000).toLong()
    require(duration > 0)
    val tags = format["tags"]?.jsonObject?.mapKeys { it.key.lowercase() }.orEmpty()
    fun tag(key: String) = tags[key]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
    val edge = if (thumbnail) 256 else 960
    val artwork = streams.indexOfFirst {
        it.jsonObject["disposition"]?.jsonObject?.get("attached_pic")?.jsonPrimitive?.int == 1
    }.takeIf { it >= 0 }?.let { index ->
        runCatching {
            readOutput(
                MAX_COVER_BYTES, "ffmpeg", "-nostdin", "-i", file.absolutePath, "-map", "0:$index",
                "-frames:v", "1", "-vf", "scale=${edge}:${edge}:force_original_aspect_ratio=decrease",
                "-c:v", "png", "-f", "image2pipe", "pipe:1")
        }.getOrNull()
    }
    if (thumbnail) return duration to MusicTags(
        tag("title"),
        tag("artist"),
        tag("album"),
        artwork = artwork
    )
    val embedded = tag("lyrics") ?: tag("lyrics-eng")
    val sidecar = File(file.parentFile, file.nameWithoutExtension + ".lrc")
    val lyrics = if (MusicLyrics(embedded, null).synchronized) embedded else runCatching {
        if (sidecar.isFile && sidecar.length() in 1..262144) {
            sidecar.readText().removePrefix("\uFEFF").takeIf { MusicLyrics(it, null).synchronized }
        } else null
    }.getOrNull() ?: embedded
    return duration to MusicTags(
        tag("title"), tag("artist"), tag("album"), tag("composer"), tag("show"),
        lyrics, tag("translation"), artwork
    )
}

@Composable
internal actual fun rememberDurationReader(): (MusicTrack) -> Long? = { track ->
    val file = File(track.path)
    if (!file.isFile || !file.canRead()) null else {
        val process = mediaProcess("ffprobe", "-show_entries", "format=duration",
            "-of", "default=noprint_wrappers=1:nokey=1", file.absolutePath)
        try {
            if (process.waitFor(5, java.util.concurrent.TimeUnit.SECONDS) && process.exitValue() == 0) {
                process.inputStream.bufferedReader().use { it.readLine()?.toDoubleOrNull()?.times(1000)?.toLong() }
            } else null
        } finally {
            process.destroyForcibly()
        }
    }
}

@Composable
internal actual fun rememberAlbumReader(): AlbumReader = AlbumReader { track ->
    readMusicTags(File(track.path), thumbnail = true).second
}
