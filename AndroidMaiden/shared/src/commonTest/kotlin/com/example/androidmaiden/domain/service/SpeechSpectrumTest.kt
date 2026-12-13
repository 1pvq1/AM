package com.example.androidmaiden.domain.service

import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.*

class SpeechSpectrumTest {
    @Test
    fun separatesSustainedNotesAndDecaysDuringSilence() {
        val spectrum = SpeechSpectrum()
        fun tone(bin: Int) = ShortArray(spectrum.sampleCount) {
            (12_000 * sin(2 * PI * it * bin / spectrum.sampleCount)).toInt().toShort()
        }
        val low = spectrum.analyze(tone(8), 32)
        val high = spectrum.analyze(tone(64), 64)
        assertTrue(high.bands.indexOf(high.bands.max()) > low.bands.indexOf(low.bands.max()))
        assertTrue(low.level in 0.25f..0.27f)
        val silence = ShortArray(spectrum.sampleCount)
        var tail = high
        repeat(20) { tail = spectrum.analyze(silence, (3L + it) * 32) }
        assertEquals(0f, tail.level)
        assertTrue(tail.bands.all { it < 0.01f })
    }

    @Test
    fun clipsVisualizerRangeEvenWithFullScaleInput() {
        val spectrum = SpeechSpectrum()
        val frame = spectrum.analyze(ShortArray(spectrum.sampleCount) { Short.MIN_VALUE }, 32)
        assertEquals(1f, frame.level)
        assertEquals(16, frame.bands.size)
        assertTrue(frame.bands.all { it in 0f..1f })
    }
}
