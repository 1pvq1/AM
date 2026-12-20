package com.example.androidmaiden.platform

import com.example.androidmaiden.domain.service.AudioWindow
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal const val VOICE_PCM_RATE = 16_000

/** Both decoders feed little-endian mono PCM16. Frame boundaries are independent of codec buffers. */
internal class PcmWindows(private val publish: suspend (AudioWindow) -> Unit) {
    private val bytesPerSecond = VOICE_PCM_RATE * Short.SIZE_BYTES
    private val buffer = ByteArray(bytesPerSecond * 20)
    private var filled = 0
    private var start = 0L

    suspend fun append(bytes: ByteArray, count: Int) {
        require(count in 0..bytes.size && count % 2 == 0)
        var offset = 0
        while (offset < count) {
            val length = minOf(count - offset, buffer.size - filled)
            bytes.copyInto(buffer, filled, offset, offset + length)
            offset += length
            filled += length
            if (filled == buffer.size) {
                emitWindow()
                buffer.copyInto(buffer, 0, filled - bytesPerSecond, filled)
                filled = bytesPerSecond
                start += 19_000
            }
        }
    }

    suspend fun finish() {
        check(filled > 0) { "The recording contains no audio." }
        if (start == 0L || filled > bytesPerSecond) emitWindow()
    }

    private suspend fun emitWindow() {
        publish(AudioWindow(start, start + (filled * 1000L + bytesPerSecond - 1) / bytesPerSecond, wave(buffer, filled)))
    }
}

internal fun wave(pcm: ByteArray, count: Int): ByteArray {
    val waveHeaderBytes = 44
    return ByteBuffer.allocate(waveHeaderBytes + count).order(ByteOrder.LITTLE_ENDIAN)
        .put("RIFF".encodeToByteArray()).putInt(count + waveHeaderBytes - 8)
        .put("WAVEfmt ".encodeToByteArray()).putInt(16)
        .putShort(1).putShort(1)
        .putInt(VOICE_PCM_RATE).putInt(VOICE_PCM_RATE * Short.SIZE_BYTES)
        .putShort(Short.SIZE_BYTES.toShort()).putShort(16)
        .put("data".encodeToByteArray()).putInt(count)
        .put(pcm, 0, count).array()
}
