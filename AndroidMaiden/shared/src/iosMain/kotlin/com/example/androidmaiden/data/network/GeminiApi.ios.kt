package com.example.androidmaiden.data.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException

actual suspend fun validateApiKey(apiKey: String): Boolean {
    if (apiKey.isBlank()) return false
    val client = HttpClient(Darwin)
    return try {
        client.get("https://generativelanguage.googleapis.com/v1beta/models") {
            header("x-goog-api-key", apiKey)
        }.status.isSuccess()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    } finally {
        client.close()
    }
}
