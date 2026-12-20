package com.example.androidmaiden.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.androidmaiden.domain.model.FileHeaderPosition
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

class FileHeaderPositionPreferenceTest {
    @Test
    fun defaultsToStartAndRestoresTheSavedPositionWhenReopened() = runBlocking {
        val directory = createTempDirectory("maiden-header-preferences").toFile()
        val file = directory.resolve("test.preferences_pb")
        val initialScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val reopenedScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = PreferenceDataStoreFactory.create(scope = initialScope) { file }
            val settings = SettingsRepository(store)
            assertEquals(FileHeaderPosition.START, settings.controlAppearanceConfig.first().fileHeaderPosition)

            store.edit { it[stringPreferencesKey("file_header_position")] = "unknown" }
            assertEquals(FileHeaderPosition.START, settings.controlAppearanceConfig.first().fileHeaderPosition)
            settings.saveFileHeaderPosition(FileHeaderPosition.END)
            initialScope.coroutineContext.job.cancelAndJoin()

            val reopenedStore = PreferenceDataStoreFactory.create(scope = reopenedScope) { file }
            val reopened = SettingsRepository(reopenedStore)
            assertEquals(FileHeaderPosition.END, reopened.controlAppearanceConfig.first().fileHeaderPosition)
        } finally {
            initialScope.coroutineContext.job.cancelAndJoin()
            reopenedScope.coroutineContext.job.cancelAndJoin()
            directory.deleteRecursively()
        }
        Unit
    }
}
