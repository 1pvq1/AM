package com.example.androidmaiden.data.network

import com.example.androidmaiden.domain.service.ConnectionCheckResult
import com.example.androidmaiden.domain.service.ConnectionCheckResult.FailureKind
import com.example.androidmaiden.domain.service.ConnectionDiagnostics
import com.example.androidmaiden.domain.service.HostResolver
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import kotlinx.coroutines.CancellationException

/** Checks HTTP reachability through the project's shared client. */
internal class NetworkManager(
    private val client: HttpClient,
    private val hostResolver: HostResolver,
) : ConnectionDiagnostics {
    override suspend fun checkOnline(url: String): ConnectionCheckResult = check {
        client.get(url).status.toString()
    }

    override suspend fun checkLocal(baseUrl: String, apiKey: String): ConnectionCheckResult = check {
        val address = hostResolver.resolve(baseUrl).trimEnd('/')
        client.get("$address/models") {
            if (apiKey.isNotBlank()) header("Authorization", "Bearer $apiKey")
        }.status.toString()
    }

    private suspend fun check(request: suspend () -> String): ConnectionCheckResult = try {
        ConnectionCheckResult.Response(request())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        val detail = error.message
        val kind = when {
            detail?.contains("CLEARTEXT") == true -> FailureKind.CLEARTEXT_BLOCKED
            detail?.contains("Connection refused") == true -> FailureKind.CONNECTION_REFUSED
            else -> FailureKind.OTHER
        }
        ConnectionCheckResult.Failure(kind, detail)
    }
}
