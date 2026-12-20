package com.example.androidmaiden.presentation.ui.screens.settings.llm

import com.example.androidmaiden.domain.service.ConnectionCheckResult.FailureKind

enum class NetworkProbe(val title: String = "", val host: String = "") {
    GOOGLE("Google", "www.google.com"),
    HUGGING_FACE("Hugging Face", "huggingface.co"),
    CIVITAI("Civitai", "civitai.com"),
    GITHUB("GitHub", "github.com"),
    CUSTOM, LOCAL;

    companion object {
        val presets = entries.filter { it.host.isNotEmpty() }
    }
}

sealed interface ProbeState {
    data object Idle : ProbeState
    data object Checking : ProbeState
    data class Http(val code: Int, val millis: Long) : ProbeState {
        val success get() = code in 200..299
    }
    data class Failed(val reason: FailureKind, val millis: Long) : ProbeState
}

internal val ProbeState?.unsuccessful: Boolean
    get() = this is ProbeState.Failed || (this is ProbeState.Http && !success)
