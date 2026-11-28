package com.example.androidmaiden.platform.hardware

import com.example.androidmaiden.domain.hardware.model.*
import com.example.androidmaiden.domain.model.*
import java.util.concurrent.atomic.*
import kotlinx.coroutines.*
import kotlin.test.*

/** Tests handling of phase boundaries and missing platform readings. */
class JvmResourceMonitorTest {
    /** Captures fast phase boundaries and retains completion and cancellation outcomes. */
    @Test
    fun samplesAroundShortAndCancelledOperations() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val rss = AtomicLong(512L shl 20)
        val monitor = JvmResourceMonitor(scope, 10) { DesktopResources(10, appRss = rss.get()) }
        val model = LocalAiModel("gemma", "Gemma", "/models/gemma.litertlm")
        try {
            monitor.measure(LocalInferenceActivity.LOADING, model) { rss.set(2L shl 30) }
            val measured = monitor.modelUsage.value.getValue(LocalInferenceActivity.LOADING)
            assertEquals(512L shl 20, measured.baselineRss)
            assertEquals(2L shl 30, measured.peakRss)
            assertEquals(1536L shl 20, measured.rssIncrease)
            assertEquals(ModelOperationOutcome.COMPLETED, measured.outcome)

            val entered = CompletableDeferred<Unit>()
            val operation = launch {
                monitor.measure(LocalInferenceActivity.GENERATING, model) {
                    entered.complete(Unit)
                    awaitCancellation()
                }
            }
            withTimeout(5000) { entered.await() }
            operation.cancelAndJoin()
            assertEquals(
                ModelOperationOutcome.CANCELLED,
                monitor.modelUsage.value.getValue(LocalInferenceActivity.GENERATING).outcome
            )
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
        }
        Unit
    }

    /** Preserves unavailable counters and warns only above the chosen RSS threshold. */
    @Test
    fun handlesUnavailableReadingsAndAdvisoryThreshold() {
        assertNull(parseProcessRss("-1"))
        assertNull(parseDesktopBattery("Now drawing from 'AC Power'"))
        assertEquals(1024L * 1936, parseProcessRss(" 1936\n"))
        assertEquals(DesktopBattery(85, "AC attached; not charging"),
            parseDesktopBattery(" -InternalBattery-0 85%; AC attached; not charging present: true"))
        assertFalse(DesktopResources(10).exceedsMemoryWarning(1))
        assertFalse(DesktopResources(10, appRss = 1L shl 20).exceedsMemoryWarning(1))
        assertTrue(DesktopResources(10, appRss = 2L shl 20).exceedsMemoryWarning(1))
    }
}
