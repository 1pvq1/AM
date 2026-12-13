package com.example.androidmaiden.domain.service

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceSessionTest {
    @Test
    fun finalTranscriptReplacesPartialAndCommitsExactlyOnce() = runTest {
        val engine = FakeSttEngine()
        val commits = mutableListOf<String>()
        val session = VoiceSession(backgroundScope, engine, TtsCoordinator {}, commits::add)
        assertEquals(VoiceState.Idle, session.state.value)
        session.start(SttAudioSource.MicrophoneStream, SttOptions("zh-CN"))
        runCurrent()
        assertIs<VoiceState.Listening>(session.state.value)
        assertEquals("zh-CN", engine.options?.languageTag)
        engine.emit(SttEvent.Partial(Transcript("你好", 40)))
        engine.emit(SttEvent.Partial(Transcript("你好世界", 80)))
        engine.emit(SttEvent.Audio(WaveformFrame(0.7f, elapsedMillis = 80)))
        runCurrent()
        assertEquals("你好世界", assertIs<VoiceState.Listening>(session.state.value).partial?.text)
        assertEquals(0.7f, session.waveform.value.level)
        session.finish()
        assertTrue(engine.finish?.isCompleted == true)
        assertIs<VoiceState.Transcribing>(session.state.value)
        engine.emit(SttEvent.Final(Transcript("你好，世界。", 100)))
        engine.emit(SttEvent.Final(Transcript("Duplicate", 102)))
        runCurrent()
        assertEquals(VoiceState.Idle, session.state.value)
        assertEquals(listOf("你好，世界。"), commits)
        assertFalse(engine.capturing)
        assertEquals(0f, session.waveform.value.level)
    }

    @Test
    fun waitsForTtsAndReleasesMicrophoneBeforeStartingPlayback() = runTest {
        val engine = FakeSttEngine()
        val ttsStopped = CompletableDeferred<Unit>()
        val commits = mutableListOf<String>()
        val session = VoiceSession(backgroundScope, engine, TtsCoordinator { ttsStopped.await() }, commits::add)
        session.playbackChanged(playing = true, paused = false)
        assertEquals(VoiceState.Speaking, session.state.value)
        session.playbackChanged(playing = false, paused = true)
        assertEquals(VoiceState.Paused, session.state.value)
        session.start(SttAudioSource.MicrophoneStream)
        runCurrent()
        assertIs<VoiceState.Initializing>(session.state.value)
        assertFalse(engine.capturing)
        ttsStopped.complete(Unit)
        runCurrent()
        assertTrue(engine.capturing)
        engine.emit(SttEvent.Partial(Transcript("Keep these words", 40)))
        runCurrent()
        session.yieldToPlayback()
        assertFalse(engine.capturing)
        assertEquals(VoiceState.Interrupted(draftPreserved = true), session.state.value)
        assertEquals(listOf("Keep these words"), commits)
        session.playbackChanged(playing = true, paused = false)
        assertEquals(VoiceState.Speaking, session.state.value)
        session.playbackChanged(playing = false, paused = false)
        assertEquals(VoiceState.Idle, session.state.value)
    }

    @Test
    fun retainsTextOnFailureButDiscardDropsTheNextPartial() = runTest {
        val engine = FakeSttEngine()
        val commits = mutableListOf<String>()
        val session = VoiceSession(backgroundScope, engine, TtsCoordinator {}, commits::add)
        session.start(SttAudioSource.AudioFileStream("test.wav"))
        runCurrent()
        engine.emit(SttEvent.Partial(Transcript("Recover me", 50)))
        engine.emit(SttEvent.Failed(SttProblem.TIMEOUT))
        runCurrent()
        assertEquals(VoiceState.Error(SttProblem.TIMEOUT, recoverable = true, draftPreserved = true), session.state.value)
        session.start(SttAudioSource.MicrophoneStream)
        runCurrent()
        engine.emit(SttEvent.Partial(Transcript("Drop me", 30)))
        runCurrent()
        session.discard()
        runCurrent()
        assertEquals(VoiceState.Idle, session.state.value)
        assertEquals(listOf("Recover me"), commits)
        assertFalse(engine.capturing)
    }

    @Test
    fun rapidRestartNeverOverlapsThePreviousRecognizer() = runTest {
        val engine = FakeSttEngine()
        val session = VoiceSession(backgroundScope, engine, TtsCoordinator {}, {})
        repeat(10) {
            session.start(SttAudioSource.MicrophoneStream)
            runCurrent()
            assertTrue(engine.capturing)
            session.discard()
        }
        session.start(SttAudioSource.MicrophoneStream)
        runCurrent()
        assertIs<VoiceState.Listening>(session.state.value)
        session.yieldToPlayback()
        assertFalse(engine.capturing)
    }

    private class FakeSttEngine : SttEngine {
        var capturing = false
        var finish: Deferred<Unit>? = null
        var options: SttOptions? = null
        private lateinit var events: Channel<SttEvent>
        fun emit(event: SttEvent) = check(events.trySend(event).isSuccess)
        override fun supports(source: SttAudioSource) = true
        override fun recognize(source: SttAudioSource, options: SttOptions, finish: Deferred<Unit>) = flow {
            val input = Channel<SttEvent>(Channel.UNLIMITED)
            events = input
            check(!capturing)
            capturing = true
            this@FakeSttEngine.finish = finish
            this@FakeSttEngine.options = options
            try {
                emit(SttEvent.Ready)
                for (event in input) emit(event)
            } finally {
                capturing = false
                input.cancel()
            }
        }
    }
}
