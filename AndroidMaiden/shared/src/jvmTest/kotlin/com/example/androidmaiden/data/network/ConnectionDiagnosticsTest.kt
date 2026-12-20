package com.example.androidmaiden.data.network

import com.example.androidmaiden.domain.service.ConnectionCheckResult
import com.example.androidmaiden.domain.service.ConnectionCheckResult.FailureKind
import com.example.androidmaiden.domain.service.HostResolver
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ConnectionDiagnosticsTest {
    private val unchangedHost = object : HostResolver {
        override fun resolve(address: String) = address
    }

    @Test
    fun providerDirectoriesKeepKeysOnTheirOwnOrigin() = runTest {
        val engine = MockEngine { request ->
            when (request.url.host) {
                "generativelanguage.googleapis.com" -> {
                    assertEquals("example", request.headers["x-goog-api-key"])
                    assertNull(request.headers[HttpHeaders.Authorization])
                    respond("""{"models":[{"name":"models/test-model"}]}""")
                }
                "api.openai.com" -> {
                    assertEquals("Bearer example", request.headers[HttpHeaders.Authorization])
                    respond("""{"data":[{"id":"test-model"}]}""")
                }
                "example.test" -> respond("", HttpStatusCode.Found,
                    io.ktor.http.headersOf(HttpHeaders.Location, "https://redirect.test/models"))
                else -> error("Unexpected redirect")
            }
        }
        HttpClient(engine).use { client ->
            val diagnostics = NetworkManager(client, unchangedHost)
            for (id in listOf("gemini", "openai")) {
                val response = diagnostics.checkModels(id, "https://example.test", "example")
                assertEquals(listOf("test-model"), (response as ConnectionCheckResult.Response).models)
            }
            val redirect = diagnostics.checkModels("custom", "https://example.test", "example")
            assertEquals("302", (redirect as ConnectionCheckResult.Response).status.take(3))
            val invalid = diagnostics.checkModels("custom", "http://example.test", "example")
            assertEquals(FailureKind.INVALID_URL, (invalid as ConnectionCheckResult.Failure).kind)
        }
    }

    @Test
    fun localCheckResolvesHostAndAuthenticatesModelsRequest() = runTest {
        val engine = MockEngine { request ->
            assertEquals("http://10.0.2.2:1234/v1/models", request.url.toString())
            assertEquals("Bearer example-key", request.headers[HttpHeaders.Authorization])
            respond("", HttpStatusCode.Unauthorized)
        }
        val resolver = object : HostResolver {
            override fun resolve(address: String): String {
                assertEquals("http://localhost:1234/v1/", address)
                return "http://10.0.2.2:1234/v1///"
            }
        }
        HttpClient(engine).use { client ->
            val result = NetworkManager(client, resolver).checkLocal("http://localhost:1234/v1/", "example-key")
            assertEquals(ConnectionCheckResult.Response("401 Unauthorized"), result)
        }
    }

    @Test
    fun blankKeyOmitsHeaderAndOnlineCheckUsesTheRequestedUrl() = runTest {
        val urls = mutableListOf<String>()
        val engine = MockEngine { request ->
            urls += request.url.toString()
            assertNull(request.headers[HttpHeaders.Authorization])
            respond("", HttpStatusCode.OK)
        }
        HttpClient(engine).use { client ->
            val diagnostics = NetworkManager(client, unchangedHost)
            assertEquals(ConnectionCheckResult.Response("200 OK"), diagnostics.checkLocal("http://localhost:1234", " "))
            assertEquals(ConnectionCheckResult.Response("200 OK"), diagnostics.checkOnline("https://example.test/check?q=1"))
        }
        assertEquals(listOf("http://localhost:1234/models", "https://example.test/check?q=1"), urls)
    }

    @Test
    fun mapsRequestFailuresAndKeepsTheDetail() = runTest {
        val cases = listOf(
            "CLEARTEXT communication blocked" to FailureKind.CLEARTEXT_BLOCKED,
            "Connection refused" to FailureKind.CONNECTION_REFUSED,
            "Network unavailable" to FailureKind.OTHER,
            "UnknownHostException" to FailureKind.DNS,
            "TLS handshake" to FailureKind.TLS,
            "Request timed out" to FailureKind.TIMEOUT,
        )
        for ((message, kind) in cases) {
            HttpClient(MockEngine { throw IllegalStateException(message) }).use { client ->
                val result = NetworkManager(client, unchangedHost).checkLocal("http://localhost:1234", "")
                assertEquals(ConnectionCheckResult.Failure(kind, message), result)
            }
        }
    }

    @Test
    fun invalidAddressesNeverReachTheClient() = runTest {
        HttpClient(MockEngine { error("Unexpected request") }).use { client ->
            val diagnostics = NetworkManager(client, unchangedHost)
            for (url in listOf("", "missing.scheme", "https://", "ftp://example.test", "https://name:key@example.test")) {
                assertEquals(FailureKind.INVALID_URL, (diagnostics.checkOnline(url) as ConnectionCheckResult.Failure).kind)
            }
        }
    }

    @Test
    fun doesNotTurnCancellationIntoFailure() = runTest {
        HttpClient(MockEngine { throw CancellationException("Stopped") }).use { client ->
            val diagnostics = NetworkManager(client, unchangedHost)
            assertFailsWith<CancellationException> { diagnostics.checkOnline("https://example.test") }
        }
    }
}
