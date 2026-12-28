package com.example.androidmaiden.domain.service

import kotlin.math.abs

fun lyricPrompt(intent: AudioIntent, question: String): String {
    if (intent == AudioIntent.ASK) return question
    if (intent == AudioIntent.SPEECH) return "$question\nReturn only audible words as prose, without timestamps or commentary. For silence return [silence]."
    val format = when (intent) {
        AudioIntent.LYRICS -> "Treat this as singing."
        else -> "Distinguish singing from speech by listening. For speech use ordinary prose."
    }
    return """$question
$format Return only words audible in this clip. Never complete missing words from memory.
For singing begin with [song] then one sung phrase per line. Put a blank line between stanzas.
Keep audible repeats only. Prefix a line with [mm:ss.SSS] relative to this clip only if its onset is clear.
For silence, instrumental or unintelligible audio return [silence]. No commentary."""
}

fun lrcTime(ms: Long): String = (ms / 60000).toString().padStart(2, '0') + ":" +
    (ms / 1000 % 60).toString().padStart(2, '0') + "." + (ms % 1000).toString().padStart(3, '0')

private val cue = Regex("""^\[(\d{1,4}):([0-5]\d)(?:[.:](\d{1,3}))?]\s*""")
private val song = Regex("""^\s*(?:\[song]|\x60{3}(?:lyrics|lrc))\s*""", RegexOption.IGNORE_CASE)

internal class LyricTranscript(
    private val intent: AudioIntent,
    private val matchSource: Boolean = false
) {
    var singing = intent == AudioIntent.LYRICS
        private set
    private var lastTime = -1L
    private var lastPhrase = ""

    fun consume(raw: String, window: AudioWindow, previous: String): String {
        val text = raw.trim().removeSuffix("```").trim()
        if (intent != AudioIntent.SPEECH && song.containsMatchIn(text)) singing = true
        val body = text.replaceFirst(song, "")
        if (body.equals("[silence]", true)) return ""
        if (!singing) return trimAudioOverlap(previous, body)
        val rows = mutableListOf<Pair<Long?, String>>()
        for (line in body.lines()) {
            val mark = cue.find(line.trim())
            val phrase = line.trim().replaceFirst(cue, "")
            if (phrase.isEmpty() && rows.isEmpty()) continue
            val offset = mark?.destructured?.let { (m, s, f) ->
                m.toLong() * 60000 + s.toLong() * 1000 + f.padEnd(3, '0').toLong()
            }
            val time = offset?.let { window.onset(it, matchSource) }
            if (rows.isEmpty() && time != null && time <= lastTime + 350 && phrase == lastPhrase) continue
            rows += time to phrase
        }
        if (rows.isEmpty()) return ""
        lastPhrase = rows.last().second
        // Keep verified cues, including those in partly aligned windows. A run of
        // uncertain words stays grouped at the recording window, never interpolated.
        var inWindow = false
        return buildList {
            for ((ms, words) in rows) {
                if (words.isEmpty()) {
                    add("")
                } else if (ms != null && ms > lastTime) {
                    lastTime = ms
                    inWindow = false
                    add("[${lrcTime(ms)}]$words")
                } else {
                    if (!inWindow && lastTime < window.startMillis) add("[window:${lrcTime(window.startMillis)}]")
                    inWindow = true
                    add(words)
                }
            }
        }.joinToString("\n")
    }
}

// Refine a proposed vocal start against nearby PCM16 energy rises. A steady bed,
// missing PCM, or an out-of-range proposal provides no line timing evidence.
private fun AudioWindow.onset(ms: Long, matchSource: Boolean): Long? {
    if (ms !in 0 until endMillis - startMillis || wave.size < 44 + 640) return null
    fun energy(frame: Int): Long {
        var sum = 0L
        val start = 44 + frame * 640
        for (i in start until start + 640 step 2) {
            sum += abs((wave[i].toInt() and 255) or (wave[i + 1].toInt() shl 8))
        }
        return sum / 320
    }
    val center = (ms / 20).toInt()
    val range = maxOf(1, center - 10)..minOf((wave.size - 44) / 640 - 2, center + 10)
    val frame = range.filter {
        val before = energy(it - 1)
        val after = minOf(energy(it), energy(it + 1))
        after > 250 && after > before * 2
    }.minByOrNull { abs(it - center) }
    if (frame != null) return (startMillis + frame * 20L).takeIf { it < endMillis }
    if (!matchSource) return null
    // Backing instruments can mask a sharp attack. Only for alignment against known
    // words, allow a sustained rise across 60 ms on either side of the proposed cue.
    val sustained = (maxOf(3, center - 15)..minOf((wave.size - 44) / 640 - 3, center + 15))
        .filter { candidate ->
            val before = (1..3).sumOf { energy(candidate - it) } / 3
            val after = (0..2).minOf { energy(candidate + it) }
            after > 250 && after > before * 1.25
        }.minByOrNull { abs(it - center) } ?: return null
    return (startMillis + sustained * 20L).takeIf { it < endMillis }
}
