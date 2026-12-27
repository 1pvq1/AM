package com.example.androidmaiden.platform.litert

import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.platform.DesktopAttachmentProcessor
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.test.*

class InstalledLyricsTest {
    @Test
    fun managedAudioFeedsLocalSongReaderWithoutLoggingWords() = runBlocking {
        val location = System.getenv("MAIDEN_LYRIC_MODEL") ?: return@runBlocking
        val song = File("../../Private/samples/10 Listening to the Angels.mp3")
        val processor = DesktopAttachmentProcessor()
        val model = DesktopModelScanner().parseModelFromUri(location).getOrThrow()
        val engine = DesktopInferenceEngine(
            profileFor = { LocalRequestProfile(LocalModelProfile(replyTokens = 180)) },
            openRuntime = LiteRtRuntimeFactory(File("build/media-cache"))::open
        )
        try {
            val service = object : LlmService {
                override suspend fun getAvailableModels() = listOf(model.id)
                override suspend fun validate() = true
                override fun generateContentStream(prompt: String, history: List<ChatMessage>) =
                    engine.generateResponseStream(model, prompt, history)
                override fun streamTurn(request: LlmTurnRequest) = flow {
                    emitAll(engine.streamEvents(model, request, null))
                    emit(LlmTurnEvent.Finished())
                }
            }
            var windows = 0
            val events = AudioTurnProcessor(service).stream(
                LlmTurnRequest("Transcribe this recording faithfully in its original language.", emptyList()),
                "fixture", null, processor.windows(song.absolutePath), AudioIntent.TRANSCRIBE,
                { assertEquals(windows++, it.index); assertEquals(SegmentStatus.DONE, it.status) }
            ) {}.toList()
            assertEquals(20, windows)
            val result = events.filterIsInstance<LlmTurnEvent.TextDelta>().single().text
            val lineCues = result.lines().count { it.startsWith("[0") }
            println("Line cues=$lineCues")
            println("Windows=$windows song=${result.startsWith("```lyrics")} lines=${result.lines().size} windowTiming=${result.contains("[window:")}")
            assertTrue(result.startsWith("```lyrics") && result.lines().size > 3, "Missing structured song output")
        } finally {
            engine.shutdown()
        }
    }
}
