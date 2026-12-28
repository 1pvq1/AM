package com.example.androidmaiden.domain.service

import com.example.androidmaiden.domain.model.*
import kotlin.test.*

class GenerationGuardTest {
    @Test
    fun detectsBrokenTokensAcrossChunksAndAllowsChorusesAndCode() {
        val guard = GenerationGuard()
        guard.accept("| label | count |\n".repeat(50))
        guard.accept("Repeat this line\n".repeat(50))
        guard.accept("```kotlin\n" + "abc".repeat(300) + "\n```")
        assertFailsWith<GenerationLoop> {
            "AICItreIPA".repeat(30).chunked(13).forEach(guard::accept)
        }
    }

    @Test
    fun onlyExplicitRequestsPromptForReuse() {
        assertEquals(AudioIntent.TRANSCRIBE, reprocessIntent("Try to transcribe again"))
        assertEquals(AudioIntent.TRANSCRIBE, reprocessIntent("请重新转写音频"))
        assertEquals(AudioIntent.ASK, reprocessIntent("Analyze the previous photo"))
        assertNull(reprocessIntent("What does this mean?"))
        assertNull(reprocessIntent("Do not transcribe it again"))
    }

    @Test
    fun budgetsRespectReplyLimit() {
        assertEquals(0, ThinkingPreference().tokens(512))
        assertEquals(128, ThinkingPreference(ThinkingMode.MEDIUM).tokens(512))
        assertEquals(255, ThinkingPreference(ThinkingMode.CUSTOM, 512).tokens(256))
        assertNotNull(LocalModelProfile(thinking = ThinkingPreference(ThinkingMode.CUSTOM, 512)).validationError(8))
        assertNotNull(LocalModelProfile(sampling = LocalSampling(repetitionPenalty = Float.NaN)).validationError(8))
    }
}
