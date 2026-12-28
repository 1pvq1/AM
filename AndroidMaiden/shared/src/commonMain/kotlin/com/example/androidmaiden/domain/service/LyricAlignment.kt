package com.example.androidmaiden.domain.service

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect

/** One entry per original line. Null means there was no matching, acoustically supported cue. */
data class LyricAlignment(val times: List<Long?>) {
    val matched = times.count { it != null }
}

class LyricAligner(private val service: LlmService) {
    suspend fun align(
        lines: List<String>,
        windows: Flow<AudioWindow>,
        modelId: String,
        progress: (Int, Long) -> Unit
    ): LyricAlignment {
        require(lines.size in 1..MAX_LINES)
        val segments = mutableListOf<AudioSegment>()
        val request = LlmTurnRequest(
            "Transcribe the sung words in the original language. Include the start time of every audible line.",
            emptyList(), providerId = "on_device", modelId = modelId
        )
        AudioTurnProcessor(service, matchSource = true).stream(
            request, "alignment", null, windows, AudioIntent.LYRICS,
            save = { segment ->
                currentCoroutineContext().ensureActive()
                if (segment.status == SegmentStatus.DONE) {
                    segments += segment
                    progress(segments.size, segment.endMillis)
                }
            }
        ) {}.collect()
        return alignTranscript(lines, segments)
    }
}

private const val MAX_LINES = 2000
private val marker = Regex("""^\[(window:)?(\d+):(\d{2})\.(\d{3})]\s*""")
private data class HeardLine(val words: String, val time: Long?)

private fun normalized(text: String) = text.take(512).lowercase().filter(Char::isLetterOrDigit)

// A short phrase must match exactly. Compare longer lines by shared character pairs so
// punctuation, spaces and occasional transcription errors need no language-specific tokenizer.
private class Phrase(val words: String) {
    val pairs = words.windowed(2).toSet()
    fun score(other: Phrase): Int {
        if (words.length < 2 || other.words.length < 2) return 0
        if (words == other.words) return 100
        if (minOf(words.length, other.words.length) < 6) return 0
        val smaller = if (pairs.size <= other.pairs.size) pairs else other.pairs
        val larger = if (smaller === pairs) other.pairs else pairs
        if (smaller.size * 2 < larger.size) return 0
        val score = 200 * smaller.count { it in larger } / (pairs.size + other.pairs.size)
        return if (score >= 76) score else 0
    }
}

/** Weighted subsequence alignment keeps choruses in order. Untimed words give context only. */
internal suspend fun alignTranscript(lines: List<String>, segments: List<AudioSegment>): LyricAlignment {
    require(lines.size in 1..MAX_LINES)
    val heard = mutableListOf<HeardLine>()
    var last = -1L
    for (segment in segments) {
        if (segment.status != SegmentStatus.DONE) continue
        for (row in segment.text.lineSequence()) {
            val match = marker.find(row)
            val words = normalized(row.drop(match?.value?.length ?: 0))
            if (words.isBlank()) continue
            val time = match?.destructured?.let { (window, minutes, seconds, millis) ->
                val ms = minutes.toLong() * 60000 + seconds.toLong() * 1000 + millis.toLong()
                ms.takeIf { window.isEmpty() && it in segment.startMillis until segment.endMillis && it > last }
            }
            if (time != null) last = time
            require(heard.size < MAX_LINES)
            heard += HeardLine(words, time)
        }
    }
    val candidates = heard.map { Phrase(it.words) }
    val steps = Array(lines.size) { ByteArray(heard.size) }
    var previous = IntArray(heard.size + 1)
    for (i in lines.indices) {
        currentCoroutineContext().ensureActive()
        val source = Phrase(normalized(lines[i]))
        val scores = IntArray(previous.size)
        for (j in heard.indices) {
            val skip = maxOf(previous[j + 1], scores[j])
            val score = source.score(candidates[j])
            val paired = previous[j] + score + if (heard[j].time != null) 10 else 0
            if (score > 0 && paired > skip) {
                scores[j + 1] = paired
                steps[i][j] = 1
            } else {
                scores[j + 1] = skip
                if (skip == scores[j]) steps[i][j] = 2
            }
        }
        previous = scores
    }
    val times = MutableList<Long?>(lines.size) { null }
    var i = lines.lastIndex
    var j = heard.lastIndex
    while (i >= 0 && j >= 0) {
        when (steps[i][j].toInt()) {
            1 -> times[i--] = heard[j--].time
            2 -> j--
            else -> i--
        }
    }
    return LyricAlignment(times)
}
