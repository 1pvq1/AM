package com.example.androidmaiden.domain.service

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

sealed interface VoiceState {
    data object Idle : VoiceState
    data class Initializing(val source: SttAudioSource) : VoiceState
    data class Listening(val source: SttAudioSource, val partial: Transcript? = null) : VoiceState
    data class Transcribing(val partial: Transcript?) : VoiceState
    data object Speaking : VoiceState
    data object Paused : VoiceState
    data class Interrupted(val draftPreserved: Boolean) : VoiceState
    data class Error(val problem: SttProblem, val recoverable: Boolean, val draftPreserved: Boolean = false) : VoiceState
}

val VoiceState.isCapturing: Boolean
    get() = this is VoiceState.Initializing || this is VoiceState.Listening || this is VoiceState.Transcribing

/** Serializes audio ownership and delivers exactly one draft insertion per recognition request. */
class VoiceSession(
    private val scope: CoroutineScope,
    private val engine: SttEngine?,
    private val tts: TtsCoordinator,
    private val commit: (String) -> Unit,
    private val attach: (AttachmentInput) -> Unit = {}
) {
    private val _state = MutableStateFlow<VoiceState>(VoiceState.Idle)
    val state = _state.asStateFlow()
    private val _waveform = MutableStateFlow(WaveformFrame(0f))
    val waveform = _waveform.asStateFlow()
    private val _recording = MutableStateFlow(false)
    val recording = _recording.asStateFlow()
    val canRecord get() = engine?.canRecord == true
    private var job: Job? = null
    private var request: Request? = null

    private class Request(val source: SttAudioSource) {
        val finish = CompletableDeferred<Unit>()
        var partial: Transcript? = null
    }

    fun start(source: SttAudioSource, options: SttOptions = SttOptions()) {
        if (request != null) return
        val previous = job
        val next = Request(source)
        _recording.value = options.recording
        request = next
        _state.value = VoiceState.Initializing(source)
        job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                withContext(NonCancellable) { previous?.join() }
                ensureActive()
                tts.stopAndAwait()
                if (engine == null || !engine.supports(source)) {
                    fail(next, SttProblem.UNAVAILABLE)
                    return@launch
                }
                engine.recognize(source, options, next.finish).takeWhile { event ->
                    if (request === next) handle(next, event)
                    request === next
                }.collect()
                if (request === next) fail(next, SttProblem.RECOGNITION)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (request === next) fail(next, SttProblem.RECOGNITION)
            }
        }
    }

    fun finish() {
        val current = request ?: return
        _state.value = VoiceState.Transcribing(current.partial)
        current.finish.complete(Unit)
    }

    fun discard() {
        stopCurrent()
        _state.value = VoiceState.Idle
    }

    fun interrupt() {
        if (request == null) return
        val retained = preservePartial()
        stopCurrent()
        _state.value = VoiceState.Interrupted(retained)
    }

    suspend fun yieldToPlayback() {
        interrupt()
        job?.join()
    }

    fun playbackChanged(playing: Boolean, paused: Boolean) {
        if (request != null) return
        _state.update { current ->
            when {
                playing -> VoiceState.Speaking
                paused -> VoiceState.Paused
                current == VoiceState.Speaking || current == VoiceState.Paused -> VoiceState.Idle
                else -> current
            }
        }
    }

    private fun handle(current: Request, event: SttEvent) {
        when (event) {
            SttEvent.Ready -> if (!current.finish.isCompleted) _state.value = VoiceState.Listening(current.source)
            SttEvent.Finalizing -> _state.value = VoiceState.Transcribing(current.partial)
            is SttEvent.Audio -> {
                val frame = event.frame
                val previous = _waveform.value
                if (frame.bands.isEmpty()) {
                    _waveform.value = frame.copy(level = maxOf(frame.level, previous.level * 0.78f))
                } else {
                    _waveform.value = frame
                }
            }
            is SttEvent.Partial -> {
                current.partial = event.transcript
                _state.value = if (_state.value is VoiceState.Transcribing) VoiceState.Transcribing(current.partial)
                    else VoiceState.Listening(current.source, current.partial)
            }
            is SttEvent.Recorded -> {
                request = null
                _waveform.value = WaveformFrame(0f)
                _state.value = VoiceState.Idle
                attach(event.input)
            }
            is SttEvent.Final -> {
                if (event.transcript.text.isBlank()) {
                    fail(current, SttProblem.NO_SPEECH)
                } else {
                    commit(event.transcript.text.trim())
                    request = null
                    _waveform.value = WaveformFrame(0f)
                    _state.value = VoiceState.Idle
                }
            }
            is SttEvent.Failed -> fail(current, event.problem)
        }
    }

    private fun fail(current: Request, problem: SttProblem) {
        val retained = preservePartial()
        request = null
        _waveform.value = WaveformFrame(0f)
        _state.value = VoiceState.Error(problem, problem != SttProblem.UNAVAILABLE, retained)
        current.finish.complete(Unit)
    }

    private fun preservePartial(): Boolean {
        val text = request?.partial?.text?.trim()?.takeIf(String::isNotEmpty) ?: return false
        commit(text)
        return true
    }

    private fun stopCurrent() {
        request = null
        job?.cancel()
        _waveform.value = WaveformFrame(0f)
    }
}
