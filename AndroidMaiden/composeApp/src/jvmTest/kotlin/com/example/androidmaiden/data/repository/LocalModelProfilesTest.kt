package com.example.androidmaiden.data.repository

import androidx.datastore.preferences.core.*
import com.example.androidmaiden.domain.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.io.path.*
import kotlin.test.*

/** Exercises persisted profiles and presets against the real DataStore implementation. */
class LocalModelProfilesTest {
    /** Restores model-specific options and atomically deletes all instruction references. */
    @Test
    fun restoresIsolatedProfilesAndClearsDeletedInstructions() = runBlocking {
        val directory = createTempDirectory("maiden-profile-test")
        val path = (directory / "test.preferences_pb").toFile()
        val firstScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val secondScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val firstStore = PreferenceDataStoreFactory.create(scope = firstScope) { path }
            val settings = SettingsRepository(firstStore)
            settings.saveLocalBackend(LocalBackend.GPU)
            settings.saveLocalSpeculativeDecoding(true)
            firstStore.edit { it[stringPreferencesKey("app_icon")] = "PIXEL_BACKGROUND" }
            assertEquals(AppIcon.ORIGINAL, settings.appIcon.first())
            settings.saveAppIcon(AppIcon.KMP)
            val first = LocalModelProfiles(firstStore, settings)
            assertEquals(LocalBackend.GPU, first.snapshot("new").profile.backend)
            assertTrue(first.snapshot("new").profile.speculativeDecoding)

            first.savePreset(null, "Concise", "Reply briefly.", PromptPresetType.INSTRUCTION)
            val preset = first.configuration.first().presets.single()
            first.saveProfile("one", LocalModelProfile(
                backend = LocalBackend.CPU, cpuThreads = 2, contextTokens = 2048,
                replyTokens = 256, instructionId = preset.id, memoryWarningMiB = 1024
            ), 10)
            first.saveProfile("two", LocalModelProfile(instructionId = preset.id), 10)
            assertFailsWith<IllegalArgumentException> {
                first.saveProfile("one", LocalModelProfile(cpuThreads = 11, replyTokens = 4096), 10)
            }
            firstScope.coroutineContext.job.cancelAndJoin()

            val restoredStore = PreferenceDataStoreFactory.create(scope = secondScope) { path }
            val restoredSettings = SettingsRepository(restoredStore)
            val restored = LocalModelProfiles(restoredStore, restoredSettings)
            assertEquals(AppIcon.KMP, restoredSettings.appIcon.first())
            assertEquals(2, restored.snapshot("one").profile.cpuThreads)
            assertEquals(4096, restored.snapshot("two").profile.contextTokens)
            assertEquals("Reply briefly.", restored.snapshot("one").instruction)
            restored.deletePreset(preset.id)
            val final = restored.configuration.first()
            assertTrue(final.presets.isEmpty())
            assertTrue(final.profiles.values.all { it.instructionId == null })
            assertNull(restored.snapshot("one").instruction)
        } finally {
            firstScope.coroutineContext.job.cancelAndJoin()
            secondScope.coroutineContext.job.cancelAndJoin()
            directory.toFile().deleteRecursively()
        }
        Unit
    }
}
