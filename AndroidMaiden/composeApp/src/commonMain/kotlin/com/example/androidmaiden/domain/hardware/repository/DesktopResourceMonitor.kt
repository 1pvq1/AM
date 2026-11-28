package com.example.androidmaiden.domain.hardware.repository

import com.example.androidmaiden.domain.hardware.model.*
import com.example.androidmaiden.domain.model.*
import kotlinx.coroutines.flow.*

/** Desktop resource readings shared between Hardware Monitor and local model settings. */
interface DesktopResourceMonitor {
    val logicalProcessors: Int
    val samples: Flow<DesktopResources>
    val modelUsage: StateFlow<Map<LocalInferenceActivity, ModelResourceUsage>>
}
