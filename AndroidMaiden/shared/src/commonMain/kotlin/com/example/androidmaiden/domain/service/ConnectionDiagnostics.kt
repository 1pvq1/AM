package com.example.androidmaiden.domain.service

/** Checks endpoint reachability for network settings. HTTP responses carry their status text. */
interface ConnectionDiagnostics {
    suspend fun checkOnline(url: String): ConnectionCheckResult
    suspend fun checkLocal(baseUrl: String, apiKey: String): ConnectionCheckResult
}

sealed interface ConnectionCheckResult {
    data class Response(val status: String) : ConnectionCheckResult
    data class Failure(val kind: FailureKind, val detail: String?) : ConnectionCheckResult

    enum class FailureKind { CLEARTEXT_BLOCKED, CONNECTION_REFUSED, DNS, TLS, TIMEOUT, INVALID_URL, OTHER }
}
