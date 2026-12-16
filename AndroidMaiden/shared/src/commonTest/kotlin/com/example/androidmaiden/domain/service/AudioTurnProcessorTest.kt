package com.example.androidmaiden.domain.service

import com.example.androidmaiden.domain.model.ChatMessage
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class AudioTurnProcessorTest {
    private val request = LlmTurnRequest("Describe the recording", emptyList())
    private val windows = flowOf(AudioWindow(0, 20000, byteArrayOf(1)), AudioWindow(19000, 21000, byteArrayOf(2)))

    private fun processor(reply: (LlmTurnRequest) -> Flow<LlmTurnEvent>) = AudioTurnProcessor(object : LlmService {
        override fun streamTurn(request: LlmTurnRequest) = reply(request)
        override fun generateContentStream(prompt: String, history: List<ChatMessage>) = emptyFlow<String>()
        override suspend fun validate() = true
        override suspend fun getAvailableModels() = emptyList<String>()
    })

    @Test
    fun boundaryAndAudioOnlyTurnPreserveNativeInput() = runTest {
        assertEquals(1, audioWindowCount(20_000))
        assertEquals(2, audioWindowCount(20_001))
        assertEquals(2, audioWindowCount(39_000))
        assertEquals(20, audioWindowCount(366942))
        val result = processor {
            assertTrue(it.prompt.isEmpty())
            assertContentEquals(byteArrayOf(1), (it.parts.single() as ChatContentPart.Audio).wave)
            flowOf(LlmTurnEvent.TextDelta("short"), LlmTurnEvent.Finished())
        }.stream(request.copy(prompt = ""), "file", 20_000, windows.take(1), AudioIntent.ASK, {}, update = {}).toList()
        assertEquals("short", result.filterIsInstance<LlmTurnEvent.TextDelta>().single().text)
    }

    @Test
    fun transcriptionAndTranslationPublishPartialAndOrderedDeduplicatedLines() = runTest {
        for (intent in listOf(AudioIntent.TRANSCRIBE, AudioIntent.TRANSLATE)) {
            val saved = mutableListOf<AudioSegment>()
            val states = mutableListOf<AudioProcessingState>()
            val events = processor {
                assertNull(it.tools)
                val text = if (saved.isEmpty()) "start here" else "here this time"
                flowOf(LlmTurnEvent.TextDelta(text), LlmTurnEvent.Finished())
            }.stream(request, "clip", 21000, windows, intent, { saved += it }, update = { states += it }).toList()
            assertTrue(states.any { it.active?.text == "start here" && it.completed == 0 })
            assertEquals(listOf(0L, 19000L), saved.map { it.startMillis })
            assertEquals(2, states.last().completed)
            assertEquals("start here\nthis time", events.filterIsInstance<LlmTurnEvent.TextDelta>().single().text)
            assertIs<LlmTurnEvent.Finished>(events.last())
        }
    }

    @Test
    fun analysisUsesEveryWindowButEmitsOnlyTheSynthesizedAnswer() = runTest {
        val calls = mutableListOf<LlmTurnRequest>()
        val events = processor {
            calls += it
            val text = if (it.parts.isEmpty()) "one answer" else "evidence ${calls.size}"
            flowOf(LlmTurnEvent.TextDelta(text), LlmTurnEvent.Finished())
        }.stream(request, "clip", 21000, windows, AudioIntent.ASK, {}, update = {}).toList()
        assertEquals(3, calls.size)
        assertTrue(calls.all { it.tools == null && request.prompt in it.prompt })
        assertTrue(calls.last().parts.isEmpty())
        assertContains(calls.last().prompt, "evidence 2")
        assertEquals("one answer", events.filterIsInstance<LlmTurnEvent.TextDelta>().single().text)
    }

    @Test
    fun largeFindingsAreCondensedBeforeTheFinalAnswer() = runTest {
        val calls = mutableListOf<LlmTurnRequest>()
        val result = processor { turn ->
            calls += turn
            val text = when {
                turn.parts.isNotEmpty() -> "observation ".repeat(80)
                turn.prompt.startsWith("Condense") -> "summary"
                else -> "result"
            }
            flowOf(LlmTurnEvent.TextDelta(text), LlmTurnEvent.Finished())
        }.stream(request, "clip", 21000, windows, AudioIntent.ASK, {}, update = {}).toList()
        assertTrue(calls.any { it.prompt.startsWith("Condense") })
        assertContains(calls.last().prompt, "summary")
        assertEquals("result", result.filterIsInstance<LlmTurnEvent.TextDelta>().single().text)
    }

    @Test
    fun cancellationPersistsOnlyReceivedTextAndDoesNotStartAnotherWindow() = runTest {
        val saved = mutableListOf<AudioSegment>()
        val entered = CompletableDeferred<Unit>()
        val job = launch {
            processor {
                flow {
                    emit(LlmTurnEvent.TextDelta("early"))
                    entered.complete(Unit)
                    awaitCancellation()
                }
            }.stream(request, "clip", 21000, windows, AudioIntent.TRANSCRIBE, { saved += it }, update = {}).collect()
        }
        entered.await()
        job.cancelAndJoin()
        assertEquals(SegmentStatus.INTERRUPTED, saved.single().status)
        assertEquals("early", saved.single().text)
    }

    @Test
    fun prematureStreamClosureCannotProduceACompleteTranscript() = runTest {
        assertFailsWith<IllegalStateException> {
            processor { flowOf(LlmTurnEvent.TextDelta("partial")) }
                .stream(request, "clip", 21000, windows, AudioIntent.TRANSCRIBE, {}, update = {}).collect()
        }
    }
}
