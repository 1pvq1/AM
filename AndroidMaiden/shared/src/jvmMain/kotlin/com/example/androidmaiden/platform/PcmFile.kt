package com.example.androidmaiden.platform

import com.example.androidmaiden.domain.service.SpeechSpectrum
import com.example.androidmaiden.domain.service.WaveformFrame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

internal const val VOICE_PCM_RATE = 16_000

/** Decode the first audio stream to 16 kHz mono PCM. No media is copied or transmitted. */
internal suspend fun readPcmFile(file: File, onFrame: suspend (WaveformFrame, Int) -> Unit) {
    val spectrum = SpeechSpectrum()
    val samples = ShortArray(spectrum.sampleCount)
    var count = 0L
    decodePcmFile(file, samples.size) { bytes, byteCount ->
        val read = byteCount / Short.SIZE_BYTES
        var clipped = 0
        for (i in 0 until read) {
            val low = bytes[2 * i].toInt() and 0xff
            samples[i] = ((bytes[2 * i + 1].toInt() shl 8) or low).toShort()
            if (samples[i] == Short.MIN_VALUE || samples[i] == Short.MAX_VALUE) clipped++
        }
        samples.fill(0, fromIndex = read)
        count += read
        onFrame(spectrum.analyze(samples, count * 1_000 / VOICE_PCM_RATE), clipped)
    }
}

/** The consumer owns each PCM buffer until it returns. Subsequent frames reuse that buffer. */
internal suspend fun decodePcmFile(
    file: File,
    samplesPerFrame: Int,
    startSeconds: Int = 0,
    maxSeconds: Int? = null,
    consume: suspend (ByteArray, Int) -> Unit
) = withContext(Dispatchers.IO) {
    require(file.isFile && file.canRead())
    require(samplesPerFrame > 0 && startSeconds >= 0 && (maxSeconds == null || maxSeconds > 0))
    val ffmpeg = sequenceOf(
        System.getenv("MAIDEN_FFMPEG"),
        "/opt/homebrew/bin/ffmpeg",
        "/usr/local/bin/ffmpeg",
        "/usr/bin/ffmpeg"
    ).filterNotNull().firstOrNull { File(it).canExecute() } ?: error("Install FFmpeg or set MAIDEN_FFMPEG.")
    val args = buildList {
        addAll(listOf(ffmpeg, "-nostdin", "-v", "error", "-protocol_whitelist", "file,pipe", "-ss", startSeconds.toString(), "-i", file.absolutePath))
        if (maxSeconds != null) addAll(listOf("-t", maxSeconds.toString()))
        addAll(listOf("-map", "0:a:0", "-vn", "-ac", "1", "-ar", VOICE_PCM_RATE.toString(), "-f", "s16le", "pipe:1"))
    }
    val child = ProcessBuilder(args).redirectError(ProcessBuilder.Redirect.DISCARD).start()
    try {
        val buffer = ByteArray(samplesPerFrame * Short.SIZE_BYTES)
        var hadAudio = false
        child.inputStream.buffered().use { stream ->
            while (true) {
                ensureActive()
                val read = stream.readNBytes(buffer, 0, buffer.size)
                if (read == 0) break
                check(read % Short.SIZE_BYTES == 0)
                hadAudio = true
                consume(buffer, read)
            }
        }
        check(child.waitFor() == 0) { "FFmpeg could not decode this audio file." }
        check(hadAudio) { "The requested source range contains no audio samples." }
    } finally {
        child.destroyForcibly()
    }
}
