package com.example.androidmaiden.domain.service

/** Checks endpoint reachability for network settings. HTTP responses carry their status text. */
interface ConnectionDiagnostics {
    suspend fun checkModels(provider: String, baseUrl: String, key: String): ConnectionCheckResult =
        ConnectionCheckResult.Failure(ConnectionCheckResult.FailureKind.OTHER, null)
    suspend fun checkOnline(url: String): ConnectionCheckResult
    suspend fun checkLocal(baseUrl: String, apiKey: String): ConnectionCheckResult
}

sealed interface ConnectionCheckResult {
    data class Response(val status: String, val models: List<String>? = null) : ConnectionCheckResult
    data class Failure(val kind: FailureKind, val detail: String?) : ConnectionCheckResult

    enum class FailureKind { CLEARTEXT_BLOCKED, CONNECTION_REFUSED, DNS, TLS, TIMEOUT, INVALID_URL, OTHER }
}
