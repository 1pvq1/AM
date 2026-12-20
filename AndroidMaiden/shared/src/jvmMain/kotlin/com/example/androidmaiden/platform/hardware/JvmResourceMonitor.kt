package com.example.androidmaiden.platform.hardware

import com.example.androidmaiden.domain.hardware.model.*
import com.example.androidmaiden.domain.hardware.repository.*
import com.example.androidmaiden.domain.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.*
import kotlin.time.*

/** Shares periodic sampling and retains the latest measurement for each model activity. */
internal class JvmResourceMonitor(
    scope: CoroutineScope,
    override val logicalProcessors: Int,
    private val read: () -> DesktopResources
) : DesktopResourceMonitor, com.example.androidmaiden.platform.litert.RuntimeMeter {
    private data class Sample(val takenAt: Long, val resources: DesktopResources)

    private val samplingLock = Mutex()
    private val usage = MutableStateFlow<Map<LocalInferenceActivity, ModelResourceUsage>>(emptyMap())
    override val modelUsage = usage.asStateFlow()
    private val readings = flow {
        while (currentCoroutineContext().isActive) {
            emit(sample())
            delay(1000)
        }
    }.shareIn(scope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), replay = 1)
    override val samples = readings.map { it.resources }

    /** Records start and finish even if the operation ends before the next periodic sample. */
    override suspend fun <T> measure(
        activity: LocalInferenceActivity,
        model: LocalAiModel,
        block: suspend () -> T
    ): T = coroutineScope {
        val baseline = sample()
        val started = TimeSource.Monotonic.markNow()
        usage.update {
            it + (activity to ModelResourceUsage(
                model.name, activity, baseline.resources.appRss, baseline.resources.appRss,
                0.0, ModelOperationOutcome.RUNNING
            ))
        }
        val polling = launch {
            readings.filter { it.takenAt >= baseline.takenAt }.collect { reading ->
                updateUsage(activity, reading, started, ModelOperationOutcome.RUNNING)
            }
        }
        var outcome = ModelOperationOutcome.FAILED
        try {
            block().also { outcome = ModelOperationOutcome.COMPLETED }
        } catch (cancelled: CancellationException) {
            outcome = ModelOperationOutcome.CANCELLED
            throw cancelled
        } finally {
            withContext(NonCancellable) {
                polling.cancelAndJoin()
                updateUsage(activity, sample(), started, outcome)
            }
        }
    }

    /** Serializes manual and periodic counter reads on the IO dispatcher. */
    private suspend fun sample(): Sample = withContext(Dispatchers.IO) {
        samplingLock.withLock {
            val resources = runCatching(read).getOrElse { DesktopResources(logicalProcessors) }
            Sample(System.nanoTime(), resources)
        }
    }

    /** Updates peak RSS and timing with the latest sample for the operation. */
    private fun updateUsage(
        activity: LocalInferenceActivity,
        sample: Sample,
        started: TimeMark,
        outcome: ModelOperationOutcome
    ) {
        usage.update { previous ->
            val summary = previous.getValue(activity)
            val peak = listOfNotNull(summary.peakRss, sample.resources.appRss).maxOrNull()
            previous + (activity to summary.copy(
                peakRss = peak,
                elapsedSeconds = started.elapsedNow().toDouble(DurationUnit.SECONDS),
                outcome = outcome
            ))
        }
    }
}
