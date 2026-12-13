package com.example.androidmaiden.domain.model

import kotlinx.serialization.*

/** Backend preference for on-device inference. */
@Serializable
enum class LocalBackend { AUTO, CPU, GPU }

/** Persisted settings for the desktop inference engine. */
data class LocalInferenceOptions(
    val backend: LocalBackend = LocalBackend.AUTO,
    val speculativeDecoding: Boolean = false
)

/** The operation currently using the local engine. */
enum class LocalInferenceActivity { IDLE, LOADING, GENERATING, BENCHMARKING }

/** Actual engine state and any fallback notice. */
data class LocalInferenceStatus(
    val activity: LocalInferenceActivity = LocalInferenceActivity.IDLE,
    val backend: LocalBackend? = null,
    val modelId: String? = null,
    val notice: String? = null,
    val modelName: String? = null,
    val encoders: Set<com.example.androidmaiden.domain.service.ChatAttachmentKind> = emptySet()
)

/** Native timings for a single benchmark turn. A null load time means the engine was reused. */
data class LocalBenchmarkResult(
    val backend: LocalBackend,
    val speculativeDecoding: Boolean,
    val initializationSeconds: Double?,
    val firstTokenSeconds: Double,
    val prefillTokens: Int,
    val decodeTokens: Int,
    val prefillTokensPerSecond: Double,
    val decodeTokensPerSecond: Double
)


/** Identifies a completed benchmark and its engine configuration. */
data class CompletedLocalBenchmark(
    val modelId: String,
    val modelName: String,
    val contextTokens: Int,
    val cpuThreads: Int?,
    val result: LocalBenchmarkResult
)
