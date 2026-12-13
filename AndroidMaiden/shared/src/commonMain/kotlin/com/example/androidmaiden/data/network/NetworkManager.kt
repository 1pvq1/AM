package com.example.androidmaiden.data.network

import com.example.androidmaiden.domain.service.ConnectionCheckResult
import com.example.androidmaiden.domain.service.ConnectionCheckResult.FailureKind
import com.example.androidmaiden.domain.service.ConnectionDiagnostics
import com.example.androidmaiden.domain.service.HostResolver
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.http.Url
import kotlinx.coroutines.CancellationException

/** Use response headers only. A reachability check must not download a model or page body. */
internal class NetworkManager(
    private val client: HttpClient,
    private val hostResolver: HostResolver,
) : ConnectionDiagnostics {
    override suspend fun checkOnline(url: String) = check(url.trim(), null)

    override suspend fun checkLocal(baseUrl: String, apiKey: String) = check(baseUrl.trim(), apiKey)

    private suspend fun check(address: String, key: String?): ConnectionCheckResult {
        val url = runCatching { Url(address) }.getOrNull()
        if (url == null || !address.matches(Regex("(?i)https?://[^/?#\\s]+\\S*")) ||
            url.host.isBlank() || url.user != null || url.password != null ||
            (key != null && ('?' in address || '#' in address))) {
            return ConnectionCheckResult.Failure(FailureKind.INVALID_URL, null)
        }
        return try {
            val endpoint = if (key == null) address else hostResolver.resolve(address).trimEnd('/') + "/models"
            client.prepareGet(endpoint) {
                if (!key.isNullOrBlank()) header("Authorization", "Bearer $key")
            }.execute { ConnectionCheckResult.Response(it.status.toString()) }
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
