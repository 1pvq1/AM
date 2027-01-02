package com.example.androidmaiden.platform.audio

import com.example.androidmaiden.platform.PcmDownmix
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.nio.ByteBuffer
import kotlin.time.TimeSource

/** Reads managed files and explicitly selected content URIs. Release the codec even when a window collector stops early. */
internal suspend fun decodeAndroidPcm(path: String, context: android.content.Context? = null, consume: suspend (ByteArray) -> Unit) {
    val extractor = MediaExtractor()
    try {
        if (path.startsWith("content://")) extractor.setDataSource(requireNotNull(context), android.net.Uri.parse(path), null)
        else {
            require(path.startsWith("/"))
            extractor.setDataSource(path)
        }
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: error("No supported audio track.")
        extractor.selectTrack(track)
        val format = extractor.getTrackFormat(track)
        val mime = checkNotNull(format.getString(MediaFormat.KEY_MIME))
        if (mime == MediaFormat.MIMETYPE_AUDIO_RAW) {
            val mix = format.downmix()
            val input = ByteBuffer.allocateDirect(256 * 1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                input.clear()
                val count = extractor.readSampleData(input, 0)
                if (count < 0) break
                input.position(0)
                input.limit(count)
                consume(mix.convert(input))
                if (!extractor.advance()) break
            }
            return
        }
        val codec = MediaCodec.createDecoderByType(mime)
        try {
            codec.configure(format, null, null, 0)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var ended = false
            var mix: PcmDownmix? = null
            var last = TimeSource.Monotonic.markNow()
            while (true) {
                currentCoroutineContext().ensureActive()
                check(last.elapsedNow().inWholeSeconds < 15) { "Audio decoder timed out. Retry the attachment." }
                val index = if (ended) -1 else codec.dequeueInputBuffer(10000)
                if (index >= 0) {
                    val count = extractor.readSampleData(checkNotNull(codec.getInputBuffer(index)), 0)
                    if (count < 0) {
                        ended = true
                        codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    } else {
                        codec.queueInputBuffer(index, 0, count, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
                val output = codec.dequeueOutputBuffer(info, 10000)
                if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) mix = codec.outputFormat.downmix()
                if (output < 0) continue
                val bytes = try {
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        val converter = mix ?: codec.outputFormat.downmix().also { mix = it }
                        converter.convert(checkNotNull(codec.getOutputBuffer(output)))
                    } else null
                } finally {
                    codec.releaseOutputBuffer(output, false)
                }
                if (bytes != null) consume(bytes)
                last = TimeSource.Monotonic.markNow()
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
        } finally {
            codec.release()
        }
    } finally {
        extractor.release()
    }
}

private fun MediaFormat.downmix(): PcmDownmix {
    val encoding = if (containsKey(MediaFormat.KEY_PCM_ENCODING)) getInteger(MediaFormat.KEY_PCM_ENCODING)
        else AudioFormat.ENCODING_PCM_16BIT
    require(encoding == AudioFormat.ENCODING_PCM_16BIT || encoding == AudioFormat.ENCODING_PCM_FLOAT) {
        "Unsupported PCM encoding. Choose a 16-bit recording."
    }
    return PcmDownmix(getInteger(MediaFormat.KEY_SAMPLE_RATE), getInteger(MediaFormat.KEY_CHANNEL_COUNT),
        encoding == AudioFormat.ENCODING_PCM_FLOAT)
}
