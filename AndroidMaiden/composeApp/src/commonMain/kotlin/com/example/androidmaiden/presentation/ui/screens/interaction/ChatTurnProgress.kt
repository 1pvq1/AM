package com.example.androidmaiden.presentation.ui.screens.interaction

import com.example.androidmaiden.data.local.ChatDraft
import com.example.androidmaiden.domain.service.*
import kotlin.time.TimeMark
import kotlin.time.TimeSource

enum class TurnPhase { DISPATCHING, PREPARING, LOADING, PROCESSING, THINKING, SEGMENTS, ASSEMBLING, STREAMING, COMPLETED }

data class ChatTurnProgress(
    val sessionId: String,
    val generation: Long,
    val model: String?,
    val replyId: Long? = null,
    val phase: TurnPhase = TurnPhase.DISPATCHING,
    val audio: AudioProcessingState? = null,
    val started: TimeMark = TimeSource.Monotonic.markNow()
) {
    fun advance(event: LlmTurnEvent): ChatTurnProgress {
        val next = when (event) {
            is LlmTurnEvent.Progress -> when (event.phase) {
                InferencePhase.LOADING -> TurnPhase.LOADING
                InferencePhase.THINKING -> if (audio == null) TurnPhase.THINKING else TurnPhase.SEGMENTS
                InferencePhase.PROCESSING -> when {
                    phase == TurnPhase.ASSEMBLING -> TurnPhase.ASSEMBLING
                    audio == null -> TurnPhase.PROCESSING
                    else -> TurnPhase.SEGMENTS
                }
                InferencePhase.ASSEMBLING -> TurnPhase.ASSEMBLING
            }
            is LlmTurnEvent.TextDelta -> if (event.text.isNotBlank()) TurnPhase.STREAMING else phase
            is LlmTurnEvent.Finished -> TurnPhase.COMPLETED
            else -> phase
        }
        return if (phase == next || phase == TurnPhase.COMPLETED) this else copy(phase = next)
    }
}

internal fun ChatDraft.clearAudio() = copy(audioInstruction = null, audioKey = null, audioIntent = null)

internal fun ChatDraft.selectAudio(key: String, intent: AudioIntent, instruction: String): ChatDraft {
    if (audioKey == key && audioIntent == intent.name) return clearAudio()
    val insert = if (intent == AudioIntent.ASK && text.isNotBlank()) null else instruction
    return copy(audioKey = key, audioIntent = intent.name, audioInstruction = insert)
}

internal fun ChatDraft.audioPrompt() = listOfNotNull(audioInstruction, text.takeIf { it.isNotBlank() }).joinToString("\n\n")
