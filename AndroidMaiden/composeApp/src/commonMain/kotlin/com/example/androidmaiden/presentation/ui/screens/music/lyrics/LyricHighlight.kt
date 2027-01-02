package com.example.androidmaiden.presentation.ui.screens.music.lyrics

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import com.example.androidmaiden.domain.service.lrcTime
import kotlin.collections.zipWithNext

internal data class WordCue(val time: Long, val offset: Int)

private val inlineTime = Regex("""<(\d{1,4}):([0-5]\d)(?:[.:](\d{1,3}))?>""")
private val unit = Regex("""[\u3041-\u30ff\u3400-\u9fff\uac00-\ud7af]\p{M}*|[^\s\u3041-\u30ff\u3400-\u9fff\uac00-\ud7af]+""")

internal fun LyricLine.parseWords(advance: Long): LyricLine {
    if ('<' !in text) return this
    val plain = StringBuilder()
    val cues = mutableListOf<WordCue>()
    var start = 0
    for (mark in inlineTime.findAll(text)) {
        plain.append(text, start, mark.range.first)
        val (minutes, seconds, fraction) = mark.destructured
        val ms = minutes.toLong() * 60000 + seconds.toLong() * 1000 + fraction.padEnd(3, '0').toLong() - advance
        cues += WordCue(ms.coerceAtLeast(0), plain.length)
        start = mark.range.last + 1
    }
    if (cues.isEmpty()) return this
    plain.append(text, start, text.length)
    return copy(text = plain.toString(), words = cues)
}

internal fun LyricLine.exportText() = buildString {
    var start = 0
    for (cue in words) {
        append(text, start, cue.offset)
        append("<${lrcTime(cue.time)}>")
        start = cue.offset
    }
    append(text, start, text.length)
}

// Only explicit enhanced LRC markers are evidence of individual word times.
internal class LyricHighlight(line: LyricLine) {
    private val text = line.text
    private val cues = line.words.takeIf { marks ->
        marks.isNotEmpty() && marks.zipWithNext().all { (a, b) -> a.time <= b.time }
    }
    private val starts = if (cues == null) unit.findAll(text).map { it.range.first }.toList() else emptyList()

    fun end(position: Long, fraction: Double?): Int {
        if (cues != null) {
            val next = cues.firstOrNull { it.time > position }
            return next?.offset ?: text.length
        }
        if (fraction == null) return text.length
        return starts.getOrNull((fraction * starts.size).toInt() + 1) ?: text.length
    }
}

internal fun LyricLine.highlighted(end: Int, color: Color) = buildAnnotatedString {
    append(text)
    if (end > 0) addStyle(SpanStyle(color = color), 0, end)
}
