package com.example.androidmaiden.platform

import com.example.androidmaiden.domain.service.AudioWindow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.*
import kotlinx.coroutines.runBlocking

class PcmWindowsTest {
    @Test
    fun fractionalResamplingPreservesFrameCountAndChannelsAcrossBuffers() {
        for (rate in listOf(8000, 16000, 44100, 48000, 96000)) {
            val mix = PcmDownmix(rate, 2, false)
            var frames = 0
            for (offset in 0 until rate step 319) {
                val count = minOf(319, rate - offset)
                val data = ByteBuffer.allocate(count * 4).order(ByteOrder.LITTLE_ENDIAN)
                repeat(count) { data.putShort(100).putShort(300) }
                data.flip()
                val converted = ByteBuffer.wrap(mix.convert(data)).order(ByteOrder.LITTLE_ENDIAN)
                while (converted.hasRemaining()) {
                    assertEquals(200, converted.short.toInt())
                    frames++
                }
            }
            assertEquals(16000, frames)
        }
    }

    @Test
    fun floatConversionRejectsTruncatedFramesAndClipsSamples() {
        val mix = PcmDownmix(16000, 1, true)
        val data = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        data.putFloat(-2f).putFloat(.5f).flip()
        val result = ByteBuffer.wrap(mix.convert(data)).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(-32767, result.short.toInt())
        assertEquals(16384, result.short.toInt())
        assertFailsWith<IllegalArgumentException> { mix.convert(ByteBuffer.allocate(3)) }
    }

    @Test
    fun unevenCodecBuffersProduceContinuousOverlappingWindows() = runBlocking {
        val data = ByteArray(39 * 32000 + 640) { (it % 251).toByte() }
        val rows = mutableListOf<AudioWindow>()
        val windows = PcmWindows { rows += it }
        for (i in data.indices step 4094) {
            val chunk = data.copyOfRange(i, minOf(i + 4094, data.size))
            windows.append(chunk, chunk.size)
        }
        windows.finish()
        assertEquals(listOf(0L, 19000L, 38000L), rows.map { it.startMillis })
        assertEquals(listOf(20000L, 39000L, 39020L), rows.map { it.endMillis })
        for (row in rows) {
            assertContentEquals(data.copyOfRange(row.startMillis.toInt() * 32, row.endMillis.toInt() * 32),
                row.wave.copyOfRange(44, row.wave.size))
        }
    }
}
