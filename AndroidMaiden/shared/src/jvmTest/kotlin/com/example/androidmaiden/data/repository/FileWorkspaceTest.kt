@file:OptIn(kotlin.time.ExperimentalTime::class)
package com.example.androidmaiden.data.repository

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.example.androidmaiden.core.experimental.time.SystemTimeProvider
import com.example.androidmaiden.data.local.*
import com.example.androidmaiden.domain.model.FileItem
import com.example.androidmaiden.domain.model.StorageLocationInfo
import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlin.test.*

class FileWorkspaceTest {
    @Test
    fun discoversNewDirectoriesAndPreservesOnlyUnverifiedOrTaggedRowsAsAppropriate() = fixture { dao, storage, indexer, _ ->
        storage.put("/internal/new", directory = true)
        storage.put("/internal/new/document")
        storage.put("/internal/restricted", directory = true)
        storage.put("/internal/restricted/old")
        indexer.refresh()
        assertEquals("Ready", dao.scanDirectory("/internal/new")?.state)
        assertNotNull(dao.metadata("/internal/new/document"))
        dao.insertTag(Tag(1, "Saved", "#000000"))
        dao.addExistingTags("/internal/new/document", listOf(1))

        storage.unreadable.add("/internal/restricted")
        storage.files.remove("/internal/new/document")
        storage.put("/internal/neighbor")
        indexer.refresh()
        assertNotNull(dao.metadata("/internal/restricted/old"))
        assertEquals("Restricted", dao.scanDirectory("/internal/restricted")?.state)
        assertNotNull(dao.metadata("/internal/neighbor"))
        assertNull(dao.metadata("/internal/new/document"))
        assertEquals(listOf(1L), dao.tagIds("/internal/new/document"))
    }

    @Test
    fun recordsRawCountsAndKeepsTheLastSuccessfulSnapshotAfterPartialReads() = fixture { dao, storage, indexer, _ ->
        val path = "/internal/folder"
        storage.put(path, directory = true)
        storage.put("$path/.hidden")
        indexer.refreshSubtree(path)
        val verified = assertNotNull(dao.scanDirectory(path))
        assertEquals(1, verified.verifiedEntries)
        assertEquals("Ready", verified.state)

        storage.files.remove("$path/.hidden")
        storage.partial.add(path)
        indexer.refreshSubtree(path)
        val partial = assertNotNull(dao.scanDirectory(path))
        assertEquals("Partial", partial.state)
        assertEquals("IncompleteListing", partial.reason)
        assertEquals(verified.lastSuccessfulAt, partial.lastSuccessfulAt)
        assertEquals(1, partial.verifiedEntries)
        assertNotNull(dao.metadata("$path/.hidden"))

        dao.saveScanRun(FileScanRun("lost-run", path, true, 19, null, "Running"))
        FileIndexer(dao, storage, SystemTimeProvider(), FileStorageCoordinator()).recoverInterrupted()
        assertEquals("Interrupted", dao.observeScanRuns().first().single { it.id == "lost-run" }.state)
    }

    @Test
    fun prunesOldDescendantsWhenACompleteListingShowsAFileInPlaceOfADirectory() = fixture { dao, storage, indexer, _ ->
        val replaced = "/internal/replaced"
        val removed = "$replaced/old.txt"
        storage.put(replaced, directory = true)
        storage.put(removed)
        indexer.refresh()

        storage.files.remove(removed)
        storage.put(replaced)
        indexer.refresh()

        assertFalse(assertNotNull(dao.metadata(replaced)).isDirectory)
        assertNull(dao.metadata(removed))
        assertNull(dao.scanDirectory(replaced))
    }

    @Test
    fun recoversVerifiedMoveAfterSourceRemovalBeforeRoomCommit() = fixture { dao, storage, indexer, workspace ->
        val from = "/internal/note"
        val to = "/sd/note"
        val source = storage.put(from)
        workspace.stage(from)
        val destination = storage.put(to)
        storage.remove(from, source.stamp)
        val batch = FileOperation("verified", FileOperationKind.Move.name, 1)
        dao.beginOperation(batch, listOf(FileOperationItem("part", batch.id, from, to, source.stamp,
            destination.stamp, null, null, "RemovingSource", null, "", "", "")))

        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        try {
            val resumed = FileWorkspaceRepository(dao, storage, SystemTimeProvider(), scope, FileStorageCoordinator(), indexer)
            idle(resumed)
            assertEquals("Succeeded", dao.operationItems(batch.id).single().state)
            assertEquals(to, dao.metadata(to)?.path)
            assertTrue(dao.stagedFiles().isEmpty())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun batchesTagAddsAndRemovalsAndRestoresAssignmentsOnUndo() = fixture { dao, storage, indexer, workspace ->
        val path = "/internal/report.txt"
        storage.put(path)
        indexer.refresh()
        for (id in 1L..4L) dao.insertTag(Tag(id, "Tag $id", "#000000"))
        dao.addExistingTags(path, listOf(1, 2))
        workspace.stage(path)
        workspace.changeTags(setOf(3, 4), setOf(1, 2))
        idle(workspace)
        assertEquals(setOf(3L, 4L), dao.observeFilesWithTags("/internal").first().single().tags.map { it.id }.toSet())
        val operation = workspace.history.first().single()

        workspace.undo(operation.operation.id)
        idle(workspace)
        assertEquals(listOf(1L, 2L), dao.tagIds(path))
        assertEquals("Undone", dao.operationItems(operation.operation.id).single().state)
    }

    @Test
    fun crossVolumeMoveCopiesTagsAndRestoresOverwrittenBytesAndAssignments() = fixture { dao, storage, _, workspace ->
        val from = "/internal/report.txt"
        val to = "/sd/report.txt"
        storage.put(from, contents = "source")
        storage.put(to, contents = "original")
        dao.insertTag(Tag(1, "Source", "#000000"))
        dao.insertTag(Tag(2, "Destination", "#ffffff"))
        dao.addExistingTags(from, listOf(1))
        dao.addExistingTags(to, listOf(2))
        workspace.stage(from)
        val review = workspace.review("/sd")
        workspace.transfer(FileOperationKind.Move, review,
            mapOf(from to FileConflictDecision(FileConflictPolicy.Overwrite, review.conflicts.single().stamp)))
        idle(workspace)
        assertNull(storage.files[from])
        assertEquals("source", storage.files[to]?.contents)
        assertEquals(listOf(1L), dao.tagIds(to))
        assertTrue(dao.stagedFiles().isEmpty())

        val operation = workspace.history.first().first()
        assertNotNull(operation.items.single().backupStamp)
        workspace.undo(operation.operation.id)
        idle(workspace)
        assertEquals("source", storage.files[from]?.contents)
        assertEquals("original", storage.files[to]?.contents)
        assertEquals(listOf(1L), dao.tagIds(from))
        assertEquals(listOf(2L), dao.tagIds(to))
        assertTrue(storage.backups.isNotEmpty())
    }

    @Test
    fun keepsSkippedItemsAndDoesNotUndoAnExternallyModifiedDestination() = fixture { dao, storage, _, workspace ->
        val from = "/internal/report.txt"
        storage.put(from)
        storage.put("/sd/report.txt")
        storage.put("/sd/report (1).txt")
        workspace.stage(from)
        workspace.transfer(FileOperationKind.Copy, workspace.review("/sd"), emptyMap())
        idle(workspace)
        assertEquals("Name already exists", dao.stagedFiles().single().issue)

        workspace.transfer(FileOperationKind.Copy, workspace.review("/sd"),
            mapOf(from to FileConflictDecision(FileConflictPolicy.KeepBoth, null)))
        idle(workspace)
        val path = "/sd/report (2).txt"
        assertNotNull(storage.files[path])
        val operation = workspace.history.first().first { row -> row.items.any { it.destination == path } }
        storage.put(path, contents = "outside edit")
        workspace.undo(operation.operation.id)
        idle(workspace)
        assertEquals("outside edit", storage.files[path]?.contents)
        assertEquals("UndoConflict", dao.operationItems(operation.operation.id).single().state)
    }

    @Test
    fun unavailableDestinationRecordsAFailureForEachStagedFile() = fixture { dao, storage, _, workspace ->
        val sources = listOf("/internal/first.txt", "/internal/second.txt")
        for (path in sources) {
            storage.put(path)
            workspace.stage(path)
        }
        val review = workspace.review("/sd")
        storage.files.remove("/sd")
        workspace.transfer(FileOperationKind.Move, review, emptyMap())
        idle(workspace)

        assertEquals(sources.toSet(), dao.stagedFiles().map { it.path }.toSet())
        assertTrue(dao.stagedFiles().all { it.issue == "Destination folder changed or is unavailable" })
        assertTrue(workspace.history.first().single().items.all { it.state == "Failed" })
        assertTrue(sources.all { it in storage.files })
    }

    @Test
    fun lowSpaceFailureLeavesTheSourceStagedAndLetsTheNextItemFinish() = fixture { dao, storage, _, workspace ->
        val first = "/internal/first.txt"
        val second = "/internal/second.txt"
        storage.put(first)
        storage.put(second)
        workspace.stage(first)
        workspace.stage(second)
        storage.fullDestinations.add("/sd/first.txt")

        workspace.transfer(FileOperationKind.Move, workspace.review("/sd"), emptyMap())
        idle(workspace)

        assertNotNull(storage.files[first])
        assertNull(storage.files["/sd/first.txt"])
        assertNull(storage.files[second])
        assertNotNull(storage.files["/sd/second.txt"])
        assertEquals("Not enough free storage", dao.stagedFiles().single().issue)
        assertEquals(setOf("NeedsReview", "Succeeded"), workspace.history.first().single().items.map { it.state }.toSet())
    }

    @Test
    fun interruptedPublicationPreservesBothFilesAndRequiresReview() = fixture { dao, storage, indexer, workspace ->
        val from = "/internal/note"
        val to = "/sd/note"
        val identity = storage.put(from)
        workspace.stage(from)
        storage.put(to)
        val batch = FileOperation("interrupted", FileOperationKind.Move.name, 1)
        dao.beginOperation(batch, listOf(FileOperationItem("part", batch.id, from, to, identity.stamp,
            null, null, null, "Writing", null, "", "", "")))

        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        try {
            val work = FileWorkspaceRepository(dao, storage, SystemTimeProvider(), scope, FileStorageCoordinator(), indexer)
            idle(work)
            assertEquals("NeedsReview", dao.operationItems(batch.id).single().state)
            assertNotNull(storage.files[from])
            assertNotNull(storage.files[to])
            assertEquals(from, dao.stagedFiles().single().path)
        } finally {
            scope.cancel()
        }
    }

    private fun fixture(block: suspend (FileMetadataDao, FakeStorage, FileIndexer, FileWorkspaceRepository) -> Unit) = runBlocking {
        val database = Room.inMemoryDatabaseBuilder<AppDatabase>(factory = ::AppDatabase_Impl)
            .setDriver(BundledSQLiteDriver()).build()
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        try {
            val dao = database.fileMetadataDao()
            val storage = FakeStorage()
            val coordinator = FileStorageCoordinator()
            val clock = SystemTimeProvider()
            val indexer = FileIndexer(dao, storage, clock, coordinator)
            val workspace = FileWorkspaceRepository(dao, storage, clock, scope, coordinator, indexer)
            idle(workspace)
            block(dao, storage, indexer, workspace)
        } finally {
            scope.cancel()
            database.close()
        }
    }

    private suspend fun idle(workspace: FileWorkspaceRepository) {
        withTimeout(5_000) { workspace.busy.first { !it } }
    }

    private class FakeStorage : FileStorage {
        data class Record(val identity: FileIdentity, val contents: String)

        val files = mutableMapOf<String, Record>()
        val backups = mutableMapOf<String, Record>()
        val unreadable = mutableSetOf<String>()
        val partial = mutableSetOf<String>()
        val fullDestinations = mutableSetOf<String>()
        private var next = 0

        init {
            put("/internal", directory = true)
            put("/sd", directory = true)
        }

        fun put(path: String, contents: String = "test bytes", directory: Boolean = false): FileIdentity {
            val id = ++next
            val entry = FileItem(path, path.substringAfterLast('/'), directory, id.toLong(),
                if (directory) 0L else contents.length.toLong(), path.substringBeforeLast('/'))
            val key = "${path.split('/')[1]}:$id"
            val identity = FileIdentity(entry, "$key:$id", key)
            files[path] = Record(identity, contents)
            return identity
        }

        override suspend fun volumes() = listOf(StorageLocationInfo("Phone", "/internal"), StorageLocationInfo("SD", "/sd", true))

        override suspend fun list(path: String): DirectoryListing =
            when {
                path in unreadable -> DirectoryListing(FileAccess.Restricted)
                path in partial -> DirectoryListing(FileAccess.Partial, issue = DirectoryIssue.IncompleteListing)
                else -> DirectoryListing(FileAccess.Ready, files.values.map { it.identity.file }.filter { it.parentPath == path })
            }

        override suspend fun identify(path: String) = files[path]?.identity

        override suspend fun backup(path: String, expected: String, key: String): String {
            val original = requireRecord(path, expected)
            backups[key] = original
            return original.identity.stamp
        }

        override suspend fun backupIdentity(key: String) = backups[key]?.identity?.stamp

        override suspend fun copy(source: String, expected: String, destination: String): FileIdentity {
            if (destination in fullDestinations) throw FileStorageException(FileAccess.Error, "Not enough free storage")
            check(destination !in files)
            return put(destination, requireRecord(source, expected).contents)
        }

        override suspend fun restore(key: String, expected: String, destination: String): FileIdentity {
            val record = requireNotNull(backups[key])
            check(record.identity.stamp == expected && destination !in files)
            return put(destination, record.contents)
        }

        override suspend fun remove(path: String, expected: String) {
            requireRecord(path, expected)
            files.remove(path)
        }

        override suspend fun discardBackup(key: String) { backups.remove(key) }

        private fun requireRecord(path: String, expected: String): Record = requireNotNull(files[path]).also {
            check(it.identity.stamp == expected)
        }
    }
}
