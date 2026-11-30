package com.example.androidmaiden.presentation.ui.screens.settings.llm

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.viewModelScope
import com.example.androidmaiden.data.repository.SettingsRepository
import com.example.androidmaiden.domain.model.ChatMessage
import com.example.androidmaiden.domain.service.ConnectionCheckResult
import com.example.androidmaiden.domain.service.ConnectionDiagnostics
import com.example.androidmaiden.domain.service.LlmService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull

@OptIn(ExperimentalCoroutinesApi::class)
class NetworkLlmSettingsViewModelTest {
    @Test
    fun successfulMobileCheckRefreshesModels() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val settings = SettingsRepository(object : DataStore<Preferences> {
            override val data = MutableStateFlow<Preferences>(emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                transform(data.value).also { data.value = it }
        })
        var calls = 0
        val llm = object : LlmService {
            override fun generateContentStream(prompt: String, history: List<ChatMessage>) = emptyFlow<String>()
            override suspend fun getAvailableModels(): List<String> {
                calls++
                return listOf("local-model")
            }
            override suspend fun validate() = true
        }
        val diagnostics = object : ConnectionDiagnostics {
            override suspend fun checkOnline(url: String): ConnectionCheckResult = error("Unexpected online check")
            override suspend fun checkLocal(baseUrl: String, apiKey: String): ConnectionCheckResult {
                assertEquals("http://localhost:1234/v1", baseUrl)
                assertEquals("example-key", apiKey)
                return ConnectionCheckResult.Response("200 OK")
            }
        }
        val model = NetworkLlmSettingsViewModel(settings, llm, diagnostics)
        try {
            model.onLocalApiKeyChange("example-key")
            runCurrent()
            model.checkLocalLlmConnection()
            runCurrent()

            assertEquals(1, calls)
            assertContains(model.uiState.value.localLlmStatus, "200 OK")
            assertFalse(model.uiState.value.isCheckingLocalLlm)
            assertContains(assertNotNull(settings.modelConfigsJson.first()), "local-model")
        } finally {
            model.viewModelScope.cancel()
            runCurrent()
            Dispatchers.resetMain()
        }
    }
}
