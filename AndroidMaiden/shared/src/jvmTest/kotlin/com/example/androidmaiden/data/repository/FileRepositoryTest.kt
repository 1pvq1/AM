package com.example.androidmaiden.data.repository

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.example.androidmaiden.data.local.AppDatabase
import com.example.androidmaiden.data.local.AppDatabase_Impl
import com.example.androidmaiden.data.local.FileMetadata
import com.example.androidmaiden.data.local.FileTagXRef
import com.example.androidmaiden.data.local.Tag
import com.example.androidmaiden.domain.model.FileItem
import com.example.androidmaiden.domain.model.StorageLocationInfo
import com.example.androidmaiden.domain.service.FileProvider
import com.example.androidmaiden.domain.service.FileSystemScanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class FileRepositoryTest {
    @Test
    fun overlappingRequestsShareTheActiveScanAndFailureAllowsRetry() = runTest {
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val database = createDatabase()
        try {
            val scanner = ControlledScanner()
            val repository = FileRepository(database.fileMetadataDao(), scanner, fileProvider, scope)

            repository.startIncrementalSync()
            repository.startIncrementalSync()
            assertTrue(repository.isSyncing.value)
            runCurrent()
            assertEquals(1, scanner.calls)

            repository.startIncrementalSync()
            runCurrent()
            assertEquals(1, scanner.calls)
            scanner.finished.send(Result.failure(IllegalStateException("scan failed")))
            runCurrent()
            assertFalse(repository.isSyncing.value)

            repository.startIncrementalSync()
            runCurrent()
            assertEquals(2, scanner.calls)
            scanner.finished.send(Result.success(Unit))
            runCurrent()
            assertFalse(repository.isSyncing.value)
        } finally {
            scope.cancel()
            database.close()
        }
    }

    @Test
    fun cancellationBeforeLaunchReleasesTheScanSlot() = runTest {
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val database = createDatabase()
        try {
            val scanner = ControlledScanner()
            val repository = FileRepository(database.fileMetadataDao(), scanner, fileProvider, scope)

            repository.startIncrementalSync()
            assertTrue(repository.isSyncing.value)
            scope.cancel()
            runCurrent()

            assertEquals(0, scanner.calls)
            assertFalse(repository.isSyncing.value)
        } finally {
            scope.cancel()
            database.close()
        }
    }

    @Test
    fun folderListingKeepsUnindexedFilesAndLoadsTagsAcrossBatchesInFileOrder() = runTest {
        val database = createDatabase()
        try {
            val files = List(502) { index ->
                FileMetadata("/test/$index", "$index", false, 0L, 1L, "/test")
            }
            val dao = database.fileMetadataDao()
            dao.upsertFiles(listOf(files.first(), files.last()))
            dao.insertTag(Tag(1, "First", "#FFFFFF"))
            dao.insertTag(Tag(2, "Second", "#000000"))
            dao.insertFileTagXRef(FileTagXRef(files.first().path, 2))
            dao.insertFileTagXRef(FileTagXRef(files.first().path, 1))
            dao.insertFileTagXRef(FileTagXRef(files.last().path, 2))
            val repository = FileRepository(
                dao, ControlledScanner(), TestFileProvider(files.map { it.toDomain() }), backgroundScope
            )

            val listing = repository.getRealTimeFilesWithTags("/test").first()

            assertEquals(files.map { it.path }, listing.map { it.file.path })
            assertEquals(listOf(1L, 2L), listing.first().tags.map { it.id })
            assertTrue(listing[1].tags.isEmpty())
            assertEquals(listOf(2L), listing.last().tags.map { it.id })
        } finally {
            database.close()
        }
    }

    private fun createDatabase() = Room.inMemoryDatabaseBuilder<AppDatabase>(factory = ::AppDatabase_Impl)
        .setDriver(BundledSQLiteDriver())
        .build()

    private class ControlledScanner : FileSystemScanner {
        val finished = Channel<Result<Unit>>(Channel.UNLIMITED)
        var calls = 0
            private set

        override suspend fun syncRoot() {
            calls++
            finished.receive().getOrThrow()
        }

        override suspend fun stopSync() = Unit
        override fun getScannedPath() = "/test"
        override suspend fun deleteFile(path: String) = error("Unexpected delete")
        override suspend fun renameFile(oldPath: String, newName: String) = error("Unexpected rename")
        override suspend fun moveFile(sourcePath: String, targetPath: String) = error("Unexpected move")
    }

    private val fileProvider = TestFileProvider()

    private class TestFileProvider(private val files: List<FileItem> = emptyList()) : FileProvider {
        override fun listFiles(path: String): List<FileItem> = files
        override fun getRootPath() = "/test"
        override fun getStorageLocationInfo() = StorageLocationInfo("Test", getRootPath())
        override fun getStorageLocations() = listOf(getStorageLocationInfo())
    }
}
