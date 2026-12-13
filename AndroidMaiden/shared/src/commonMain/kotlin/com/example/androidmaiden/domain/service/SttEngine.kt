package com.example.androidmaiden.domain.service

import kotlinx.coroutines.Deferred
import kotlinx.coroutines.flow.Flow

sealed interface SttAudioSource {
    data object MicrophoneStream : SttAudioSource
    data class AudioFileStream(val path: String) : SttAudioSource
}

data class SttOptions(val languageTag: String? = null, val allowPermissionPrompt: Boolean = true, val recording: Boolean = false)

data class Transcript(
    val text: String,
    val elapsedMillis: Long,
    val languageTag: String? = null,
    val confidence: Float? = null
)

enum class SttProblem { UNAVAILABLE, PERMISSION, NO_SPEECH, TIMEOUT, INPUT, RECOGNITION }

sealed interface SttEvent {
    data object Ready : SttEvent
    data object Finalizing : SttEvent
    data class Audio(val frame: WaveformFrame) : SttEvent
    data class Partial(val transcript: Transcript) : SttEvent
    data class Recorded(val input: AttachmentInput) : SttEvent
    data class Final(val transcript: Transcript) : SttEvent
    data class Failed(val problem: SttProblem) : SttEvent
}

data class VoicePreferences(
    val engine: String = "system",
    val language: String = "",
    val visualization: String = "bars",
    val translation: String = "zh-CN"
)

interface SttEngine {
    val canRecord: Boolean get() = false
    fun engines(): List<String> = if (supports(SttAudioSource.MicrophoneStream)) listOf("system") else emptyList()
    fun supports(source: SttAudioSource): Boolean
    fun recognize(source: SttAudioSource, options: SttOptions, finish: Deferred<Unit>): Flow<SttEvent>
}

fun interface TtsCoordinator {
    suspend fun stopAndAwait()
}
