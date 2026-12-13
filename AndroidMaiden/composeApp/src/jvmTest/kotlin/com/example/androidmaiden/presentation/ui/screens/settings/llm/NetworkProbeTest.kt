package com.example.androidmaiden.presentation.ui.screens.settings.llm

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.viewModelScope
import com.example.androidmaiden.data.repository.SettingsRepository
import com.example.androidmaiden.domain.model.ChatMessage
import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class NetworkProbeTest {
    @Test
    fun isolatesTargetsAndRejectsDuplicateOrStaleChecks() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val store = object : DataStore<Preferences> {
            override val data = MutableStateFlow(emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
                transform(data.value).also { data.value = it }
        }
        val requests = mutableListOf<String>()
        var modelCalls = 0
        val llm = object : LlmService {
            override fun generateContentStream(prompt: String, history: List<ChatMessage>) = emptyFlow<String>()
            override suspend fun getAvailableModels(): List<String> {
                modelCalls++
                return emptyList()
            }
            override suspend fun validate() = true
        }
        val diagnostics = object : ConnectionDiagnostics {
            override suspend fun checkOnline(url: String): ConnectionCheckResult {
                requests += url
                if (url.contains("slow")) awaitCancellation()
                delay(20)
                return ConnectionCheckResult.Response("200 OK")
            }
            override suspend fun checkLocal(baseUrl: String, apiKey: String) = ConnectionCheckResult.Response("401 Unauthorized")
        }
        val vm = NetworkLlmSettingsViewModel(SettingsRepository(store), llm, diagnostics)
        try {
            runCurrent()
            vm.onOnlineCheckUrlChange("https://slow.test")
            vm.checkPreset(null)
            vm.checkPreset(NetworkProbe.GITHUB)
            runCurrent()
            assertEquals(NetworkProbe.presets.map { "https://${it.host}/" }, requests)
            assertTrue(NetworkProbe.presets.all { vm.uiState.value.probe(it) == ProbeState.Checking })
            advanceUntilIdle()
            assertTrue(NetworkProbe.presets.all { (vm.uiState.value.probe(it) as ProbeState.Http).success })
            vm.checkLocalLlmConnection()
            vm.checkOnlineConnection()
            runCurrent()
            vm.onOnlineCheckUrlChange("https://changed.test")
            advanceUntilIdle()
            assertEquals(ProbeState.Idle, vm.uiState.value.probe(NetworkProbe.CUSTOM))
            assertEquals(401, (vm.uiState.value.probe(NetworkProbe.LOCAL) as ProbeState.Http).code)
            assertEquals(0, modelCalls)
            vm.onOnlineCheckUrlChange("https://slow.test")
            vm.checkOnlineConnection()
            advanceUntilIdle()
            assertEquals(ConnectionCheckResult.FailureKind.TIMEOUT,
                (vm.uiState.value.probe(NetworkProbe.CUSTOM) as ProbeState.Failed).reason)
        } finally {
            vm.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }
}
