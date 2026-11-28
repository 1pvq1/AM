package com.example.androidmaiden.platform

import com.example.androidmaiden.domain.hardware.model.*
import com.example.androidmaiden.platform.hardware.*

private val legacyCounters by lazy { MacResourceCounters() }

/** Supplies measured system information to callers of the original KMP hardware contract. */
actual fun getPlatformSystemResources(context: Any?): SystemResources {
    val resources = synchronized(legacyCounters) { legacyCounters.read() }
    val total = resources.totalMemory ?: 0
    val free = resources.freeMemory?.coerceAtMost(total) ?: 0
    return SystemResources(
        cpuCores = emptyList(),
        ramState = RamState(total - free, total, free),
        batteryState = BatteryState(
            percentage = resources.battery?.percentage?.toFloat() ?: -1f,
            temperatureCelsius = Float.NaN,
            voltageMv = -1,
            isCharging = resources.battery?.powerStatus?.startsWith("charging") == true,
            status = resources.battery?.powerStatus ?: "Unavailable"
        ),
        timestamp = System.currentTimeMillis()
    )
}
