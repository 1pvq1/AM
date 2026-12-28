package com.example.androidmaiden.domain.service

import com.example.androidmaiden.domain.model.ChatMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class LyricAlignmentTest {
    @Test
    fun repeatedPhrasesKeepTheirPlaceAndWindowsNeverBecomeCues() = runTest {
        val rows = listOf("First line", "Refrain!", "Second line", "Refrain", "Missing")
        val segments = listOf(
            AudioSegment("a", 0, 0, 20_000, SegmentStatus.DONE,
                "[00:01.250]First LINE.\n[window:00:03.000]\nRefrain\n[00:14.500]Second line"),
            AudioSegment("a", 1, 19_000, 39_000, SegmentStatus.DONE,
                "[00:20.150]Refrain\n[00:21.000]Unexpected words\n[00:47.000]Missing")
        )
        val result = alignTranscript(rows, segments)
        assertEquals(listOf(1250L, null, 14500L, 20150L, null), result.times)
        assertEquals(3, result.matched)
    }

    private fun aligner(reply: () -> Flow<LlmTurnEvent>) = LyricAligner(object : LlmService {
        override fun streamTurn(request: LlmTurnRequest): Flow<LlmTurnEvent> {
            assertEquals("on_device", request.providerId)
            assertEquals("test", request.modelId)
            assertTrue(request.history.isEmpty())
            assertIs<ChatContentPart.Audio>(request.parts.single())
            return reply()
        }
        override fun generateContentStream(prompt: String, history: List<ChatMessage>) = emptyFlow<String>()
        override suspend fun validate() = true
        override suspend fun getAvailableModels() = emptyList<String>()
    })

    @Test
    fun localTranscriptionOnlyUsesAudibleMatchingWords() = runTest {
        val samples = ByteArray(44 + 32_000 * 3)
        for (i in 0 until 48_000) samples[45 + i * 2] = if (i < 16_000) 5 else 7
        val lines = listOf("First line", "第二句", "Last line")
        val window = AudioWindow(0, 3000, samples)
        val service = aligner {
            flowOf(LlmTurnEvent.TextDelta("[00:00.500]First line\n[00:01.000]第 二 句\n[00:02.000]Last line"),
                LlmTurnEvent.Finished())
        }
        val aligned = service.align(lines, flowOf(window), "test") { count, end ->
            assertEquals(1, count)
            assertEquals(3000, end)
        }
        assertEquals(listOf(null, 1000L, null), aligned.times)
        samples.fill(0)
        assertEquals(0, service.align(lines, flowOf(window), "test") { _, _ -> }.matched)
    }

    @Test
    fun cancelledAndIncompleteTranscriptsDoNotProduceAResult() = runTest {
        val window = flowOf(AudioWindow(0, 500, byteArrayOf()))
        val cancelled = aligner { flow { throw CancellationException() } }
        assertFailsWith<CancellationException> { cancelled.align(listOf("Test"), window, "test") { _, _ -> } }
        val failed = aligner { flowOf(LlmTurnEvent.TextDelta("[00:00]Test")) }
        assertFails { failed.align(listOf("Test"), window, "test") { _, _ -> } }
    }
}
