package com.example.androidmaiden.data.network

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.androidmaiden.data.repository.SettingsRepository
import com.example.androidmaiden.data.repository.LocalModelRepositoryImpl
import com.example.androidmaiden.data.util.DefaultHostResolver
import com.example.androidmaiden.domain.character.*
import com.example.androidmaiden.domain.service.LlmTurnEvent
import com.example.androidmaiden.domain.service.LlmTurnRequest
import com.example.androidmaiden.domain.model.ChatImage
import com.example.androidmaiden.domain.model.ChatMessage
import com.example.androidmaiden.domain.model.LocalAiModel
import com.example.androidmaiden.domain.repository.LocalModelRepository
import com.example.androidmaiden.domain.service.ModelScanner
import com.example.androidmaiden.domain.service.OnDeviceInferenceEngine
import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.java.Java
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class CharacterToolsTransportTest {
    @Test
    fun assemblesSplitCallsAndSendsOneContinuationWithDeduplicatedResults() = runBlocking {
        val received = mutableListOf<CharacterInput>()
        val turns = CharacterToolSession(setOf(CharacterIntent.WAVE), controller(received)) { CharacterBackend.LAYERED }
        withEndpoint(respond = { round, request ->
            if (round == 0) {
                assertTrue("tools" in Json.parseToJsonElement(request).jsonObject)
                200 to """
                    data: {"choices":[{"delta":{"content":"Hello "}}]}

                    data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"bad","function":{"name":"perform_character_action","arguments":"{"}},{"index":1,"id":"wav","function":{"name":"perform_char","arguments":"{\"intent\":\"wave\","}}]}}]}

                    data: {"choices":[{"delta":{"tool_calls":[{"index":1,"id":"e","function":{"name":"acter_action","arguments":"\"emotionTag\":\"warm\",\"intensity\":0.6}"}}]}}]}

                    data: {"choices":[{"delta":{"tool_calls":[{"index":2,"id":"wave","function":{"name":"perform_character_action","arguments":"{}"}},{"index":3,"id":"extra","function":{"name":"perform_character_action","arguments":"{\"intent\":\"wave\",\"emotionTag\":\"warm\",\"intensity\":0.8}"}}]}}]}

                    data: {"choices":[{"finish_reason":"tool_calls","delta":{}}]}

                    data: [DONE]
                """.trimIndent()
            } else {
                val body = Json.parseToJsonElement(request).jsonObject
                assertFalse("tools" in body)
                val messages = body.getValue("messages").jsonArray
                val results = messages.filter { it.jsonObject["role"]?.jsonPrimitive?.content == "tool" }
                assertEquals(listOf("bad", "wave", "extra"), results.map { it.jsonObject.getValue("tool_call_id").jsonPrimitive.content })
                200 to """data: {"choices":[{"delta":{"content":"there."}}]}"""
            }
        }) { service ->
            val events = service.generateTurn("Hi", emptyList(), turns).toList()
            assertEquals(listOf("Hello ", "there."), events.filterIsInstance<LlmTurnEvent.TextDelta>().map { it.text })
            assertEquals(
                listOf(CharacterToolStatus.INVALID, CharacterToolStatus.ACCEPTED, CharacterToolStatus.TURN_LIMIT),
                events.filterIsInstance<LlmTurnEvent.ToolFinished>().map { it.result.status }
            )
            assertEquals(listOf<CharacterInput>(CharacterInput.Agent(CharacterBackend.LAYERED, ActionTag.WAVE, EmotionTag.WARM, 0.6f)), received)
        }
    }

    @Test
    fun providerRejectingToolsRetriesTextOnTheSameEndpoint() = runBlocking {
        val received = mutableListOf<CharacterInput>()
        val tools = CharacterToolSession(setOf(CharacterIntent.GREET, CharacterIntent.WAVE), controller(received)) {
            CharacterBackend.PIXEL_ATLAS
        }
        withEndpoint(respond = { round, request ->
            val body = Json.parseToJsonElement(request).jsonObject
            val system = body.getValue("messages").jsonArray.first().jsonObject
            assertEquals("system", system.getValue("role").jsonPrimitive.content)
            assertContains(system.getValue("content").jsonPrimitive.content, "[[avatar:greet]]")
            if (round == 0) {
                assertTrue("tools" in body)
                400 to """{"error":{"message":"The selected model does not support tools"}}"""
            } else {
                assertFalse("tools" in body)
                assertFalse("perform_character_action" in system.getValue("content").jsonPrimitive.content)
                200 to """
                    data: {"choices":[{"delta":{"content":"[[ava"}}]}

                    data: {"choices":[{"delta":{"content":"tar:greet]]\r\n[[avatar:👋]]\nHello! 👋"}}]}

                    data: [DONE]
                """.trimIndent()
            }
        }) { service ->
            val events = service.streamTurn(LlmTurnRequest("Hi", emptyList(), tools)).toList()
            assertEquals(listOf(LlmTurnEvent.TextDelta("Hello! 👋")), events.filterIsInstance<LlmTurnEvent.TextDelta>())
            assertEquals(CharacterToolStatus.ACCEPTED, events.filterIsInstance<LlmTurnEvent.ToolFinished>().single().result.status)
            assertEquals(listOf<CharacterInput>(
                CharacterInput.Agent(CharacterBackend.PIXEL_ATLAS, ActionTag.GREETING, EmotionTag.WARM, 1f)
            ), received)
        }
    }

    @Test
    fun nativeCallsAndTextCuesShareOneGestureAndContinuationUsesCleanText() = runBlocking {
        val received = mutableListOf<CharacterInput>()
        val tools = CharacterToolSession(setOf(CharacterIntent.WAVE), controller(received)) { CharacterBackend.PIXEL_ATLAS }
        withEndpoint(respond = { round, request ->
            if (round == 0) {
                200 to """
                    {"choices":[{"message":{"role":"assistant","content":"[[avatar:👋]]\nHello!","tool_calls":[{"id":"native","type":"function","function":{"name":"perform_character_action","arguments":"{\"intent\":\"wave\",\"emotionTag\":\"warm\",\"intensity\":1}"}}]}}]}
                """.trimIndent()
            } else {
                val history = Json.parseToJsonElement(request).jsonObject.getValue("messages").jsonArray
                val assistant = history.single { it.jsonObject.getValue("role").jsonPrimitive.content == "assistant" }.jsonObject
                assertEquals("Hello!", assistant.getValue("content").jsonPrimitive.content)
                200 to """{"choices":[{"message":{"role":"assistant","content":"[[avatar:wave]]\n How are you?"}}]}"""
            }
        }) { service ->
            val events = service.streamTurn(LlmTurnRequest("Hi", emptyList(), tools)).toList()
            assertEquals("Hello! How are you?", events.filterIsInstance<LlmTurnEvent.TextDelta>().joinToString("") { it.text })
            assertEquals(listOf(CharacterToolStatus.ACCEPTED, CharacterToolStatus.TURN_LIMIT),
                events.filterIsInstance<LlmTurnEvent.ToolFinished>().map { it.result.status })
            assertEquals(1, received.size)
        }
    }

    @Test
    fun onDeviceTurnUsesASeparateInstructionAndStripsOnlyLeadingCues() = runBlocking {
        var instruction: String? = null
        val model = LocalAiModel("fixture", "Fixture", "/unused")
        val repository = LocalModelRepositoryImpl(object : ModelScanner {
            override suspend fun scanForModels() = listOf(model)
            override suspend fun scanFolderTree(treeUriString: String) = emptyList<LocalAiModel>()
            override suspend fun parseModelFromUri(uriString: String, sourceTag: String) = Result.success(model)
        })
        repository.discoverLocalModels()
        val engine = object : OnDeviceInferenceEngine {
            override val supportsTurnInstructions = true
            override suspend fun initialize(model: LocalAiModel) = Result.success(Unit)
            override fun generateResponseStream(prompt: String, history: List<ChatMessage>) = flowOf("Hi! 👋")
            override fun generateResponseStream(
                model: LocalAiModel, prompt: String, history: List<ChatMessage>, turnInstruction: String?
            ) = if (prompt == "Wave") {
                flowOf("[[avatar:", "👋]]\nGood to see you.").also { instruction = turnInstruction }
            } else {
                flowOf("[[avatar:bo", "w]]\nHello! 👋", " [[avatar:wave]]").also { instruction = turnInstruction }
            }
            override fun isReady() = true
            override suspend fun close() = Unit
        }
        val received = mutableListOf<CharacterInput>()
        val tools = CharacterToolSession(setOf(CharacterIntent.WAVE), controller(received)) { CharacterBackend.LAYERED }
        withEndpoint(engine = engine, repository = repository, respond = { _, _ -> error("Expected local inference") }) { service ->
            assertTrue(service.supportsAvatarActions("on_device"))
            val request = LlmTurnRequest("Hi", emptyList(), tools, providerId = "on_device", modelId = model.id)
            val events = service.streamTurn(request).toList()
            assertContains(requireNotNull(instruction), "[[avatar:wave]]")
            assertFalse("[[avatar:bow]]" in requireNotNull(instruction))
            assertEquals("Hello! 👋 [[avatar:wave]]", events.filterIsInstance<LlmTurnEvent.TextDelta>().joinToString("") { it.text })
            assertEquals(CharacterToolStatus.UNSUPPORTED, events.filterIsInstance<LlmTurnEvent.ToolFinished>().single().result.status)
            assertTrue(received.isEmpty())

            val disabled = service.streamTurn(request.copy(tools = null)).toList()
            assertEquals(null, instruction)
            assertEquals("[[avatar:bow]]\nHello! 👋 [[avatar:wave]]",
                disabled.filterIsInstance<LlmTurnEvent.TextDelta>().joinToString("") { it.text })
            assertEquals(0, disabled.filterIsInstance<LlmTurnEvent.ToolFinished>().size)

            val greeted = service.streamTurn(request.copy(prompt = "Wave")).toList()
            assertEquals(LlmTurnEvent.TextDelta("Good to see you."), greeted.filterIsInstance<LlmTurnEvent.TextDelta>().single())
            assertEquals(CharacterToolStatus.ACCEPTED, greeted.filterIsInstance<LlmTurnEvent.ToolFinished>().single().result.status)
            assertEquals(ActionTag.WAVE, (received.single() as CharacterInput.Agent).tag)
        }
    }

    @Test
    fun incompleteCallsAndOrdinaryToolLikeTextNeverExecute() = runBlocking {
        val received = mutableListOf<CharacterInput>()
        val tools = CharacterToolSession(setOf(CharacterIntent.WAVE), controller(received)) { CharacterBackend.LAYERED }
        withEndpoint(respond = { _, _ ->
            200 to """
                data: {"choices":[{"delta":{"content":"perform_character_action is a tool."}}]}

                data: {"choices":[{"delta":{"tool_calls":[{"id":"partial","function":{"name":"perform_character_action","arguments":"{\"intent\":\"wave\",\"emotionTag\":\"warm\",\"intensity\":1}"}}]}}]}
            """.trimIndent()
        }) { service ->
            assertEquals(
                listOf(LlmTurnEvent.TextDelta("perform_character_action is a tool.")),
                service.generateTurn("Hi", emptyList(), tools).toList()
            )
            assertTrue(received.isEmpty())
        }
    }

    @Test
    fun typedTextStreamReportsProviderUsageAndOutputLimit() = runBlocking {
        withEndpoint(respond = { _, request ->
            assertContains(request, "include_usage")
            200 to """
                data: {"choices":[{"delta":{"content":"Text"}}]}

                data: {"choices":[{"finish_reason":"length"}]}

                data: {"choices":[],"usage":{"prompt_tokens":15,"completion_tokens":7,"prompt_tokens_details":{"cached_tokens":4}}}

                data: [DONE]
            """.trimIndent()
        }) { service ->
            val events = service.streamTurn(LlmTurnRequest("Hi", emptyList(), reportUsage = true)).toList()
            assertEquals(LlmTurnEvent.TextDelta("Text"), events.first())
            val finish = events.last() as LlmTurnEvent.Finished
            assertEquals(15, finish.usage?.promptTokens)
            assertEquals(4, finish.usage?.cachedTokens)
            assertTrue(finish.outputLimitReached)
        }
    }

    @Test
    fun optionalUsageDoesNotBlockRepliesFromAnOlderProvider() = runBlocking {
        withEndpoint(respond = { round, request ->
            val body = Json.parseToJsonElement(request).jsonObject
            if (round == 0) {
                assertTrue("stream_options" in body)
                422 to """{"error":"Unsupported parameters"}"""
            } else {
                assertFalse("stream_options" in body)
                200 to """
                    data: {"choices":[{"delta":{"content":"Reply"}}]}

                    data: [DONE]
                """.trimIndent()
            }
        }) { service ->
            val events = service.streamTurn(LlmTurnRequest("Hi", emptyList(), reportUsage = true)).toList()
            assertEquals(listOf(LlmTurnEvent.TextDelta("Reply"), LlmTurnEvent.Finished()), events)
        }
    }

    @Test
    fun typedTextStreamReportsPrematureClosureAfterDeliveringThePartialText() = runBlocking {
        withEndpoint(respond = { _, _ ->
            200 to """data: {"choices":[{"delta":{"content":"Partial"}}]}"""
        }) { service ->
            val events = service.streamTurn(LlmTurnRequest("Hi", emptyList())).toList()
            assertEquals(listOf(
                LlmTurnEvent.TextDelta("Partial"),
                LlmTurnEvent.Failed("The model connection closed before the reply finished.")
            ), events)
        }
    }

    @Test
    fun verifiesVisionCapabilityAndEncodesImageAsAMultimodalMessage() = runBlocking {
        withEndpoint(respond = { _, request ->
            assertContains(request, "image_url")
            assertContains(request, "data:image/png;base64,AQID")
            200 to """data: {"choices":[{"message":{"role":"assistant","content":"Image received"}}]}"""
        }) { service ->
            assertTrue(service.modelCapabilities("vision-fixture").supportsImages)
            assertFalse(service.modelCapabilities("unknown").supportsImages)
            val events = service.streamTurn(LlmTurnRequest(
                "Read this image", emptyList(), modelId = "vision-fixture",
                image = ChatImage("draft.png", "image/png", byteArrayOf(1, 2, 3))
            )).toList()
            assertEquals(LlmTurnEvent.TextDelta("Image received"), events.first())
            assertTrue(events.last() is LlmTurnEvent.Finished)
        }
    }

    private fun controller(received: MutableList<CharacterInput>) = object : CharacterCanvasController {
        override val state = MutableStateFlow(CharacterRenderState())
        override fun updatePointer(pointer: CharacterPointer?) = Unit
        override suspend fun submit(input: CharacterInput): CharacterInputResult {
            received.add(input)
            return CharacterInputResult.ACCEPTED
        }
    }

    private suspend fun withEndpoint(
        engine: OnDeviceInferenceEngine? = null,
        repository: LocalModelRepository? = null,
        respond: (Int, String) -> Pair<Int, String>,
        verify: suspend (LlmServiceImpl) -> Unit
    ) {
        val root = createTempDirectory("maiden-tool-fixture")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val settings = SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) {
            root.resolve("settings.preferences_pb").toFile()
        })
        val requests = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { exchange ->
            exchange.use {
                val (status, content) = respond(requests.getAndIncrement(), exchange.requestBody.readBytes().decodeToString())
                val bytes = content.encodeToByteArray()
                exchange.responseHeaders.set("Content-Type", if (content.startsWith("data:")) "text/event-stream" else "application/json")
                exchange.sendResponseHeaders(status, bytes.size.toLong())
                exchange.responseBody.write(bytes)
            }
        }
        server.createContext("/api/v1/models") { exchange ->
            exchange.use {
                val bytes = """{"models":[{"key":"vision-fixture","capabilities":{"vision":true}}]}""".encodeToByteArray()
                exchange.responseHeaders.set("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, bytes.size.toLong())
                exchange.responseBody.write(bytes)
            }
        }
        server.start()
        try {
            settings.saveSelectedProviderId("local")
            settings.saveLocalLlmAddress("http://127.0.0.1:${server.address.port}/v1")
            HttpClient(Java).use { verify(LlmServiceImpl(it, settings, DefaultHostResolver(), engine, repository)) }
        } finally {
            server.stop(0)
            scope.cancel()
            root.toFile().deleteRecursively()
        }
    }
}
