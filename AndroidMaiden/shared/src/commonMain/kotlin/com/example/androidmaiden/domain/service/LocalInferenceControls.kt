package com.example.androidmaiden.domain.service

import com.example.androidmaiden.domain.model.*
import kotlinx.coroutines.flow.*

/** Optional runtime controls exposed by platforms with native local text inference. */
interface LocalInferenceControls {
    val status: StateFlow<LocalInferenceStatus>
    val latestBenchmark: StateFlow<CompletedLocalBenchmark?>

    /** Validates the request and reports the routed profile before chat commits its draft. */
    suspend fun preflight(model: LocalAiModel, request: LlmTurnRequest): LocalModelProfile? = null

    /** Prepares the selected model without generating text or running a benchmark. */
    suspend fun initialize(model: LocalAiModel): Result<Unit>

    /** Runs the fixed prompt and returns native measurements for the selected configuration. */
    suspend fun benchmark(model: LocalAiModel): LocalBenchmarkResult

    /** Releases the loaded model after outstanding work has finished. */
    suspend fun unload()
}

/** Opens platform model pickers for paths the user chooses to register. */
interface LocalModelFilePicker {
    /** Selects a LiteRT-LM file or returns null when dismissed. */
    suspend fun pickModel(): String?
}
