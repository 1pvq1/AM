package com.example.androidmaiden.presentation.ui.screens.interaction

import com.example.androidmaiden.domain.service.ChatContentPart
import com.example.androidmaiden.domain.service.LlmTurnRequest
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
    val modelId: String? = null,
    val runtimeModel: String? = null,
    val replyLimit: Int? = null,
    val passes: Int = 0
) {
    internal val contextTokens get() = (usage?.contextUsed ?: usage?.promptTokens)?.takeIf { it >= 0 }
    internal val capacity get() = (usage?.capacity ?: contextLimit)?.takeIf { it > 0 }
    internal val contextEstimated get() = usage?.estimatedPrompt == true && usage.contextUsed == null

    internal val promptContextFraction: Float?
        get() {
            val prompt = contextTokens ?: return null
            val limit = capacity ?: return null
            return (prompt.toFloat() / limit).coerceAtMost(1f)
        }
}


/** Display fallback only. Never use a text-length estimate for trimming or cache statistics. */
internal fun LlmTurnRequest.textEstimate(outputChars: Int): LlmUsage? {
    if (outputChars == 0 || tools != null || image != null || historyImages.isNotEmpty()) return null
    val content = parts + history.flatMap { it.parts }
    if (content.any { it !is ChatContentPart.Text }) return null
    val chars = prompt.length + history.sumOf { it.message.length } +
        content.filterIsInstance<ChatContentPart.Text>().sumOf { it.value.length }
    return LlmUsage(promptTokens = (chars + 2) / 3, completionTokens = (outputChars + 2) / 3,
        estimatedPrompt = true, estimatedCompletion = true)
}
