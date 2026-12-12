package com.example.androidmaiden.domain.service

import kotlinx.coroutines.flow.Flow

const val SYSTEM_SPEECH_ENGINE = "system"

data class SpeechEngineOption(val id: String, val name: String? = null)

interface SpeechEngine {
    fun engines(): List<SpeechEngineOption>
    suspend fun open(id: String): SpeechSession
}

/** One utterance at a time. The flow emits when speech starts and completes when it ends. */
interface SpeechSession {
    fun speak(text: String): Flow<Unit>
    fun pause(): Boolean = false
    fun resume(): Boolean = false
    fun close()
}
