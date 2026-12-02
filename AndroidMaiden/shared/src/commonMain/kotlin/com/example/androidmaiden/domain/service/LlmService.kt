package com.example.androidmaiden.domain.service

import com.example.androidmaiden.domain.character.CharacterToolResult
import com.example.androidmaiden.domain.character.CharacterToolSession
import com.example.androidmaiden.domain.model.ChatMessage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Interface for LLM communication.
 * Module: Chat with LLM
 */
interface LlmService {
    /**
     * Sends a message to the LLM and returns a stream of response chunks.
     */
    fun generateContentStream(prompt: String, history: List<ChatMessage>): Flow<String>

    /** Streams a turn with typed visual tool results when the provider supports them. */
    fun generateTurn(
        prompt: String,
        history: List<ChatMessage>,
        tools: CharacterToolSession
    ): Flow<LlmTurnEvent> = generateContentStream(prompt, history).map { LlmTurnEvent.TextDelta(it) }

    /**
     * Fetches available models from the current provider.
     */
    suspend fun getAvailableModels(): List<String>
    
    /**
     * Validates if the current configuration (API key, URL, etc.) is working.
     */
    suspend fun validate(): Boolean
}


sealed interface LlmTurnEvent {
    data class TextDelta(val text: String) : LlmTurnEvent
    data class ToolFinished(val callId: String, val result: CharacterToolResult) : LlmTurnEvent
}
