package com.example.androidmaiden.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.androidmaiden.domain.model.AvatarArtStyle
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

class AvatarArtStylePreferenceTest {
    @Test
    fun defaultsToPixelArtAndRestoresTheSavedStyleWhenReopened() = runBlocking {
        val directory = createTempDirectory("maiden-avatar-preferences").toFile()
        val file = directory.resolve("test.preferences_pb")
        val initialScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val reopenedScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = PreferenceDataStoreFactory.create(scope = initialScope) { file }
            val settings = SettingsRepository(store)
            assertEquals(AvatarArtStyle.PIXEL_ART, settings.avatarArtStyle.first())

            store.edit { it[stringPreferencesKey("avatar_art_style")] = "future_style" }
            assertEquals(AvatarArtStyle.PIXEL_ART, settings.avatarArtStyle.first())
            settings.saveAvatarArtStyle(AvatarArtStyle.DETAILED_25D)
            initialScope.coroutineContext.job.cancelAndJoin()

            val reopenedStore = PreferenceDataStoreFactory.create(scope = reopenedScope) { file }
            val reopened = SettingsRepository(reopenedStore)
            assertEquals(AvatarArtStyle.DETAILED_25D, reopened.avatarArtStyle.first())
        } finally {
            initialScope.coroutineContext.job.cancelAndJoin()
            reopenedScope.coroutineContext.job.cancelAndJoin()
            directory.deleteRecursively()
        }
        Unit
    }
}
