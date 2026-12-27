package com.example.androidmaiden.domain.service

import com.example.androidmaiden.domain.model.*

interface ReplacementRuntime {
    /** Stops only the current operation when explicitly requested. */
    fun stopCurrent()

    /** Runs the trial and durable commit while holding the exclusive runtime lock. */
    suspend fun replace(profileSource: LocalAiModel, candidate: LocalAiModel, validate: suspend () -> Unit,
                        commit: suspend () -> Unit)
}
