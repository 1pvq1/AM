package com.example.androidmaiden.domain.model

import kotlinx.serialization.*

/** Custom sampling overrides for one conversation. Null sampling uses the bundle defaults. */
@Serializable
data class LocalSampling(val temperature: Double = 0.7, val topK: Int = 40, val topP: Double = 0.95, val seed: Int? = null,
    val repetitionPenalty: Float? = null, val presencePenalty: Float? = null, val frequencyPenalty: Float? = null
)

/** Persisted engine and conversation options for a model ID. */
@Serializable
data class LocalModelProfile(
    val backend: LocalBackend = LocalBackend.AUTO,
    val speculativeDecoding: Boolean = false,
    val cpuThreads: Int? = null,
    val contextTokens: Int = 4096,
    val replyTokens: Int = 512,
    val sampling: LocalSampling? = null,
    val instructionId: String? = null,
    val memoryWarningMiB: Int? = null,
    val thinking: ThinkingPreference = ThinkingPreference(),
    val preset: String? = null,
    val stallSeconds: Int = 120
) {
    /** Returns the first input error, if any, before saving a profile. */
    fun validationError(logicalProcessors: Int): String? = when {
        stallSeconds !in 15..600 -> "Set the response timeout between 15 and 600 seconds."
        cpuThreads != null && cpuThreads !in 1..logicalProcessors -> "CPU threads must be between 1 and $logicalProcessors."
        contextTokens !in contextChoices -> "Select a supported context size."
        replyTokens !in 1 until contextTokens -> "Reply tokens must be positive and below the context limit."
        sampling != null && !(sampling.temperature in 0.0..2.0 && sampling.topK > 0 &&
            sampling.topP > 0 && sampling.topP <= 1) -> "Use temperature 0–2, positive top-k, and top-p above 0 through 1."
        thinking.mode == ThinkingMode.CUSTOM && thinking.customTokens !in 1 until replyTokens ->
            "Leave room for the final answer in the reply budget."
        sampling?.repetitionPenalty?.let { it !in 0.5f..2f } == true -> "Use a repetition penalty from 0.5 to 2."
        listOfNotNull(sampling?.presencePenalty, sampling?.frequencyPenalty).any { it !in -2f..2f } ->
            "Use presence and frequency penalties from −2 to 2."
        sampling?.seed != null && sampling.seed < 0 -> "Use a nonnegative seed or leave it blank."
        memoryWarningMiB != null && memoryWarningMiB <= 0 -> "Enter a positive memory warning threshold or leave it blank."
        else -> null
    }

    companion object {
        val contextChoices = listOf(2048, 4096, 8192)
    }
}

/** Determines whether the text enters the composer or the local model's system instructions. */
@Serializable
enum class PromptPresetType { COMPOSER, INSTRUCTION }

/** A reusable named prompt with an ID that survives renaming. */
@Serializable
data class PromptPreset(val id: String, val name: String, val text: String, val type: PromptPresetType)

/** Immutable profile and resolved instruction captured at the start of a request. */
data class LocalRequestProfile(val profile: LocalModelProfile, val instruction: String? = null)

/** Local profile and preset settings persisted in one transaction. */
@Serializable
data class LocalModelConfiguration(
    val profiles: Map<String, LocalModelProfile> = emptyMap(),
    val presets: List<PromptPreset> = emptyList()
) {
    /** Resolves the selected instruction by stable ID and type. */
    fun instruction(id: String?): PromptPreset? =
        presets.firstOrNull { it.id == id && it.type == PromptPresetType.INSTRUCTION }
}
