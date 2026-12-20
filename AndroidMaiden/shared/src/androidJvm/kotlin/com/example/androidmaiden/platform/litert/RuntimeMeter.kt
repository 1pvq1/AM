package com.example.androidmaiden.platform.litert

import com.example.androidmaiden.domain.model.*

internal interface RuntimeMeter {
    /** Samples the host around one native operation. */
    suspend fun <T> measure(activity: LocalInferenceActivity, model: LocalAiModel, block: suspend () -> T): T
}
