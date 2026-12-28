package com.example.androidmaiden.platform.litert

import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.io.path.*
import kotlin.test.*

/** Tests engine ownership and cancellation without requiring native inference. */
class DesktopInferenceEngineTest {
    @Test
    fun explicitSettingsLoadAndUnloadUseNoConversation() = runBlocking {
        val file = createTempFile()
        val model = LocalAiModel("selected", "Test model", file.toString())
        var releases = 0
        val controls: LocalInferenceControls = DesktopInferenceEngine(
            profileFor = { LocalRequestProfile(LocalModelProfile(LocalBackend.CPU)) }
        ) { FakeRuntime(onClose = { releases++ }) }
        try {
            controls.initialize(model).getOrThrow()
            assertEquals(model.id, controls.status.value.modelId)
            assertEquals(LocalBackend.CPU, controls.status.value.backend)
            assertNull(controls.latestBenchmark.value)
            controls.unload()
            assertEquals(1, releases)
            assertEquals(LocalInferenceStatus(), controls.status.value)
        } finally {
            controls.unload()
            file.deleteIfExists()
        }
    }

    /** Falls back once, reuses the engine, and replaces it after an option change. */
    @Test
    fun fallsBackAndReplacesEngineWhenConfigurationChanges() = runBlocking {
        val file = createTempFile()
        val model = LocalAiModel(file.toString(), "Gemma", file.toString(), supportsSpeculativeDecoding = true)
        val replacement = createTempFile()
        val options = MutableStateFlow(LocalModelProfile())
        val attempts = mutableListOf<LiteRtConfiguration>()
        var closed = 0
        val engine = DesktopInferenceEngine(profileFor = { LocalRequestProfile(options.value) }) { configuration ->
            attempts += configuration
            if (attempts.size == 1) error("GPU unavailable")
            FakeRuntime(onClose = { closed++ })
        }
        try {
            assertEquals(listOf("reply"), engine.generateResponseStream(model, "hello", emptyList()).toList())
            assertEquals(listOf(LocalBackend.GPU, LocalBackend.CPU), attempts.map { it.backend })
            assertEquals(LocalBackend.CPU, engine.status.value.backend)
            assertNotNull(engine.status.value.notice)
            assertNull(engine.benchmark(model).initializationSeconds)
            assertEquals(2, attempts.size)

            options.value = LocalModelProfile(LocalBackend.GPU, true)
            assertNotNull(engine.benchmark(model).initializationSeconds)
            assertTrue(attempts.last().speculativeDecoding)
            assertEquals(1, closed)
            val newModel = model.copy(id = replacement.toString(), path = replacement.toString())
            assertNotNull(engine.benchmark(newModel).initializationSeconds)
            assertEquals(newModel.id, engine.status.value.modelId)
            assertEquals(2, closed)
            engine.unload()
            assertEquals(3, closed)
            assertFalse(engine.isReady())
        } finally {
            engine.close()
            file.deleteIfExists()
            replacement.deleteIfExists()
        }
        Unit
    }

    /** Cancels a turn and allows the following request to use the same engine. */
    @Test
    fun cancelledTurnClosesBeforeNextRequest() = runBlocking {
        val file = createTempFile()
        val model = LocalAiModel(file.toString(), "Gemma", file.toString())
        val entered = CompletableDeferred<Unit>()
        var closedTurns = 0
        val engine = DesktopInferenceEngine(profileFor = { LocalRequestProfile(LocalModelProfile(LocalBackend.CPU)) }) {
            FakeRuntime(
                chunks = { prompt ->
                    if (prompt == "stop") {
                        entered.complete(Unit)
                        awaitCancellation()
                    }
                    emit("reply")
                },
                onTurnClose = { closedTurns++ }
            )
        }
        try {
            val running = launch { engine.generateResponseStream(model, "stop", emptyList()).collect() }
            withTimeout(5000) { entered.await() }
            running.cancelAndJoin()
            assertEquals(1, closedTurns)
            assertEquals(LocalInferenceActivity.IDLE, engine.status.value.activity)
            assertEquals("reply", engine.generateResponseStream(model, "continue", emptyList()).single())
            assertEquals(2, closedTurns)
        } finally {
            engine.close()
            file.deleteIfExists()
        }
        Unit
    }

    /** Allows a different backend to load after a failed explicit load. */
    @Test
    fun recoversFromFailedLoad() = runBlocking {
        val file = createTempFile()
        val model = LocalAiModel(file.toString(), "Gemma", file.toString())
        val options = MutableStateFlow(LocalModelProfile(LocalBackend.GPU))
        val engine = DesktopInferenceEngine(profileFor = { LocalRequestProfile(options.value) }) { configuration ->
            check(configuration.backend == LocalBackend.CPU) { "GPU initialization failed" }
            FakeRuntime()
        }
        try {
            assertFailsWith<IllegalStateException> {
                engine.generateResponseStream(model, "hello", emptyList()).single()
            }
            assertFalse(engine.isReady())
            options.value = LocalModelProfile(LocalBackend.CPU)
            assertEquals("reply", engine.generateResponseStream(model, "retry", emptyList()).single())
        } finally {
            engine.close()
            file.deleteIfExists()
        }
        Unit
    }

    /** Reloads for context and CPU threads, while new conversation options reuse the engine. */
    @Test
    fun conversationOptionsDoNotReloadTheEngine() = runBlocking {
        val file = createTempFile()
        val model = LocalAiModel(file.toString(), "Gemma", file.toString())
        val initial = LocalModelProfile(LocalBackend.CPU)
        val profile = MutableStateFlow(LocalRequestProfile(initial))
        val opened = mutableListOf<LiteRtConfiguration>()
        val conversations = mutableListOf<LocalRequestProfile>()
        val engine = DesktopInferenceEngine(profileFor = { profile.value }) {
            opened += it
            FakeRuntime(onConversation = { conversations += it })
        }
        try {
            engine.generateResponseStream(model, "first", emptyList()).collect()
            profile.value = LocalRequestProfile(initial.copy(replyTokens = 32, sampling = LocalSampling()), "Keep it short.")
            engine.generateResponseStream(model, "second", emptyList()).collect()
            assertEquals(1, opened.size)
            assertEquals(profile.value, conversations.last())
            engine.generateResponseStream(model, "Hi", emptyList(), "Optional avatar cue.").collect()
            assertEquals("Keep it short.\n\nOptional avatar cue.", conversations.last().instruction)
            engine.generateResponseStream(model, "Continue", emptyList()).collect()
            assertEquals("Keep it short.", conversations.last().instruction)
            assertEquals(1, opened.size)
            profile.value = profile.value.copy(profile = initial.copy(contextTokens = 2048, cpuThreads = 2))
            engine.benchmark(model)
            assertEquals(2, opened.size)
            assertEquals(2048, opened.last().contextTokens)
            assertEquals(2, opened.last().cpuThreads)
            assertEquals(2048, engine.latestBenchmark.value?.contextTokens)
        } finally {
            engine.close()
            file.deleteIfExists()
        }
        Unit
    }

    @Test
    fun reusesLoadedEncodersForCompatibleTurnsAndRejectsUnknownModels() = runBlocking {
        val file = createTempFile()
        file.writeText("tf_lite_vision_encoder tf_lite_vision_adapter tf_lite_audio_encoder tf_lite_audio_adapter")
        val model = LocalAiModel("test", "gemma-4-E4B-it", file.toString())
        val loaded = mutableListOf<Set<ChatAttachmentKind>>()
        val engine = DesktopInferenceEngine(profileFor = { LocalRequestProfile(LocalModelProfile()) }) {
            loaded += it.media
            FakeRuntime()
        }
        try {
            val image = ChatContentPart.Image(ChatImage("x.png", "image/png", byteArrayOf(1)))
            val audio = ChatContentPart.Audio(ByteArray(44))
            suspend fun send(vararg parts: ChatContentPart) = engine.streamContent(
                model, LlmTurnRequest("question", emptyList(), parts = parts.toList()), null
            ).single()
            assertEquals(ModelInputCapabilities(), engine.inputs(model.copy(name = "unknown")))
            suspend fun phases(parts: List<ChatContentPart>) = engine.streamEvents(
                model, LlmTurnRequest("question", emptyList(), parts = parts), null
            ).filterIsInstance<LlmTurnEvent.Progress>().map { it.phase }.toList()
            assertEquals(listOf(InferencePhase.LOADING, InferencePhase.PROCESSING), phases(listOf(image)))
            assertEquals(listOf(InferencePhase.PROCESSING), phases(emptyList()))
            send(image, audio)
            send(audio)
            assertEquals(listOf(setOf(ChatAttachmentKind.IMAGE),
                setOf(ChatAttachmentKind.IMAGE, ChatAttachmentKind.AUDIO)), loaded)
        } finally {
            engine.shutdown()
            file.deleteIfExists()
        }
        Unit
    }

    @Test
    fun usesOnlyRoutedThinkingOverrideAndRetainsTextWhenCountersFail() = runBlocking {
        val file = createTempFile()
        val model = LocalAiModel("active", "gemma-4-E4B-it", file.toString())
        val defaults = LocalModelProfile(LocalBackend.CPU, thinking = ThinkingPreference(ThinkingMode.LOW))
        val used = mutableListOf<ThinkingMode>()
        val engine = DesktopInferenceEngine(profileFor = { LocalRequestProfile(defaults) }) {
            FakeRuntime(onConversation = { used += it.profile.thinking.mode },
                counters = { error("No native counters") })
        }
        try {
            for (id in listOf("active", "different")) {
                val request = LlmTurnRequest("Hello", emptyList(), reportUsage = true,
                    thinkingOverrides = mapOf(id to ThinkingPreference(ThinkingMode.HIGH)))
                val events = engine.streamEvents(model, request, null).toList()
                assertEquals("reply", events.filterIsInstance<LlmTurnEvent.TextDelta>().single().text)
                val finished = events.filterIsInstance<LlmTurnEvent.Finished>().single()
                assertEquals(finished, events.last())
                val usage = assertNotNull(finished.usage)
                assertTrue(usage.estimatedCompletion && usage.estimatedPrompt)
                assertNull(usage.cachedTokens)
            }
            assertEquals(listOf(ThinkingMode.HIGH, ThinkingMode.LOW), used)
        } finally {
            engine.shutdown()
            file.deleteIfExists()
        }
        Unit
    }

    internal class FakeRuntime(
        private val counters: () -> LlmUsage? = { null },
        private val chunks: suspend FlowCollector<String>.(String) -> Unit = { emit("reply") },
        private val onTurnClose: () -> Unit = {},
        private val onConversation: (LocalRequestProfile) -> Unit = {},
        private val onClose: () -> Unit = {}
    ) : LiteRtRuntime {
        /** Returns a turn that records when the engine closes it. */
        override fun conversation(history: List<ChatMessage>, benchmark: Boolean, profile: LocalRequestProfile): LiteRtTurn {
            onConversation(profile)
            return object : LiteRtTurn {
                /** Emits the fake stream configured for the test. */
                override fun usage() = counters()
                override fun stream(prompt: String): Flow<String> = flow { chunks(prompt) }
                override fun stream(prompt: String, parts: List<ChatContentPart>) = stream(prompt)

                /** Supplies representative timings for the requested configuration. */
                override fun benchmark(configuration: LiteRtConfiguration, loadSeconds: Double?) =
                    LocalBenchmarkResult(configuration.backend, configuration.speculativeDecoding, loadSeconds, 1.0, 2, 3, 4.0, 5.0)

                /** Records conversation cleanup. */
                override fun close() = onTurnClose()
            }
        }

        /** Records engine cleanup. */
        override fun close() = onClose()
    }
}
