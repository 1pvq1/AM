package com.example.androidmaiden.presentation.ui.screens.music

import kotlin.test.*
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.data.repository.*
import com.example.androidmaiden.presentation.ui.assistant.*
import com.example.androidmaiden.presentation.ui.screens.music.components.PlatterSpeed
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.LyricLine
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.MusicLyrics
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.alignedEdition
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.looksLikeRefrain
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.resolve
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTags

class MusicLyricsTest {
    @Test
    fun enhancedWordsFollowOffsetsAndBackwardSeeks() {
        val lyrics =
            MusicLyrics("[offset:100]\n[00:01.00]<00:01.20>one <00:02.00>two <00:05.00>three", null)
        val row = lyrics.lines.single()
        assertEquals("one two three", row.text)
        fun end(position: Long) = row.sungEnd(lyrics.cursorAt(position, 6000), false)
        assertEquals(0, end(1099))
        assertEquals(8, end(1900))
        assertEquals(13, end(4900))
        assertEquals(4, end(1100))
        assertEquals(13, row.sungEnd(lyrics.cursorAt(1100, 6000), true))
        assertEquals(row, MusicLyrics(lyrics.lrc(), null).lines.single())
    }

    @Test
    fun estimatedWordsRespectLineAndPartialTimingWithoutChangingExports() {
        val lyrics = MusicLyrics("[00:01.00]first second\n未完成\n[00:05.00]last", null)
        fun end(position: Long): Int {
            val cursor = lyrics.cursorAt(position, 6000)
            return lyrics.lines[cursor.index].sungEnd(cursor, false)
        }
        assertEquals(6, end(1000))
        assertEquals(12, end(2000))
        assertEquals(1, end(3000))
        assertEquals(2, end(4000))
        assertEquals(4, end(5000))
        assertFalse(lyrics.lrc(matchedOnly = true).contains('<'))
    }

    @Test
    fun alignmentPreservesTheOriginalTranslationAndExportsOnlyMatchedLines() {
        val source = MusicLyrics("Line A\nLine B\nLine C", "A\nB\nC")
        val timing = com.example.androidmaiden.domain.service.LyricAlignment(listOf(1250, null, 8200))
        val edition = source.alignedEdition("Local", timing)
        val parsed = MusicLyrics(edition.original, edition.translation)
        assertEquals(source.lines.map { it.text }, parsed.lines.map { it.text })
        assertEquals("B", parsed.lines[1].translation)
        assertEquals(2, edition.matchedLines)
        assertFails { parsed.lrc() }
        val exported = MusicLyrics(parsed.lrc(matchedOnly = true), null)
        assertEquals(listOf(1250L, 8200L), exported.lines.map { it.time })
        assertEquals(listOf("A", "C"), exported.lines.map { it.translation })
    }

    @Test
    fun untimedScrollUsesPlaybackProgressWithoutInventingCues() {
        val lyrics = MusicLyrics("First\nSecond\nThird\nLast", "A\nB\nC\nD")
        assertEquals(-1, lyrics.indexAt(40_000))
        assertEquals(0, lyrics.indexAt(0, 40_000))
        assertEquals(2, lyrics.indexAt(20_000, 40_000))
        assertEquals("C", lyrics.at(20_000, 40_000)?.translation)
        assertEquals(3, lyrics.indexAt(40_000, 40_000))
        assertEquals(1, lyrics.indexAt(10_000, 40_000))
        assertTrue(lyrics.lines.all { it.time == -1L })
        assertFails { lyrics.lrc() }
        assertEquals(-1, MusicLyrics(null, null).indexAt(20_000, 40_000))
    }

    @Test
    fun exactCuesBoundEstimatedScrollingAndRespectLrcOffsets() {
        val lyrics = MusicLyrics("[window:00:02]\nFirst\nSecond\n[00:12]Third\nLast", null)
        assertEquals(-1, lyrics.indexAt(1999, 20_000))
        assertEquals(0, lyrics.indexAt(2000, 20_000))
        assertEquals(1, lyrics.indexAt(7000, 20_000))
        assertEquals(2, lyrics.indexAt(12_000, 20_000))
        assertEquals(3, lyrics.indexAt(16_000, 20_000))
        val exact = MusicLyrics("\uFEFF[offset:+350]\n[00:01]First\n[00:05]Second", null)
        assertFalse(exact.estimatesPosition(10_000))
        assertEquals(-1, exact.indexAt(649, 10_000))
        assertEquals(0, exact.indexAt(650, 10_000))
        assertEquals(1, exact.indexAt(4650, 10_000))
        assertEquals(1200L, MusicLyrics("[00:01]First\n[offset:-200]", null).lines.single().time)
    }

    @Test
    fun partialTimingNeverExportsWindowStartsAsLineTimes() {
        val lyrics = MusicLyrics("[window:00:01.000]\nOne\nTwo\n\n[window:00:20.000]\nOne", null)
        assertTrue(lyrics.timed)
        assertFalse(lyrics.synchronized)
        assertEquals(0, lyrics.indexAt(1700))
        assertEquals(2, lyrics.indexAt(21000))
        assertFails { lyrics.lrc() }
        assertEquals(3, lyrics.lines.size)
    }

    @Test
    fun preferenceOverridesAutomaticSynchronizedSourceAndRoundTripsTranslation() {
        val source = MusicTags(lyrics = "[00:01]One\n[00:02]Two")
        val edition = LyricEdition("FR", "[00:02.150]Two", "Deux")
        val shelf = LyricShelf(listOf(edition))
        assertEquals(source, source.resolve(shelf))
        val chosen = source.resolve(shelf.copy(choice = edition.id)).parsedLyrics
        assertEquals(chosen.lines, MusicLyrics(chosen.lrc(), null).lines)
        assertEquals("Deux", chosen.at(2150)?.translation)
        assertEquals(listOf("A", "B"), translationRows("1. A\n2. B", 2))
        assertNull(translationRows("2. B\n1. A", 2))
    }

    @Test
    fun assistantContextOnlyIncludesCompletedPairs() {
        val messages = listOf(ChatMessage("Unfinished", Sender.USER),
            ChatMessage("Partial", Sender.CHARACTER, status = ReplyStatus.INTERRUPTED),
            ChatMessage("Question", Sender.USER), ChatMessage("Answer", Sender.CHARACTER))
        assertEquals(messages.takeLast(2), messages.assistantContext())
        assertEquals(12, List(10) { messages }.flatten().assistantContext().size)
    }

    @Test
    fun olderRefrainsCanBeReflowedWithoutDeletingRepeats() {
        val phrase = "A repeated test phrase. "
        val text = phrase.repeat(9)
        assertTrue(looksLikeRefrain(text))
        assertFalse(looksLikeRefrain("A short statement."))
        assertEquals(9, MusicLyrics(text, null).lines.size)
    }

    @Test
    fun timestampsPairTranslationsAndSupportBackwardSeeks() {
        val lyrics = MusicLyrics(
            "[ar:Artist]\n[00:01.05][00:11]Light\n[00:05.125]Sky",
            "[00:01.050]Lumière\n[00:05.125]Ciel"
        )
        assertNull(lyrics.at(1049))
        assertEquals(LyricLine(1050, "Light", "Lumière"), lyrics.at(1050))
        assertEquals(LyricLine(11000, "Light"), lyrics.at(15000))
        assertEquals(LyricLine(5125, "Sky", "Ciel"), lyrics.at(5130))
        assertNull(MusicLyrics(null, null).at(0))
        assertEquals(listOf("First", "Second"), MusicLyrics("First\nSecond", null).lines.map { it.text })
        assertEquals(
            LyricLine(-1, "Morning", "Matin"),
            MusicLyrics("Morning\nEvening", "Matin\nSoir").at(0))
    }

    @Test
    fun versionTuningWrapsInBothDirections() {
        assertEquals(mapOf(MusicOption.Original to listOf("v1", "v2"),
            MusicOption.Classic to listOf("v1"), MusicOption.Vinyl to listOf("v1")),
            MusicLayout.entries.groupBy({ it.option }, { it.version.name }))
        assertEquals(MusicLayout.Cover, MusicLayout.Preview.step(-1))
        assertEquals(MusicLayout.Vinyl, MusicLayout.Vinyl.step(1))
        assertEquals(MusicLayout.Preview, MusicLayout.Cover.step(1))
    }

    @Test
    fun platterMatchesTheSelectedRotationSpeed() {
        assertEquals(200f, PlatterSpeed.LP.degreesPerSecond())
        assertEquals(270f, PlatterSpeed.Single.degreesPerSecond())
    }
}
