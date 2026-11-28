package com.example.androidmaiden.platform.litert

import androidx.datastore.preferences.core.*
import com.example.androidmaiden.data.repository.*
import com.example.androidmaiden.domain.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.io.path.*
import kotlin.test.*

/** Tests the files and settings owned by the desktop model catalog. */
class DesktopModelRepositoryTest {
    /** Selects Gallery v2 by default, then restores and reports a user file across restarts. */
    @Test
    fun restoresRegistrationsAndReportsMissingFiles() = runBlocking {
        val root = createTempDirectory("maiden-models")
        val settingsFile = (root / "test.preferences_pb").toFile()
        val gallery = (root / "gallery").createDirectories()
        val oldModel = (gallery / "gemma-old.litertlm").apply { writeText("LITERTLM") }
        val gemmaV2 = (gallery / "Gemma_4_E4B_it" / "v2").createDirectories()
            .resolve("gemma-4-E4B-it.litertlm").apply { writeText("LITERTLM") }
        val userFolder = (root / "extra models").createDirectories()
        val userFile = (userFolder / "another.litertlm").apply { writeText("LITERTLM") }
        (gallery / "model.litertlm.xnnpack_cache").writeText("LITERTLM")
        (gallery / "invalid.litertlm").writeText("garbage")
        (gallery / "alias.litertlm").createSymbolicLinkPointingTo(oldModel)
        val scanner = DesktopModelScanner(gallery)

        /** Creates a new DataStore instance with an independently owned lifetime. */
        fun settings(scope: CoroutineScope) =
            SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { settingsFile })

        val firstScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val secondScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val firstSettings = settings(firstScope)
            val repository = DesktopLocalModelRepository(scanner, firstSettings)
            assertEquals(listOf(gemmaV2.toRealPath().name, oldModel.name),
                repository.discoverLocalModels().map { it.name + ".litertlm" })
            assertTrue(assertNotNull(repository.activeModel.first()).supportsSpeculativeDecoding)
            repository.addGrantedFolderUri(userFolder.toString())
            repository.registerModelUri(userFile.toUri().toString()).getOrThrow()
            firstSettings.saveLocalBackend(LocalBackend.GPU)
            firstSettings.saveLocalSpeculativeDecoding(true)
            firstScope.coroutineContext.job.cancelAndJoin()

            val secondSettings = settings(secondScope)
            val restored = DesktopLocalModelRepository(scanner, secondSettings)
            assertEquals(3, restored.discoverLocalModels().size)
            assertEquals(userFile.toRealPath().toString(), restored.activeModel.first()?.id)
            assertEquals(LocalInferenceOptions(LocalBackend.GPU, true), secondSettings.localInferenceOptions.first())

            userFile.deleteExisting()
            restored.discoverLocalModels()
            assertNull(restored.activeModel.first())
            assertContains(assertNotNull(restored.discoveryIssue.first()), userFile.name)
            userFile.writeText("LITERTLM")
            restored.discoverLocalModels()
            assertEquals(userFile.toRealPath().toString(), restored.activeModel.first()?.id)
            assertNull(restored.discoveryIssue.first())
        } finally {
            firstScope.coroutineContext.job.cancelAndJoin()
            secondScope.coroutineContext.job.cancelAndJoin()
            root.toFile().deleteRecursively()
        }
        Unit
    }
}
