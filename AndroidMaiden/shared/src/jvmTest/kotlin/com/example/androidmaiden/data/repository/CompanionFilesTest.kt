package com.example.androidmaiden.data.repository

import kotlinx.coroutines.runBlocking
import kotlin.io.path.createTempDirectory
import kotlin.test.*
import okio.Path.Companion.toPath

class CompanionFilesTest {
    @Test
    fun privateLrcAndEditionCommitTogetherAndRejectStaleResults() = runBlocking {
        val folder = createTempDirectory().toFile()
        try {
            val files = CompanionFiles(folder.path.toPath())
            val key = trackKey("track")
            val lrc = "[00:12.400]One"
            val edition = LyricEdition("AI", lrc, matchedLines = 1)
            files.saveAlignment(key, LyricShelf(), edition, lrc)
            assertEquals(lrc, folder.listFiles()!!.single { it.extension == "lrc" }.readText())
            val reopened = CompanionFiles(folder.path.toPath())
            assertEquals(edition.id, reopened.lyrics(key).choice)
            assertFails { files.saveAlignment(key, LyricShelf(), edition.copy(id = "new"), lrc) }
            assertEquals(1, folder.listFiles()!!.count { it.extension == "lrc" })
            assertEquals(listOf(edition), reopened.lyrics(key).editions)
        } finally {
            folder.deleteRecursively()
        }
        Unit
    }

    @Test
    fun reloadRestoresTrackBoundEditionsSelectionAndInterruptedExchange() = runBlocking {
        val folder = createTempDirectory().toFile()
        try {
            val root = folder.path.toPath()
            val files = CompanionFiles(root)
            val song = trackKey("track-1")
            val original = LyricEdition("Original", "[00:00.450]One")
            val translated = LyricEdition("FR", original.original, "Un")
            files.select(song, original.id, original)
            files.select(song, translated.id, translated)
            files.select(song, original.id)
            val first = AssistantExchange("Music", "a", "Translate", track = song)
            files.save(first)
            files.save(first.copy(complete = true, edition = translated))
            val second = AssistantExchange("Files", "b", "Explain")
            files.save(second)
            val fresh = CompanionFiles(root)
            assertEquals(original.id, fresh.lyrics(song).choice)
            assertEquals(2, fresh.lyrics(song).editions.size)
            assertEquals(LyricShelf(), fresh.lyrics(trackKey("other")))
            assertEquals(translated, fresh.history().first().edition)
            assertEquals(second, fresh.history().last())
            assertFails { fresh.select("../invalid", null) }
        } finally {
            folder.deleteRecursively()
        }
        Unit
    }
}
