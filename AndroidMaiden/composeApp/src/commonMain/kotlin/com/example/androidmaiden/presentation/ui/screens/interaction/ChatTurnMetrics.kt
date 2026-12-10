package com.example.androidmaiden.presentation.ui.screens.interaction

import com.example.androidmaiden.domain.service.LlmUsage

data class LiveChatReply(val id: Long, val text: String)

data class ChatTurnMetrics(
    val firstTextMillis: Long? = null,
    val elapsedMillis: Long? = null,
    val usage: LlmUsage? = null,
    val contextLimit: Int? = null,
    val firstIncludedMessageId: Long? = null,
    val outputLimitReached: Boolean = false,
    val providerId: String? = null,
    val modelId: String? = null
) {
    internal val promptContextFraction: Float?
        get() {
            val prompt = usage?.promptTokens?.takeIf { it >= 0 } ?: return null
            val limit = contextLimit?.takeIf { it > 0 } ?: return null
            return (prompt.toFloat() / limit).coerceAtMost(1f)
        }
}

