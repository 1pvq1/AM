package com.example.androidmaiden.data.network

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.androidmaiden.data.repository.SettingsRepository
import com.example.androidmaiden.data.util.DefaultHostResolver
import com.example.androidmaiden.domain.character.*
import com.example.androidmaiden.domain.service.LlmTurnEvent
import com.example.androidmaiden.domain.service.LlmTurnRequest
import com.example.androidmaiden.domain.model.ChatImage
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
        val tools = CharacterToolSession(setOf(CharacterIntent.WAVE), controller(received)) { CharacterBackend.PIXEL_ATLAS }
        withEndpoint(respond = { round, request ->
            if (round == 0) {
                assertTrue("tools" in Json.parseToJsonElement(request).jsonObject)
                400 to """{"error":{"message":"The selected model does not support tools"}}"""
            } else {
                assertFalse("tools" in Json.parseToJsonElement(request).jsonObject)
                200 to """{"choices":[{"message":{"role":"assistant","content":"Text only"}}]}"""
            }
        }) { service ->
            assertEquals(listOf(LlmTurnEvent.TextDelta("Text only")), service.generateTurn("Hi", emptyList(), tools).toList())
            assertTrue(received.isEmpty())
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
            HttpClient(Java).use { verify(LlmServiceImpl(it, settings, DefaultHostResolver())) }
        } finally {
            server.stop(0)
            scope.cancel()
            root.toFile().deleteRecursively()
        }
    }
}
