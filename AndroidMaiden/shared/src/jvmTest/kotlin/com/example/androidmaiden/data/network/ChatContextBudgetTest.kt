package com.example.androidmaiden.data.network

import com.example.androidmaiden.domain.model.ChatMessage
import com.example.androidmaiden.domain.model.Sender
import com.example.androidmaiden.domain.service.LlmService
import com.example.androidmaiden.domain.service.LlmTurnRequest
import com.example.androidmaiden.domain.service.fitContext
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class ChatContextBudgetTest {
    @Test
    fun reservesOutputAndDropsWholeOldestTurnsOnlyWhenCountsAreAvailable() = runBlocking {
        val history = listOf(
            ChatMessage("old prompt", Sender.USER, id = 1),
            ChatMessage("old reply", Sender.CHARACTER, id = 2),
            ChatMessage("recent prompt", Sender.USER, id = 3),
            ChatMessage("recent reply", Sender.CHARACTER, id = 4)
        )
        val request = LlmTurnRequest("Next", history)
        val exact = provider(countsAvailable = true).fitContext(request, contextLimit = 40, replyReserve = 10)
        assertTrue(exact.trimmed)
        assertEquals(listOf(3L, 4L), exact.request.history.map { it.id })
        assertEquals(10, exact.request.maxReplyTokens)

        val unavailable = provider(countsAvailable = false).fitContext(request, contextLimit = 40, replyReserve = 10)
        assertFalse(unavailable.trimmed)
        assertEquals(request, unavailable.request)
    }

    private fun provider(countsAvailable: Boolean) = object : LlmService {
        override fun generateContentStream(prompt: String, history: List<ChatMessage>) = emptyFlow<String>()
        override suspend fun getAvailableModels() = emptyList<String>()
        override suspend fun validate() = true
        override suspend fun countPromptTokens(request: LlmTurnRequest): Int? =
            if (countsAvailable) request.history.size * 10 + 5 else null
    }
}

