package com.example.androidmaiden.data.network

import androidx.datastore.preferences.core.*
import com.example.androidmaiden.data.repository.*
import com.example.androidmaiden.data.util.*
import com.example.androidmaiden.domain.model.*
import com.sun.net.httpserver.*
import io.ktor.client.*
import io.ktor.client.engine.java.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.serialization.kotlinx.json.*
import java.net.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.io.path.*
import kotlin.test.*

/** Exercises the existing remote routes with local fixtures. */
class DesktopLlmProviderTest {
    /** Retains Gemini's current route and streams an OpenAI-compatible LM Studio response. */
    @Test
    fun existingProvidersRemainReachable() = runBlocking {
        val root = createTempDirectory("maiden-providers")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = PreferenceDataStoreFactory.create(scope = scope) { (root / "test.preferences_pb").toFile() }
        val settings = SettingsRepository(store)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val requests = CompletableDeferred<String>()
        server.createContext("/v1/chat/completions") { exchange ->
            exchange.use {
                requests.complete(exchange.requestBody.readBytes().decodeToString())
                val chunks = """
                    data: {"choices":[{"delta":{"content":"Hello"}}]}

                    data: {"choices":[{"delta":{"content":" world"}}]}

                    data: [DONE]

                """.trimIndent().encodeToByteArray()
                exchange.responseHeaders.set("Content-Type", "text/event-stream")
                exchange.sendResponseHeaders(200, chunks.size.toLong())
                exchange.responseBody.write(chunks)
            }
        }
        server.start()
        try {
            HttpClient(Java) { install(ContentNegotiation) { json() } }.use { client ->
                val service = LlmServiceImpl(client, settings, DefaultHostResolver())
                assertContains(service.getAvailableModels(), "gemini-1.5-flash")
                assertContains(service.generateContentStream("Hello", emptyList()).single(), "under development")

                settings.saveSelectedProviderId("local")
                settings.saveLocalLlmAddress("http://127.0.0.1:${server.address.port}/v1")
                settings.saveSelectedModel("fixture")
                val history = listOf(ChatMessage("Earlier", Sender.CHARACTER))
                assertEquals(listOf("Hello", " world"), service.generateContentStream("New turn", history).toList())
                val request = requests.await()
                assertContains(request, "\"model\":\"fixture\"")
                assertContains(request, "\"role\":\"assistant\",\"content\":\"Earlier\"")
                assertContains(request, "\"role\":\"user\",\"content\":\"New turn\"")
            }
        } finally {
            server.stop(0)
            scope.coroutineContext.job.cancelAndJoin()
            root.toFile().deleteRecursively()
        }
        Unit
    }
}
