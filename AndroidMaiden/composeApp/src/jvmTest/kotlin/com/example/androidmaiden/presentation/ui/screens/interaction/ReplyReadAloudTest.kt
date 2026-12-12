package com.example.androidmaiden.presentation.ui.screens.interaction

import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.presentation.ui.markdown.prepareSpokenSentences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class ReplyReadAloudTest {
    @Test
    fun bothMarkdownModesKeepDistinctRangesAndReadVisibleProse() {
        val reply = """
            ## Heading
            Same **words**. Same words.

            - 你好！再见。
            - [Guide](https://example.test/private)

            <think>Hidden. Not a reply.</think>

            ~~~
            <think>Literal code</think>
            Code.
            ~~~

            | Left | Right |
            | --- | --- |
            | Skip | Table |
        """.trimIndent()
        for (rich in listOf(false, true)) {
            val spoken = prepareSpokenSentences(reply, rich)
            assertEquals(listOf("Heading", "Same words.", "Same words.", "你好！", "再见。", "Guide"), spoken.map { it.text }, "rich=$rich")
            assertEquals(spoken[1].block, spoken[2].block)
            assertTrue(spoken[1].range.end < spoken[2].range.start)
        }
    }

    @Test
    fun boundsLongSentencesWithoutSplittingSurrogatePairs() {
        val source = "a".repeat(3999) + "😀" + "b".repeat(4200)
        val spoken = prepareSpokenSentences(source, rich = false)
        assertTrue(spoken.all { it.text.length <= 4000 })
        assertEquals(source, spoken.joinToString("") { it.text })
    }

    @Test
    fun pauseRetainsTheHighlightAndResumeReplaysTheSameSentence() = runTest {
        val engine = TestEngine()
        val player = ReplyReadAloud(backgroundScope, engine, StandardTestDispatcher(testScheduler))
        val target = SpokenReply("chat", 1)
        player.toggle(target, "First. Second.", false, SYSTEM_SPEECH_ENGINE)
        runCurrent()
        assertNull(player.state.value?.sentence)
        engine.utterances.single().start.complete(Unit)
        runCurrent()
        val first = assertNotNull(player.state.value?.sentence)
        player.stopFollowing()
        player.toggleCurrent()
        runCurrent()
        assertEquals(first, player.state.value?.sentence)
        assertEquals(SpeechPhase.PAUSED, player.state.value?.phase)
        assertEquals(false, player.state.value?.follow)
        player.toggleCurrent()
        runCurrent()
        assertEquals(listOf("First.", "First."), engine.utterances.map { it.text })
        engine.utterances.last().finish()
        runCurrent()
        assertEquals("Second.", engine.utterances.last().text)
        engine.utterances.last().finish()
        runCurrent()
        assertNull(player.state.value)
        assertEquals(2, engine.closed)
    }

    @Test
    fun nativePauseResumesWithoutRestartingSentence() = runTest {
        val engine = TestEngine(nativePause = true)
        val player = ReplyReadAloud(backgroundScope, engine, StandardTestDispatcher(testScheduler))
        player.toggle(SpokenReply("chat", 1), "One sentence.", false, SYSTEM_SPEECH_ENGINE)
        runCurrent()
        engine.utterances.single().start.complete(Unit)
        runCurrent()
        player.toggleCurrent()
        assertEquals(SpeechPhase.PAUSED, player.state.value?.phase)
        player.toggleCurrent()
        runCurrent()
        assertEquals(SpeechPhase.PLAYING, player.state.value?.phase)
        assertEquals(1, engine.utterances.size)
        assertEquals(0, engine.closed)
    }

    @Test
    fun stoppedCallbacksCannotAffectTheNextSessionOrVersion() = runTest {
        val engine = TestEngine()
        val player = ReplyReadAloud(backgroundScope, engine, StandardTestDispatcher(testScheduler))
        player.toggle(SpokenReply("first", 1), "Old.", false, SYSTEM_SPEECH_ENGINE)
        runCurrent()
        val old = engine.utterances.single()
        player.stop()
        val next = SpokenReply("next", 2)
        player.toggle(next, "New.", false, SYSTEM_SPEECH_ENGINE)
        old.finish()
        runCurrent()
        assertEquals(next, player.state.value?.reply)
        assertNull(player.state.value?.sentence)
        engine.utterances.last().start.complete(Unit)
        runCurrent()
        assertEquals("New.", player.state.value?.sentence?.text)
        player.stop()
        runCurrent()
        assertNull(player.state.value)
        assertEquals(2, engine.closed)
    }

    @Test
    fun missingEngineNeverStartsPlayback() = runTest {
        val engine = TestEngine()
        val player = ReplyReadAloud(backgroundScope, engine, StandardTestDispatcher(testScheduler))
        player.toggle(SpokenReply("chat", 1), "One.", false, "android:removed")
        runCurrent()
        assertEquals(SpeechError.UNAVAILABLE, player.error.value)
        assertNull(player.state.value)
        assertTrue(engine.utterances.isEmpty())
    }

    private class TestEngine(private val nativePause: Boolean = false) : SpeechEngine {
        val utterances = mutableListOf<Utterance>()
        var closed = 0
        override fun engines() = listOf(SpeechEngineOption(SYSTEM_SPEECH_ENGINE))
        override suspend fun open(id: String) = object : SpeechSession {
            override fun speak(text: String) = flow {
                val utterance = Utterance(text).also { utterances.add(it) }
                utterance.start.await()
                emit(Unit)
                utterance.done.await()
            }
            override fun pause() = nativePause
            override fun resume() = nativePause
            override fun close() { closed++ }
        }
    }

    private class Utterance(val text: String) {
        val start = CompletableDeferred<Unit>()
        val done = CompletableDeferred<Unit>()
        fun finish() {
            start.complete(Unit)
            done.complete(Unit)
        }
    }
}
