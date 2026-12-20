package com.example.androidmaiden.platform

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/** Time-weighted averaging keeps fractional samples across decoder output buffers. */
internal class PcmDownmix(private val rate: Int, private val channels: Int, private val floating: Boolean) {
    init {
        require(rate in 8000..384000 && channels in 1..32) { "Unsupported audio layout." }
    }

    private var weighted = 0.0
    private var remaining = rate

    fun convert(input: ByteBuffer): ByteArray {
        input.order(ByteOrder.LITTLE_ENDIAN)
        val frameSize = channels * if (floating) 4 else 2
        require(input.remaining() % frameSize == 0) { "Incomplete PCM frame." }
        val frames = input.remaining() / frameSize
        val output = ByteBuffer.allocate(((frames * VOICE_PCM_RATE.toLong() + rate - remaining) / rate).toInt() * 2)
            .order(ByteOrder.LITTLE_ENDIAN)
        repeat(frames) {
            var sum = 0.0
            repeat(channels) {
                sum += if (floating) input.float.coerceIn(-1f, 1f) * 32767.0 else input.short.toDouble()
            }
            var units = VOICE_PCM_RATE
            while (units > 0) {
                val used = minOf(units, remaining)
                weighted += sum * used
                units -= used
                remaining -= used
                if (remaining == 0) {
                    output.putShort((weighted / rate / channels).roundToInt().toShort())
                    remaining = rate
                    weighted = 0.0
                }
            }
        }
        return output.array()
    }
}
