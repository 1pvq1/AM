package com.example.androidmaiden.platform

import com.example.androidmaiden.data.repository.AttachmentStore
import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.runBlocking
import kotlin.io.path.createTempDirectory
import kotlin.test.*
import okio.Buffer

class AttachmentStoreTest {
    @Test
    fun sentAudioReopensByManagedKeyAndMissingMediaFailsSafely() = runBlocking {
        val folder = createTempDirectory("reopen-audio").toFile()
        try {
            val frames = MicFrames(true)
            val raw = java.util.Base64.getEncoder().encodeToString(ByteArray(1024))
            decodeDesktopSpeechEvent("""{"type":"pcm","version":1,"pcm":"$raw","elapsedMillis":32}""", frames)
            val store = AttachmentStore(folder.path, DesktopAttachmentProcessor())
            val item = store.import(assertIs<SttEvent.Recorded>(frames.recording()).input)
            val reopened = AttachmentStore(folder.path, DesktopAttachmentProcessor())
            val track = reopened.playback(item)
            assertEquals("chat:" + item.key, track.identity)
            assertEquals(item.name, track.name)
            assertEquals(item.size, track.sizeBytes)
            assertEquals(folder.resolve(item.key).path, track.path)
            assertFails { reopened.playback(item.copy(key = "../other")) }
            reopened.collectOrphans(emptySet())
            assertFails { reopened.playback(item) }
            Unit
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun preservesValidFilesRejectsInvalidInputAndCleansUnusedCopies() = runBlocking {
        val folder = createTempDirectory("chat-files").toFile()
        try {
            val store = AttachmentStore(folder.path, DesktopAttachmentProcessor())
            fun input(name: String, text: String) = AttachmentInput(name, AttachmentSource.DROP) { Buffer().writeUtf8(text) }
            val original = store.import(input("note.md", "Hello"))
            val duplicate = store.import(input("note.md", "Hello"))
            assertTrue(store.sameContents(original, duplicate))
            assertEquals("Hello", (store.prepare(original).part as ChatContentPart.Text).value)
            assertFails { store.import(input("invalid.jpg", "Hello")) }
            assertFails { store.import(input("huge.txt", "a".repeat(2 * 1024 * 1024 + 1))) }
            assertFails { store.import(input("empty.txt", "")) }
            assertEquals(2, folder.listFiles()!!.size)
            store.collectOrphans(setOf(original.key))
            assertTrue(folder.resolve(original.key).exists())
            assertFails { store.prepare(duplicate) }
            Unit
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun microphoneFramesProduceBandsAndAPlayableWaveHeader() {
        val frames = MicFrames(true)
        val raw = java.util.Base64.getEncoder().encodeToString(ByteArray(1024) { (it % 127).toByte() })
        val level = decodeDesktopSpeechEvent("""{"type":"pcm","version":1,"pcm":"$raw","elapsedMillis":32}""", frames)
        assertTrue(assertIs<SttEvent.Audio>(level).frame.bands.any { it > 0f })
        val saved = assertIs<SttEvent.Recorded>(frames.recording())
        val data = saved.input.open() as Buffer
        assertEquals("RIFF", data.readUtf8(4))
        assertEquals(1060, data.readIntLe())
    }
}
