package com.example.androidmaiden.domain.service

import kotlin.math.*

/** Windowed FFT for successive 16 kHz mono PCM frames. Scratch buffers are reused. */
class SpeechSpectrum {
    val sampleCount = 512
    private val real = DoubleArray(sampleCount)
    private val imaginary = DoubleArray(sampleCount)
    private val window = DoubleArray(sampleCount) { 0.5 - 0.5 * cos(2 * PI * it / (sampleCount - 1)) }
    private val twiddleCos = DoubleArray(sampleCount / 2) { cos(-2 * PI * it / sampleCount) }
    private val twiddleSin = DoubleArray(sampleCount / 2) { sin(-2 * PI * it / sampleCount) }
    private val reversedIndices = IntArray(sampleCount).also { indices ->
        for (i in 1 until indices.size) {
            indices[i] = (indices[i shr 1] shr 1) or ((i and 1) * (sampleCount shr 1))
        }
    }
    private val edges = IntArray(17) { (2.0 * 100.0.pow(it / 16.0)).roundToInt() }
    private val levels = FloatArray(edges.lastIndex)

    fun analyze(samples: ShortArray, elapsedMillis: Long): WaveformFrame {
        require(samples.size == sampleCount)
        var energy = 0.0
        for (i in samples.indices) {
            val sample = samples[i] / 32768.0
            energy += sample * sample
            val reverse = reversedIndices[i]
            real[reverse] = sample * window[i]
            imaginary[reverse] = 0.0
        }
        var width = 2
        while (width <= sampleCount) {
            val half = width / 2
            for (column in 0 until half) {
                val twiddle = column * (sampleCount / width)
                val cosine = twiddleCos[twiddle]
                val sine = twiddleSin[twiddle]
                for (left in column until sampleCount step width) {
                    val right = left + half
                    val x = cosine * real[right] - sine * imaginary[right]
                    val y = cosine * imaginary[right] + sine * real[right]
                    real[right] = real[left] - x
                    imaginary[right] = imaginary[left] - y
                    real[left] += x
                    imaginary[left] += y
                }
            }
            width *= 2
        }
        for (band in levels.indices) {
            var maximum = 0.0
            for (bin in edges[band] until max(edges[band] + 1, edges[band + 1])) {
                maximum = max(maximum, hypot(real[bin], imaginary[bin]))
            }
            val measured = sqrt((maximum / (sampleCount / 4)).coerceIn(0.0, 1.0)).toFloat()
            levels[band] = max(measured, levels[band] * 0.78f)
        }
        return WaveformFrame(sqrt(energy / sampleCount).toFloat(), levels.toList(), elapsedMillis)
    }
}
