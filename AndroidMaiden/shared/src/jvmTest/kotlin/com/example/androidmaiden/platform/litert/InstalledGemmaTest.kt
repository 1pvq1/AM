package com.example.androidmaiden.platform.litert

import com.example.androidmaiden.domain.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.io.path.*
import kotlin.test.*
import com.example.androidmaiden.domain.service.*

/** Opt-in smoke test for the real runtime and the user's locally installed model. */
class InstalledGemmaTest {
    /** Exercises streaming, conversation history, native cancellation, and all benchmark modes. */
    @Test
    fun chatsAndBenchmarksInstalledGemma() = runBlocking {
        val path = System.getenv("ANDROIDMAIDEN_TEST_MODEL") ?: return@runBlocking
        val model = DesktopModelScanner().parseModelFromUri(path).getOrThrow()
        val cache = createTempDirectory("maiden-gemma-smoke")
        val options = MutableStateFlow(LocalModelProfile(LocalBackend.GPU, replyTokens = 48))
        val instruction = MutableStateFlow<String?>(null)
        val engine = DesktopInferenceEngine(
            profileFor = { LocalRequestProfile(options.value, instruction.value) },
            openRuntime = LiteRtRuntimeFactory(cache.toFile())::open
        )
        try {
            val measured = engine.streamEvents(model, LlmTurnRequest(
                "Reply with only OK.", emptyList(), reportUsage = true
            ), null).toList()
            val usage = assertNotNull(assertIs<LlmTurnEvent.Finished>(measured.last()).usage)
            println("Native usage: $usage")
            assertTrue((usage.contextUsed ?: 0) > 0)
            assertFalse(usage.estimatedCompletion)
            val firstPrompt = "My secret word is pineapple. Reply with only OK."
            val reply = engine.generateResponseStream(model, firstPrompt, emptyList()).toList().joinToString("")
            val history = listOf(ChatMessage(firstPrompt, Sender.USER), ChatMessage(reply, Sender.CHARACTER))
            val second = engine.generateResponseStream(
                model, "What is my secret word? Reply with only the word.", history
            ).toList().joinToString("")
            assertContains(second.lowercase(), "pineapple")
            println("Gemma two-turn response: $second")
            val cancelled = engine.generateResponseStream(
                model, "Write ten long paragraphs about bicycles.", emptyList()
            ).take(1).toList()
            assertEquals(1, cancelled.size)
            assertTrue(engine.generateResponseStream(model, "Say hello.", emptyList()).toList().isNotEmpty())
            println("Gemma cancellation and retry succeeded")

            instruction.value = "When the user asks for the code word, reply with only cobalt."
            options.value = options.value.copy(replyTokens = 16, sampling = LocalSampling(0.0, 1, 1.0))
            val instructed = engine.generateResponseStream(model, "What is the code word?", emptyList())
                .toList().joinToString("")
            assertContains(instructed.lowercase(), "cobalt")
            println("Gemma applied the model instruction: $instructed")
            instruction.value = null

            options.value = LocalModelProfile(LocalBackend.GPU, replyTokens = 192)
            val reasoning = engine.streamEvents(model, LlmTurnRequest(
                "Compute 15 times 17. Answer with just the number.", emptyList(), reportUsage = true,
                thinkingOverrides = mapOf(model.id to ThinkingPreference(ThinkingMode.MEDIUM))
            ), null).toList()
            assertContains(reasoning.filterIsInstance<LlmTurnEvent.TextDelta>().joinToString("") { it.text }, "255")
            println("Reasoning channel observed: " + reasoning.filterIsInstance<LlmTurnEvent.Progress>()
                .any { it.phase == InferencePhase.THINKING })
            println("Thinking request usage: " + reasoning.last())
            for ((backend, speculative) in listOf(
                LocalBackend.GPU to false, LocalBackend.GPU to true, LocalBackend.CPU to false
            )) {
                options.value = LocalModelProfile(backend, speculative)
                val result = engine.benchmark(model)
                assertEquals(backend, result.backend)
                assertEquals(speculative, result.speculativeDecoding)
                assertTrue(result.firstTokenSeconds >= 0.0)
                assertTrue(result.prefillTokens > 0 && result.decodeTokens > 0)
                println("Gemma benchmark: $result")
                engine.unload()
                // Only the isolated cache owned by this test, after closing its native handles.
                cache.toFile().listFiles()?.forEach { it.deleteRecursively() }
            }
        } finally {
            engine.shutdown()
            cache.toFile().deleteRecursively()
        }
        Unit
    }
}
