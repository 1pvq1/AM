package com.example.androidmaiden.presentation.ui.screens.music.lyrics

import com.example.androidmaiden.data.repository.LyricShelf
import com.example.androidmaiden.domain.service.lrcTime
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTags

internal data class LyricLine(
    val time: Long, val text: String, val translation: String? = null,
    val stanza: Boolean = false, val window: Boolean = false,
    val words: List<WordCue> = emptyList()
) {
    private val highlight by lazy { LyricHighlight(this) }

    fun sungEnd(cursor: LyricCursor, reduced: Boolean) =
        if (reduced) text.length else highlight.end(cursor.position, cursor.fraction)
}

internal data class LyricCursor(val index: Int, val position: Long, val fraction: Double? = null)

/** A window belongs to a group of lines. Never promote its start to a line cue. */
internal class MusicLyrics(original: String?, translation: String?) {
    val lines: List<LyricLine>
    val timed: Boolean
    val synchronized: Boolean
    private val anchors: List<Int>

    init {
        val originalRows = parse(original)
        val translations = parse(translation, splitLongLines = false)
        val byTime = translations.associateBy { it.time }
        val timedTranslation = translations.firstOrNull()?.let { it.time >= 0 } == true
        lines = originalRows.mapIndexed { index, row ->
            val translated = if (timedTranslation) byTime[row.time] else translations.getOrNull(index)
            row.copy(translation = translated?.text ?: row.translation)
        }
        timed = lines.any { it.time >= 0 }
        synchronized = timed && lines.all { !it.window && it.time >= 0 }
        anchors = if (synchronized) emptyList() else lines.indices.filter { i ->
            lines[i].time >= 0 && lines.getOrNull(i - 1)?.time != lines[i].time
        }.sortedBy { lines[it].time }
    }

    private fun parse(source: String?, splitLongLines: Boolean = true): List<LyricLine> {
        if (source.isNullOrBlank()) return emptyList()
        val cues = mutableListOf<LyricLine>()
        var stanza = false
        var group = -1L
        val input = source.take(262144).removePrefix("\uFEFF")
        // A positive LRC offset advances the display relative to the audio clock.
        val advance = offset.find(input)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        for (raw in input.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) {
                stanza = cues.isNotEmpty()
                continue
            }
            if ((!line.startsWith("[window:") && metadata.matches(line)) || line.startsWith("```")) continue
            val marks = timestamp.findAll(line).toList()
            val words = line.drop((marks.lastOrNull()?.range?.last ?: -1) + 1).trim()
            if (marks.isEmpty()) {
                for ((i, phrase) in (if (splitLongLines) phrases(words) else listOf(words)).withIndex()) {
                    cues += LyricLine(group, phrase, stanza = stanza || (i > 0 && i % 4 == 0), window = group >= 0)
                    stanza = false
                }
            } else for (mark in marks) {
                val (window, minutes, seconds, fraction) = mark.destructured
                val ms = (minutes.toLong() * 60000 + seconds.toLong() * 1000 +
                    fraction.padEnd(3, '0').toLong() - advance).coerceAtLeast(0)
                group = if (window.isNotEmpty()) ms else -1L
                if (words.isNotEmpty()) {
                    val row = LyricLine(ms, words, stanza = stanza, window = group >= 0).parseWords(advance)
                    if (row.text.isNotBlank()) cues += row
                    stanza = false
                }
            }
        }
        if (cues.any { it.window || it.time < 0 }) return cues
        return cues.groupBy { it.time }.values.map { rows ->
            rows.first().copy(translation = rows.drop(1).joinToString(" · ") { it.text }.ifEmpty { null })
        }.sortedBy { it.time }
    }

    private fun phrases(line: String): List<String> {
        if (line.length < 100) return listOf(line)
        return line.split(phraseBreak).filter { it.isNotBlank() }
    }

    fun estimatesPosition(duration: Long) = !synchronized && duration > 0 && lines.size > 1

    /** Only the visual cursor is estimated. Seeking, translations and export use source cues. */
    fun indexAt(position: Long, duration: Long = 0) = cursorAt(position, duration).index

    fun cursorAt(position: Long, duration: Long): LyricCursor {
        if (synchronized) {
            val index = lines.binarySearchBy(position) { it.time }
            val i = if (index >= 0) index else -index - 2
            val start = lines.getOrNull(i)?.time ?: return LyricCursor(-1, position)
            val end = lines.getOrNull(i + 1)?.time ?: duration
            val fraction = if (end > start) (position - start).toDouble() / (end - start) else null
            return LyricCursor(i, position, fraction?.coerceIn(0.0, 1.0))
        }
        val match = anchors.binarySearchBy(position) { lines[it].time }
        val anchor = if (match >= 0) match else -match - 2
        val current = anchors.getOrNull(anchor) ?: -1
        if (!estimatesPosition(duration)) return LyricCursor(current, position)

        // Keep the intro empty before the first known cue. Interpolate only inside
        // a run of otherwise stationary lines, bounded by the next cue or track end.
        val start = current.coerceAtLeast(0)
        val next = anchors.getOrNull(anchor + 1)
        val count = (next ?: lines.size) - start
        if (count <= 0) return LyricCursor(current, position)
        val from = lines[start].time.coerceAtLeast(0)
        val until = next?.let { lines[it].time } ?: duration
        if (until <= from) return LyricCursor(current, position)
        val fraction = (position - from).toDouble() / (until - from)
        val progress = fraction.coerceIn(0.0, 1.0) * count
        val offset = progress.toInt().coerceAtMost(count - 1)
        return LyricCursor(start + offset, position, progress - offset)
    }

    fun at(position: Long, duration: Long = 0) =
        lines.getOrNull(indexAt(position, duration)) ?: lines.firstOrNull()?.takeUnless { timed }

    fun lrc(matchedOnly: Boolean = false): String {
        require(synchronized || (matchedOnly && timed))
        return lines.filter { it.time >= 0 && !it.window }.joinToString("\n") {
            val tag = "[${lrcTime(it.time)}]"
            tag + it.exportText() + (it.translation?.let { value -> "\n$tag$value" } ?: "")
        }
    }

    companion object {
        private val offset = Regex("""(?im)^\s*\[offset:\s*([+-]?\d{1,9})\s*]""")
        private val timestamp = Regex("""\[(window:)?(\d{1,4}):([0-5]\d)(?:[.:](\d{1,3}))?]""")
        private val metadata = Regex("""\[[a-zA-Z]+:.*]""")
        private val phraseBreak = Regex("""(?<=[.!?。！？,，])\s+|(?<=[。！？])""")
    }
}

internal fun MusicTags.resolve(shelf: LyricShelf): MusicTags {
    if (shelf.choice == "embedded") return this
    val selected = shelf.editions.find { it.id == shelf.choice }
        ?: if (parsedLyrics.synchronized) return this
        else shelf.editions.firstOrNull { MusicLyrics(it.original, null).synchronized }
            ?: shelf.editions.firstOrNull() ?: return this
    return copy(lyrics = selected.original, translation = selected.translation)
}

// Older transcriptions have no song marker. A repeated, substantial phrase
// suggests a refrain. This changes presentation only and remains reversible.
internal fun looksLikeRefrain(text: String): Boolean {
    if (text.length < 160) return false
    val phrases = text.take(32768).lowercase().split(Regex("""[.!?。！？,，\n]+"""))
        .map { it.trim() }.filter { it.length >= 10 }
    return phrases.groupingBy { it }.eachCount().values.any { it >= 3 }
}
