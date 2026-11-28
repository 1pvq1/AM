package com.example.androidmaiden.platform.hardware

import com.example.androidmaiden.domain.hardware.model.*
import com.sun.management.OperatingSystemMXBean
import java.lang.management.*
import java.util.concurrent.*
import kotlin.time.*

/** Reads system and AndroidMaiden process counters without requiring elevated access. */
internal class MacResourceCounters {
    private val os = ManagementFactory.getPlatformMXBean(OperatingSystemMXBean::class.java)
    val logicalProcessors = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)

    private var lastBatteryCheck: TimeMark? = null
    private var battery: DesktopBattery? = null

    /** Samples JDK counters and RSS. The caller serializes reads on a background dispatcher. */
    fun read(): DesktopResources {
        val heap = runCatching { ManagementFactory.getMemoryMXBean().heapMemoryUsage }.getOrNull()
        if (lastBatteryCheck?.elapsedNow()?.inWholeSeconds?.let { it >= 15 } != false) {
            battery = command("/usr/bin/pmset", "-g", "batt")?.let(::parseDesktopBattery)
            lastBatteryCheck = TimeSource.Monotonic.markNow()
        }
        val rss = command("/bin/ps", "-o", "rss=", "-p", ProcessHandle.current().pid().toString())
            ?.let(::parseProcessRss)
        return DesktopResources(
            logicalProcessors,
            systemCpu = os?.cpuLoad?.takeIf { it in 0.0..1.0 },
            appCpu = os?.processCpuLoad?.takeIf { it in 0.0..1.0 },
            totalMemory = os?.totalMemorySize?.takeIf { it > 0 },
            freeMemory = os?.freeMemorySize?.takeIf { it >= 0 },
            appRss = rss,
            heapUsed = heap?.used?.takeIf { it >= 0 },
            heapMax = heap?.max?.takeIf { it > 0 },
            battery = battery
        )
    }

    /** Runs a fixed short command with limited output and a timeout. */
    private fun command(vararg arguments: String): String? = runCatching {
        val process = ProcessBuilder(*arguments).redirectErrorStream(true).start()
        try {
            if (process.waitFor(350, TimeUnit.MILLISECONDS) && process.exitValue() == 0) {
                process.inputStream.bufferedReader().use { it.readText() }
            } else null
        } finally {
            if (process.isAlive) process.destroyForcibly()
            process.inputStream.close()
            process.outputStream.close()
            process.errorStream.close()
        }
    }.getOrNull()
}

/** Converts the macOS ps RSS column from KiB to bytes. */
internal fun parseProcessRss(value: String): Long? =
    value.trim().toLongOrNull()?.takeIf { it in 1..Long.MAX_VALUE / 1024 }?.times(1024)

/** Reads the battery percentage and charge state from pmset output, if a battery is present. */
internal fun parseDesktopBattery(value: String): DesktopBattery? {
    val line = value.lineSequence().firstOrNull { '%' in it } ?: return null
    val match = Regex("""(\d{1,3})%;\s*(.*)""").find(line) ?: return null
    val percentage = match.groupValues[1].toInt().takeIf { it in 0..100 } ?: return null
    val status = match.groupValues[2].substringBefore(" present:").trim(' ', ';')
    return DesktopBattery(percentage, status)
}
