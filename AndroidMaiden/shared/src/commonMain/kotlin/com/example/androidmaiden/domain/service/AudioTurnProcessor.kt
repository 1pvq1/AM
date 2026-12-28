package com.example.androidmaiden.domain.service

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.time.TimeSource

enum class AudioIntent { ASK, TRANSCRIBE, TRANSLATE, LYRICS, SPEECH }
enum class SegmentStatus { PENDING, ACTIVE, DONE, INTERRUPTED }

data class AudioSegment(
    val key: String,
    val index: Int,
    val startMillis: Long,
    val endMillis: Long,
    val status: SegmentStatus,
    val text: String = ""
)

data class AudioProcessingState(
    val intent: AudioIntent,
    val segments: List<AudioSegment>,
    val total: Int?,
    val durationMillis: Long?
) {
    val active get() = segments.lastOrNull()?.takeIf { it.status == SegmentStatus.ACTIVE }
    val completed get() = segments.count { it.status == SegmentStatus.DONE }
}

fun audioWindowCount(duration: Long): Int =
    1 + ((duration - 20_000).coerceAtLeast(0) + 18_999).div(19_000).toInt()

/** Only the final answer enters the public text stream. Windows never become chat turns. */
class AudioTurnProcessor(private val service: LlmService, private val matchSource: Boolean = false) {
    fun stream(
        request: LlmTurnRequest,
        key: String,
        duration: Long?,
        windows: Flow<AudioWindow>,
        intent: AudioIntent,
        save: suspend (AudioSegment) -> Unit,
        audioIndex: Int = request.parts.size,
        update: (AudioProcessingState) -> Unit
    ): Flow<LlmTurnEvent> = flow {
        require(request.parts.none { it is ChatContentPart.Audio })
        val total = duration?.let(::audioWindowCount)
        val done = mutableListOf<AudioSegment>()
        val lyrics = LyricTranscript(intent, matchSource)
        val findings = StringBuilder()
        val answer = StringBuilder()
        val question = request.prompt.ifBlank { "Describe this recording." }
        val analyze = intent == AudioIntent.ASK && total != 1
        val budget = service.audioEvidenceBudget(request)
        var terminal: LlmTurnEvent.Finished? = null
        fun display(active: AudioSegment? = null) {
            update(AudioProcessingState(intent, if (active == null) done.toList() else done + active, total, duration))
        }
        suspend fun collectText(turn: LlmTurnRequest, delta: (String) -> Unit): LlmTurnEvent.Finished {
            var end: LlmTurnEvent.Finished? = null
            service.streamTurn(turn).collect { event ->
                currentCoroutineContext().ensureActive()
                check(end == null) { "Unexpected output after completion." }
                when (event) {
                    is LlmTurnEvent.Failed -> error(event.message)
                    is LlmTurnEvent.Finished -> end = event
                    is LlmTurnEvent.TextDelta -> delta(event.text)
                    is LlmTurnEvent.Progress -> emit(event)
                    is LlmTurnEvent.ToolFinished -> error("Unexpected tool in audio processing.")
                }
            }
            return checkNotNull(end) { "Audio processing ended early." }
        }
        // Compact accumulated evidence incrementally instead of replaying every window into the context.
        suspend fun compact() {
            val summary = StringBuilder()
            collectText(request.copy(
                prompt = "Condense these recording observations into at most 180 words relevant to: $question\n$findings",
                history = emptyList(), parts = emptyList(), tools = null
            )) { summary.append(it) }
            check(summary.isNotBlank()) { "No audio summary returned." }
            findings.clear().appendLine(summary.toString().take(budget / 2).trimEnd { it.isHighSurrogate() })
        }
        windows.collect { window ->
            val segment = AudioSegment(key, done.size, window.startMillis, window.endMillis, SegmentStatus.ACTIVE)
            val text = StringBuilder()
            var last = TimeSource.Monotonic.markNow()
            terminal = null
            display(segment)
            val prompt = when {
                analyze -> "Analyze only this part of the recording for this question: $question\n" +
                    "Give concise observations, including non-speech sounds when relevant. Do not infer missing parts."
                intent == AudioIntent.ASK -> request.prompt
                else -> lyricPrompt(intent, question)
            }
            val turn = request.copy(
                prompt = prompt, tools = null,
                history = if (analyze || intent != AudioIntent.ASK) emptyList() else request.history,
                parts = request.parts.toMutableList().apply { add(audioIndex, ChatContentPart.Audio(window.wave)) }
            )
            try {
                terminal = collectText(turn) { chunk ->
                    val first = text.isEmpty()
                    text.append(chunk)
                    if (first || last.elapsedNow().inWholeMilliseconds >= 50) {
                        display(segment.copy(text = text.toString()))
                        last = TimeSource.Monotonic.markNow()
                    }
                }
                check(text.isNotBlank()) { "The model returned an empty audio segment." }
            } finally {
                if (terminal == null && text.isNotBlank()) {
                    val partial = segment.copy(text = text.toString(), status = SegmentStatus.INTERRUPTED)
                    withContext(NonCancellable) { save(partial) }
                    display(partial)
                }
            }
            val clean = when {
                intent == AudioIntent.ASK -> text.toString().trim()
                text.toString().trim().equals("[silence]", true) -> ""
                else -> lyrics.consume(text.toString(), window, answer.takeLast(120).toString())
            }
            val result = segment.copy(text = clean, status = SegmentStatus.DONE)
            withContext(NonCancellable) { save(result) }
            done += result
            display()
            if (analyze) {
                val evidence = "[${window.startMillis / 1000}s] $clean"
                for (piece in evidence.chunked(budget / 2 - 2)) {
                    if (findings.length + piece.length + 1 > budget) compact()
                    findings.appendLine(piece)
                }
            } else if (clean.isNotBlank()) {
                if (answer.isNotEmpty()) answer.append(if (lyrics.singing) "\n\n" else "\n")
                answer.append(clean)
            }
        }
        check(done.isNotEmpty() && (total == null || total == done.size)) { "Incomplete audio recording." }
        emit(LlmTurnEvent.Progress(InferencePhase.ASSEMBLING))
        if (analyze) {
            emitAll(service.streamTurn(request.copy(
                prompt = "Answer the question using these time-ordered audio observations. " +
                    "Avoid duplicating overlapping evidence.\n$findings\nQuestion: $question",
                tools = null
            )))
        } else {
            check(answer.isNotBlank()) { "No recognizable speech." }
            emit(LlmTurnEvent.TextDelta(if (lyrics.singing) "```lyrics\n$answer\n```" else answer.toString()))
            emit(checkNotNull(terminal))
        }
    }
}

fun trimAudioOverlap(previous: String, next: String): String {
    val text = next.trim()
    val tail = previous.trimEnd().takeLast(120)
    for (length in minOf(text.length, tail.length) downTo 3) {
        val prefix = text.take(length)
        if (tail.endsWith(prefix, ignoreCase = true) &&
            (text.getOrNull(length)?.isLetterOrDigit() != true || prefix.last().code > 255) &&
            (tail.getOrNull(tail.length - length - 1)?.isLetterOrDigit() != true || prefix.first().code > 255)) {
            return text.drop(length).trimStart()
        }
    }
    return text
}
