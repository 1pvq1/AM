package com.example.androidmaiden.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class ThinkingMode { OFF, LOW, MEDIUM, HIGH, CUSTOM }

@Serializable
data class ThinkingPreference(val mode: ThinkingMode = ThinkingMode.OFF, val customTokens: Int = 128) {
    // Both reasoning and the answer consume the same output budget.
    fun tokens(reply: Int): Int = when (mode) {
        ThinkingMode.OFF -> 0
        ThinkingMode.LOW -> reply / 8
        ThinkingMode.MEDIUM -> reply / 4
        ThinkingMode.HIGH -> reply / 2
        ThinkingMode.CUSTOM -> customTokens
    }.coerceIn(0, (reply - 1).coerceAtLeast(0))
}

val LocalAiModel.supportsThinking: Boolean
    get() = name.matches(Regex("gemma-4-(E[24]B|12B)-it(-gpu)?", RegexOption.IGNORE_CASE))

enum class GenerationPreset(val label: String, val sampling: LocalSampling?) {
    BALANCED("Balanced", LocalSampling()),
    PRECISE("Precise", LocalSampling(0.2, 16, 0.85)),
    CREATIVE("Creative", LocalSampling(0.95, 64, 0.97)),
    TRANSCRIPTION("Transcription", LocalSampling(0.0, 1, 1.0)),
    CUSTOM("Custom", null)
}
