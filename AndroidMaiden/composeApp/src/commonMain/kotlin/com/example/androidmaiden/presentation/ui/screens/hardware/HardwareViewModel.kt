package com.example.androidmaiden.presentation.ui.screens.hardware

import androidx.lifecycle.viewModelScope
import com.example.androidmaiden.domain.hardware.model.*
import com.example.androidmaiden.domain.hardware.repository.*
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.models.*
import com.example.androidmaiden.data.repository.*
import com.example.androidmaiden.presentation.viewmodel.BaseViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/**
 * UI State for the Hardware Monitor screen.
 */
data class HardwareUiState(
    val telemetry: SystemResources? = null,
    val cpuUsageHistory: List<Float> = emptyList(),
    val isStressTesting: Boolean = false,
    val stressTestTimeRemainingMs: Long = 0L,
    val routing: ModelSnapshot? = null
)

/**
 * ViewModel responsible for driving state and handles operations of the Hardware Monitor screen.
 */
class HardwareViewModel(
    private val repository: HardwareRepository,
    monitor: DesktopResourceMonitor?,
    inference: LocalInferenceControls?,
    profiles: LocalModelProfiles,
    actions: ModelActions? = null
) : BaseViewModel() {

    private val _uiState = MutableStateFlow(HardwareUiState())
    val uiState: StateFlow<HardwareUiState> = _uiState.asStateFlow()

    val dispatch = actions?.snapshot
    val desktop = monitor?.let { metrics ->
        val runtime = inference?.status ?: flowOf(LocalInferenceStatus())
        combine(
            metrics.samples.runningFold(DesktopSamplingWindow()) { window, resources ->
                DesktopSamplingWindow(
                    resources,
                    (window.cpuHistory + DesktopCpuReading(resources.systemCpu, resources.appCpu))
                        .takeLast(DESKTOP_CPU_HISTORY_LIMIT)
                )
            },
            metrics.modelUsage, runtime, inference?.latestBenchmark ?: flowOf(null), profiles.configuration
        ) { window, operations, status, benchmark, configuration ->
            DesktopHardwareState(
                window.sample, operations, status, benchmark,
                configuration.profiles[status.modelId]?.memoryWarningMiB, window.cpuHistory
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(0, 0), DesktopHardwareState())
    }

    private var telemetryJob: Job? = null
    private var stressTimerJob: Job? = null

    init {
        if (desktop == null) {
            startTelemetryPolling()
            observeStressTestingState()
        }
    }

    /**
     * Start observing system resources flow.
     */
    private fun startTelemetryPolling() {
        telemetryJob?.cancel()
        telemetryJob = repository.observeSystemResources(pollIntervalMs = 1000L)
            .onEach { resources ->
                _uiState.update { state ->
                    // Calculate average CPU load across all cores
                    val avgCpuUsage = if (resources.cpuCores.isNotEmpty()) {
                        resources.cpuCores.map { it.usagePercentage }.average().toFloat()
                    } else {
                        0f
                    }

                    // Keep a sliding window of the last 30 CPU usage points
                    val updatedHistory = (state.cpuUsageHistory + avgCpuUsage).takeLast(30)
                    
                    state.copy(
                        telemetry = resources,
                        cpuUsageHistory = updatedHistory
                    )
                }
            }
            .launchIn(viewModelScope)
    }

    /**
     * Start observing repository stress test state changes.
     */
    private fun observeStressTestingState() {
        repository.isStressTesting()
            .onEach { isTesting ->
                _uiState.update { it.copy(isStressTesting = isTesting) }
                if (!isTesting) {
                    stressTimerJob?.cancel()
                    _uiState.update { it.copy(stressTestTimeRemainingMs = 0L) }
                }
            }
            .launchIn(viewModelScope)
    }

    /**
     * Triggers a CPU stress test for the specified duration.
     * @param durationMs duration of the stress test in milliseconds.
     */
    fun startStressTest(durationMs: Long) {
        repository.triggerStressTest(durationMs)
        
        // Start countdown timer for UI feedback
        stressTimerJob?.cancel()
        stressTimerJob = viewModelScope.launch {
            var remaining = durationMs
            while (remaining > 0) {
                _uiState.update { it.copy(stressTestTimeRemainingMs = remaining) }
                delay(100L)
                remaining -= 100L
            }
            _uiState.update { it.copy(stressTestTimeRemainingMs = 0L) }
        }
    }

    /**
     * Stops the CPU stress test immediately.
     */
    fun stopStressTest() {
        repository.stopStressTest()
        stressTimerJob?.cancel()
        _uiState.update { it.copy(stressTestTimeRemainingMs = 0L) }
    }

    override fun onCleared() {
        super.onCleared()
        telemetryJob?.cancel()
        stressTimerJob?.cancel()
    }
}


/** State of the real desktop monitor and the current model engine. */
data class DesktopHardwareState(
    val sample: DesktopResources? = null,
    val operations: Map<LocalInferenceActivity, ModelResourceUsage> = emptyMap(),
    val runtime: LocalInferenceStatus = LocalInferenceStatus(),
    val benchmark: CompletedLocalBenchmark? = null,
    val warningMiB: Int? = null,
    val cpuHistory: List<DesktopCpuReading> = emptyList(),
    val routing: ModelSnapshot? = null
)


/** Holds simultaneous readings so both CPU series use the same timeline. */
data class DesktopCpuReading(val system: Double?, val app: Double?)

internal const val DESKTOP_CPU_HISTORY_LIMIT = 30

/** Retains the most recent full sample and the bounded CPU history while the monitor is visible. */
private data class DesktopSamplingWindow(
    val sample: DesktopResources? = null,
    val cpuHistory: List<DesktopCpuReading> = emptyList()
)
