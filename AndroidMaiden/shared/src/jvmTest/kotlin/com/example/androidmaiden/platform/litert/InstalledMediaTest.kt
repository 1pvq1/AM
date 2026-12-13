package com.example.androidmaiden.platform.litert

import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.data.local.AttachmentMember
import com.example.androidmaiden.platform.DesktopAttachmentProcessor
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.test.*
import kotlin.time.TimeSource

class InstalledMediaTest {
    @Test
    fun verifiesVisualDetailAndAudioWithLocalModel() = runBlocking {
        val location = System.getenv("MAIDEN_MEDIA_MODEL") ?: return@runBlocking
        val samples = File("../../Private/samples")
        val processor = DesktopAttachmentProcessor()
        val file = samples.resolve("Evangelion.png")
        val item = AttachmentMember(0, 0, "fixture", file.name, "image/png", file.length(), "PICKER")
        val clock = TimeSource.Monotonic.markNow()
        val image = processor.prepare(item, file.absolutePath)
        println("Image ${image.details} prepared in ${clock.elapsedNow()}")
        val picture = requireNotNull(image.part)
        val song = samples.resolve("10 Listening to the Angels.mp3")
        val recording = processor.prepare(item.copy(name = song.name, mime = "audio/mpeg", size = song.length()), song.absolutePath)
        val overview = assertNotNull(recording.waveform)
        assertTrue(overview.bands.any { it > 0f })
        assertNull(recording.part)
        var count = 0
        var firstAudio: AudioWindow? = null
        var last: AudioWindow? = null
        processor.windows(song.absolutePath).collect { window ->
            if (firstAudio == null) firstAudio = window
            assertTrue(window.endMillis - window.startMillis in 1..20_000)
            last?.let { prior ->
                assertEquals(prior.endMillis - 1000, window.startMillis)
                assertContentEquals(prior.wave.takeLast(32000), window.wave.drop(44).take(32000))
            }
            last = window
            count++
        }
        assertEquals(overview.elapsedMillis, last?.endMillis)
        println("Audio ${overview.elapsedMillis}ms across $count windows with verified PCM overlap")
        val audio = assertNotNull(firstAudio)
        val model = DesktopModelScanner().parseModelFromUri(location).getOrThrow()
        val engine = DesktopInferenceEngine(
            profileFor = { LocalRequestProfile(LocalModelProfile(replyTokens = 80)) },
            openRuntime = LiteRtRuntimeFactory(File("build/media-cache").toPath())::open
        )
        suspend fun ask(prompt: String, parts: List<ChatContentPart>, history: List<ChatMessage> = emptyList()): String {
            val start = TimeSource.Monotonic.markNow()
            var first = true
            var peakKiB = 0L
            val sampler = launch(Dispatchers.IO) {
                while (isActive) {
                    val process = ProcessBuilder("/bin/ps", "-o", "rss=", "-p", ProcessHandle.current().pid().toString()).start()
                    val rss = process.inputStream.bufferedReader().use { it.readText().trim().toLongOrNull() }
                    if (rss != null) peakKiB = maxOf(peakKiB, rss)
                    delay(1000)
                }
            }
            val answer = try {
                engine.streamContent(model, LlmTurnRequest(prompt, history, parts = parts), null).onEach {
                    if (first) println("First token ${start.elapsedNow()}")
                    first = false
                }.toList().joinToString("")
            } finally {
                sampler.cancelAndJoin()
            }
            println("Total ${start.elapsedNow()} peak RSS ${peakKiB / 1024} MiB $answer")
            assertTrue(answer.isNotBlank())
            return answer
        }
        try {
            val prompt = "What color is the diagonal stripe on the right? Describe the image briefly."
            val answer = ask(prompt, listOf(picture))
            assertContains(answer.lowercase(), "red")
            val follow = ask("What number can you see on the right?", emptyList(), listOf(
                ChatMessage(prompt, Sender.USER, parts = listOf(picture)), ChatMessage(answer, Sender.CHARACTER)))
            assertContains(follow, "704")
            ask("Compare these two pictures.", listOf(picture, picture))
            ask("Use one short sentence about the audio, then one about the image.", listOf(picture, ChatContentPart.Audio(audio.wave)))
            ask("Describe the sound briefly.", listOf(ChatContentPart.Audio(audio.wave)))
        } finally {
            engine.shutdown()
        }
    }
}
