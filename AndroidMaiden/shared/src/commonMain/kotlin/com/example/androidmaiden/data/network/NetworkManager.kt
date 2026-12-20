package com.example.androidmaiden.data.network

import com.example.androidmaiden.domain.service.ConnectionCheckResult
import com.example.androidmaiden.domain.service.ConnectionCheckResult.FailureKind
import com.example.androidmaiden.domain.service.ConnectionDiagnostics
import com.example.androidmaiden.domain.service.HostResolver
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.http.Url
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.*
import kotlinx.coroutines.CancellationException

/** Public checks read headers only. Authenticated checks request just the model directory. */
internal class NetworkManager(
    private val client: HttpClient,
    private val hostResolver: HostResolver,
) : ConnectionDiagnostics {
    override suspend fun checkOnline(url: String) = check(url.trim(), null)

    override suspend fun checkLocal(baseUrl: String, apiKey: String) = check(baseUrl.trim(), apiKey)

    private val authenticated by lazy { client.config { followRedirects = false; expectSuccess = false } }

    override suspend fun checkModels(provider: String, baseUrl: String, key: String): ConnectionCheckResult {
        val base = when (provider) {
            "gemini" -> "https://generativelanguage.googleapis.com/v1beta"
            "openai" -> "https://api.openai.com/v1"
            "custom" -> baseUrl.trim().takeIf { it.startsWith("https://", true) }
            else -> null
        } ?: return ConnectionCheckResult.Failure(FailureKind.INVALID_URL, null)
        return check(base, key, provider)
    }

    private suspend fun check(address: String, key: String?, provider: String? = null): ConnectionCheckResult {
        val url = runCatching { Url(address) }.getOrNull()
        if (url == null || !address.matches(Regex("(?i)https?://[^/?#\\s]+\\S*")) ||
            url.host.isBlank() || url.user != null || url.password != null ||
            (key != null && ('?' in address || '#' in address))) {
            return ConnectionCheckResult.Failure(FailureKind.INVALID_URL, null)
        }
        return try {
            val endpoint = when {
                key == null -> address
                provider != null -> address.trimEnd('/') + "/models"
                else -> hostResolver.resolve(address).trimEnd('/') + "/models"
            }
            val http = if (key == null) client else authenticated
            http.prepareGet(endpoint) {
                if (!key.isNullOrBlank()) {
                    if (provider == "gemini") header("x-goog-api-key", key)
                    else header("Authorization", "Bearer $key")
                }
            }.execute { response ->
                val models = if (key == null || response.status.value !in 200..299) null else {
                    val gemini = provider == "gemini"
                    val body = response.bodyAsText()
                    runCatching {
                        Json.parseToJsonElement(body).jsonObject[if (gemini) "models" else "data"]?.jsonArray
                            ?.mapNotNull { it.jsonObject[if (gemini) "name" else "id"]?.jsonPrimitive?.contentOrNull }
                            ?.map { if (gemini) it.removePrefix("models/") else it }?.distinct()
                    }.getOrNull()
                }
                ConnectionCheckResult.Response(response.status.toString(), models)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val reason = generateSequence<Throwable>(error) { it.cause }.take(6)
                .joinToString(" ") { "${it::class.simpleName} ${it.message}" }.lowercase()
            val kind = when {
                "cleartext" in reason || "transport security" in reason -> FailureKind.CLEARTEXT_BLOCKED
                "unknownhost" in reason || "unresolvedaddress" in reason || "resolve host" in reason ||
                    "hostname could not be found" in reason -> FailureKind.DNS
                "tls" in reason || "ssl" in reason || "certificate" in reason -> FailureKind.TLS
                "timeout" in reason || "timed out" in reason -> FailureKind.TIMEOUT
                "connection refused" in reason || "connectexception" in reason -> FailureKind.CONNECTION_REFUSED
                else -> FailureKind.OTHER
            }
            ConnectionCheckResult.Failure(kind, error.message)
        }
    }
}
