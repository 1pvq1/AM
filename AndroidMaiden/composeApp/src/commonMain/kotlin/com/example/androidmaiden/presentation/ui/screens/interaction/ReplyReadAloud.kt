package com.example.androidmaiden.presentation.ui.screens.interaction

import com.example.androidmaiden.domain.service.SpeechEngine
import com.example.androidmaiden.domain.service.SpeechSession
import com.example.androidmaiden.presentation.ui.markdown.SpokenSentence
import com.example.androidmaiden.presentation.ui.markdown.prepareSpokenSentences
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal data class SpokenReply(val sessionId: String, val messageId: Long)
internal enum class SpeechPhase { PLAYING, PAUSED }
internal enum class SpeechError { UNAVAILABLE, EMPTY_REPLY, PLAYBACK }
internal data class ReadingReply(
    val reply: SpokenReply,
    val phase: SpeechPhase = SpeechPhase.PLAYING,
    val sentence: SpokenSentence? = null,
    val follow: Boolean = true
)

/** Owns speech and its cursor independently of recycled transcript rows. */
internal class ReplyReadAloud(
    private val scope: CoroutineScope,
    private val engine: SpeechEngine?,
    private val worker: CoroutineDispatcher = Dispatchers.Default
) {
    private val _state = MutableStateFlow<ReadingReply?>(null)
    val state = _state.asStateFlow()
    private val _error = MutableStateFlow<SpeechError?>(null)
    val error = _error.asStateFlow()
    private var job: Job? = null
    private var session: SpeechSession? = null
    private var request: Request? = null
    private var generation = 0L

    private class Request(val target: SpokenReply, val text: String, val rich: Boolean, val engineId: String) {
        var sentences: List<SpokenSentence>? = null
        var cursor = 0
    }

    fun toggle(target: SpokenReply, text: String, rich: Boolean, engineId: String) {
        if (_state.value?.reply == target) {
            toggleCurrent()
            return
        }
        stop()
        _error.value = null
        val next = Request(target, text, rich, engineId)
        request = next
        _state.value = ReadingReply(target)
        play(next)
    }

    fun toggleCurrent() {
        val state = _state.value ?: return
        val active = request ?: return
        if (state.phase == SpeechPhase.PLAYING) {
            _state.value = state.copy(phase = SpeechPhase.PAUSED)
            if (session?.pause() != true) {
                generation++
                job?.cancel()
            }
        } else {
            _state.value = state.copy(phase = SpeechPhase.PLAYING)
            if (job?.isActive != true || session?.resume() != true) {
                generation++
                job?.cancel()
                play(active)
            }
        }
    }

    fun stopFollowing() = _state.update { it?.copy(follow = false) }

    fun dismissError() {
        _error.value = null
    }

    fun stop() {
        generation++
        job?.cancel()
        request = null
        _error.value = null
        _state.value = null
    }

    suspend fun stopAndAwait() {
        stop()
        job?.join()
    }

    private fun play(next: Request) {
        val previous = job
        val token = ++generation
        job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            var opened: SpeechSession? = null
            try {
                withContext(NonCancellable) { previous?.join() }
                ensureActive()
                val adapter = engine
                if (adapter == null || adapter.engines().none { it.id == next.engineId }) {
                    _error.value = SpeechError.UNAVAILABLE
                    return@launch
                }
                val sentences = next.sentences ?: withContext(worker) {
                    prepareSpokenSentences(next.text, next.rich)
                }.also { next.sentences = it }
                if (sentences.isEmpty()) {
                    _error.value = SpeechError.EMPTY_REPLY
                    return@launch
                }
                opened = adapter.open(next.engineId)
                session = opened
                while (next.cursor < sentences.size) {
                    val sentence = sentences[next.cursor]
                    opened.speak(sentence.text).collect {
                        if (generation == token) _state.update { it?.copy(sentence = sentence) }
                    }
                    ensureActive()
                    next.cursor++
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (generation == token) _error.value = SpeechError.PLAYBACK
            } finally {
                opened?.let { runCatching(it::close) }
                if (session === opened) session = null
                if (generation == token) {
                    request = null
                    _state.value = null
                }
            }
        }
    }
}
