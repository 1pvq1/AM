package com.example.androidmaiden.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.androidmaiden.domain.model.DisplayOption
import com.example.androidmaiden.domain.model.DeveloperDisplaySettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals

class DeveloperDisplaySettingsPreferenceTest {
    @Test
    fun privacySurvivesRestartAndDisablingDiagnostics() = runBlocking {
        val directory = createTempDirectory("maiden-developer-preferences").toFile()
        val file = directory.resolve("test.preferences_pb")
        val initialScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val reopenedScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = PreferenceDataStoreFactory.create(scope = initialScope) { file }
            val settings = SettingsRepository(store)
            assertEquals(DeveloperDisplaySettings(), settings.developerDisplay.first())
            assertEquals(false, settings.miniPlayerEnabled.first())
            assertEquals(180, settings.downloadDays.first())
            settings.saveDownloadDays(365)
            settings.saveMiniPlayerEnabled(true)
            assertEquals(emptyList(), settings.recentSkills.first())
            for (id in listOf("files", "Apps", "Audio", "Apps")) settings.recordSkill(id)
            assertEquals(listOf("Apps", "Audio"), settings.recentSkills.first())
            settings.saveChatDeveloperMode(true)
            settings.saveDisplayOption(DisplayOption.PROTECT, true)
            settings.saveDisplayOption(DisplayOption.HARDWARE, false)
            settings.saveChatDeveloperMode(false)
            val saved = settings.developerDisplay.first()
            assertEquals(true, saved.privacy.enabled)
            assertEquals(false, saved.hardware)
            assertEquals(false, saved.developer)
            initialScope.coroutineContext.job.cancelAndJoin()

            val reopenedStore = PreferenceDataStoreFactory.create(scope = reopenedScope) { file }
            val reopened = SettingsRepository(reopenedStore)
            assertEquals(saved, reopened.developerDisplay.first())
            assertEquals(365, reopened.downloadDays.first())
            assertEquals(true, reopened.miniPlayerEnabled.first())
            reopened.saveMiniPlayerEnabled(false)
            assertEquals(false, reopened.miniPlayerEnabled.first())
            assertEquals(listOf("Apps", "Audio"), reopened.recentSkills.first())
            reopened.recordSkill(null)
            assertEquals(emptyList(), reopened.recentSkills.first())
        } finally {
            initialScope.coroutineContext.job.cancelAndJoin()
            reopenedScope.coroutineContext.job.cancelAndJoin()
            directory.deleteRecursively()
        }
        Unit
    }
}
