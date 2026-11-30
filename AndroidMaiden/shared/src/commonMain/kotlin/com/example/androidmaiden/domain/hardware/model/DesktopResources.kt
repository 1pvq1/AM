package com.example.androidmaiden.domain.hardware.model

import com.example.androidmaiden.domain.model.*

/** Measured system and process readings. Null represents an unavailable counter. */
data class DesktopResources(
    val logicalProcessors: Int,
    val systemCpu: Double? = null,
    val appCpu: Double? = null,
    val totalMemory: Long? = null,
    val freeMemory: Long? = null,
    val appRss: Long? = null,
    val heapUsed: Long? = null,
    val heapMax: Long? = null,
    val battery: DesktopBattery? = null
) {
    /** Checks the advisory process RSS threshold against the current sample. */
    fun exceedsMemoryWarning(thresholdMiB: Int?): Boolean =
        appRss != null && thresholdMiB != null && appRss > thresholdMiB * 1024L * 1024L
}

/** Battery charge and power source reported by macOS. */
data class DesktopBattery(val percentage: Int, val powerStatus: String)

/** Completion status for a recorded native operation. */
enum class ModelOperationOutcome { RUNNING, COMPLETED, CANCELLED, FAILED }

/** App RSS sampled around one operation in the in-process model runtime. */
data class ModelResourceUsage(
    val modelName: String,
    val activity: LocalInferenceActivity,
    val baselineRss: Long?,
    val peakRss: Long?,
    val elapsedSeconds: Double,
    val outcome: ModelOperationOutcome
) {
    /** Returns the measured rise over the phase's baseline. */
    val rssIncrease: Long? get() = baselineRss?.let { baseline -> peakRss?.minus(baseline) }
}
