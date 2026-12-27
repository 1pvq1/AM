package com.example.androidmaiden.domain.service

import kotlin.test.*

class LyricTranscriptTest {
    @Test
    fun lineTimesRequireAcousticEvidenceAndUseAbsoluteOffsets() {
        val pcm = ByteArray(44 + 32000 * 4)
        for (start in listOf(1000, 2500)) for (i in 0..1599) pcm[45 + start * 32 + i * 2] = 6
        val window = AudioWindow(19000, 23000, pcm)
        val words = "[song]\n[00:01.05]One\n\n[00:02.40]One"
        val detected = LyricTranscript(AudioIntent.TRANSCRIBE)
        assertEquals("[00:20.000]One\n\n[00:21.500]One", detected.consume(words, window, ""))
        assertTrue(detected.singing)
        pcm.fill(0)
        val forced = LyricTranscript(AudioIntent.LYRICS)
        assertEquals("[window:00:19.000]\nOne\n\nOne", forced.consume(words, window, ""))
        assertEquals("", forced.consume("[silence]", window, ""))
    }

    @Test
    fun speechStaysOrdinaryTextAndOverridesModelClassification() {
        val speech = LyricTranscript(AudioIntent.SPEECH)
        val window = AudioWindow(0, 8000, byteArrayOf())
        assertEquals("Spoken words.", speech.consume("[song]\nSpoken words.", window, ""))
        assertFalse(speech.singing)
        val auto = LyricTranscript(AudioIntent.TRANSCRIBE)
        auto.consume("Ordinary speech", window, "")
        assertFalse(auto.singing)
    }
}
