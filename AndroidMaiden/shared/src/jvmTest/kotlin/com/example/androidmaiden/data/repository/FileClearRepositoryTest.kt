@file:OptIn(kotlin.time.ExperimentalTime::class)

package com.example.androidmaiden.data.repository

import com.example.androidmaiden.core.experimental.time.TimeProvider
import kotlin.io.path.createTempDirectory
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import com.example.androidmaiden.domain.model.DisplayOption
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.example.androidmaiden.core.experimental.time.SystemTimeProvider
import com.example.androidmaiden.data.local.*
import com.example.androidmaiden.domain.model.FileItem
import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.security.MessageDigest
import kotlin.test.*

class FileClearRepositoryTest {
    @Test
    fun manualRecycleRejectsStaleAndProtectedFilesAndRestoresTags() = fixture {
        val path = "/primary/source.txt"
        file(path, "original")
        val stale = storage.files.getValue(path).identity
        file(path, "replacement")
        assertFails { repository.recycleFile(stale) }
        val current = storage.files.getValue(path).identity
        assertTrue(repository.addPathRule(path))
        assertFails { repository.recycleFile(current) }
        repository.removeRule(dao.cleanupRules().single().id)
        dao.insertTag(Tag(1, "Tag", "#ffffff"))
        dao.addExistingTags(path, listOf(1L))
        assertEquals(1, repository.recycleFile(current).succeeded)
        assertNull(dao.metadata(path))
        assertEquals(1, repository.restore(setOf(dao.observeRecycleBin().first().single().id)).succeeded)
        assertEquals(listOf(1L), dao.tagIds(path))
        assertEquals("replacement", storage.contents[path])
    }

    @Test
    fun duplicateEvidenceDoesNotAuthorizeReviewOnlyFiles() = fixture {
        file("/primary/a.apk", "same")
        file("/primary/b.apk", "same")
        val findings = repository.findings(true)
        assertEquals(2, findings.size)
        val match = findings.single { it.keeper != null }
        assertEquals(CleanupReason.Apk, match.reason)
        assertFalse(match.eligible)
        assertEquals(0, repository.stage(listOf(match)).succeeded)
    }

    @Test
    fun concurrentChangeDuringDigestKeepsPreviousGeneration() = fixture {
        file("/primary/a.txt", "same")
        file("/primary/b.txt", "same")
        val previous = repository.refreshReview(false)
        storage.onDigest = { coordinator.exclusive { } }
        assertFailsWith<IllegalStateException> { repository.refreshReview(true) }
        assertEquals(previous, repository.savedReview())
        storage.onDigest = {}
        assertEquals(1, repository.findings(true).size)
    }

    @Test
    fun savedAndEmptyReviewsSurviveClosingRoomWithoutCleanup() = runBlocking {
        val folder = createTempDirectory("clean-review").toFile()
        fun open() = Room.databaseBuilder<AppDatabase>(folder.resolve("review.db").path, factory = ::AppDatabase_Impl)
            .setDriver(BundledSQLiteDriver()).build()
        val storage = FakeStorage()
        val path = "/primary/Download/example.pdf"
        val record = storage.write(path, "saved")
        var database = open()
        fun repo() = FileClearRepository(database.fileMetadataDao(), storage, SystemTimeProvider(), FileStorageCoordinator())
        try {
            database.fileMetadataDao().upsertFiles(listOf(FileMetadata.fromDomain(record.identity.file)))
            val first = repo().refreshReview(false)
            database.close()
            database = open()
            assertEquals(first, repo().savedReview())
            assertEquals(listOf(CleanTotal("OlderDownload", 1, 5)), repo().totals(first))
            val finding = repo().page(first, null, "", path, 10, 0).single()
            assertFalse(finding.eligible)
            val dao = database.fileMetadataDao()
            val row = dao.previousFindings().single()
            assertFails { dao.publishCleanReview(first.copy(generation = "bad"), listOf(row, row)) }
            assertEquals(first, dao.cleanReview())
            assertEquals(listOf(row), dao.previousFindings())
            dao.deleteByPath(path)
            val empty = repo().refreshReview(false)
            database.close()
            database = open()
            assertEquals(empty, repo().savedReview())
            assertTrue(repo().totals(empty).isEmpty())
            assertTrue(storage.bin.isEmpty())
        } finally {
            database.close()
            folder.deleteRecursively()
        }
    }

    @Test
    fun ageBoundariesAndUnknownInstallationRemainReviewOnly() = fixture {
        val now = 300L * 86_400_000
        val cutoff = now - 180L * 86_400_000
        val clock = object : TimeProvider by SystemTimeProvider() {
            override fun nowMillis() = now
        }
        val settings = SettingsRepository(object : DataStore<Preferences> {
            override val data = MutableStateFlow(emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
                transform(data.value).also { data.value = it }
        })
        val clean = FileClearRepository(dao, storage, clock, FileStorageCoordinator(), settings)
        for ((name, modified) in mapOf("recent" to cutoff + 1, "boundary" to cutoff, "older" to cutoff - 1, "unknown" to 0L)) {
            val path = "/primary/Download/$name"
            val entry = storage.write(path, "text")
            val file = entry.identity.file.copy(lastModified = modified)
            storage.files[path] = entry.copy(identity = entry.identity.copy(file = file))
            dao.upsertFiles(listOf(FileMetadata.fromDomain(file)))
        }
        file("/primary/Download/zero")
        file("/sd/Android/media/org.example/data", "remnant", app = "org.example")
        val rows = clean.findings(false)
        assertEquals(setOf("older", "boundary"), rows.filter { it.reason == CleanupReason.OlderDownload }.map { it.file.name }.toSet())
        assertEquals(1, rows.count { it.reason == CleanupReason.PossibleRemnant })
        assertEquals(1, rows.count { it.reason == CleanupReason.EmptyFile })
        assertTrue(rows.none { it.eligible })
        assertEquals(0, clean.stage(rows).succeeded)
        settings.saveDownloadDays(181)
        assertEquals(180, clean.savedReview()?.downloadDays)
        assertTrue(clean.findings(false).none { it.reason == CleanupReason.OlderDownload })
    }

    @Test
    fun replacingTheKeeperWithIdenticalBytesStillRequiresANewReview() = fixture {
        file("/primary/a", "same")
        file("/sd/b", "same")
        val duplicate = repository.findings(true).single()
        storage.write("/primary/a", "same")
        assertEquals(0, repository.stage(listOf(duplicate)).succeeded)
        assertTrue(storage.bin.isEmpty())
    }

    @Test
    fun removedVolumeAndStaleGenerationCannotAuthorizeCleanup() = fixture {
        file("/primary/a", "equal")
        file("/sd/b", "equal")
        val old = repository.findings(true).single()
        assertTrue(old.eligible)
        storage.sdAvailable = false
        file("/primary/zero")
        val cached = repository.findings(true)
        assertEquals("Partial", repository.savedReview()?.status)
        assertEquals(2, cached.size)
        assertNull(cached.single { it.file.path == "/sd/b" }.reviewed)
        assertEquals(setOf("primary", "removable:sd"), repository.savedReview()?.volumeIds())
        assertNull(repository.findings(true).single { it.file.path == "/sd/b" }.reviewed)
        storage.sdAvailable = true
        assertEquals(0, repository.stage(listOf(old)).succeeded)
        assertTrue(storage.bin.isEmpty())
    }

    @Test
    fun organizeScopeUsesVolumeBoundariesWithTagFiltersAndLiteralSearch() = fixture {
        dao.insertTag(Tag(7, "Tag", "#fff"))
        for (root in listOf("/sd", "/sd2", "/primary")) {
            val path = "$root/nested/file_1"
            file(path)
            file("$root/nested/file01")
            dao.addExistingTags(path, listOf(7L))
        }
        fun results(root: String?, tags: Set<Long>) = dao.observeOrganizePage(null, "file_", tags, emptySet(),
            tags.size, false, 100, root)
        assertEquals(1, results("/sd", emptySet()).first().size)
        assertEquals(1, results("/sd", setOf(7L)).first().size)
        assertEquals(3, results(null, setOf(7L)).first().size)
    }

    @Test
    fun protectedReviewCannotChangeTrashOrAllowlists() = fixture {
        val settings = SettingsRepository(object : DataStore<Preferences> {
            override val data = MutableStateFlow(emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
                transform(data.value).also { data.value = it }
        })
        val clean = FileClearRepository(dao, storage, SystemTimeProvider(), FileStorageCoordinator(), settings)
        file("/primary/a.txt", "identical")
        file("/sd/b.txt", "identical")
        val reviewed = clean.findings(true)
        settings.saveDisplayOption(DisplayOption.PROTECT, true)
        assertFailsWith<IllegalStateException> { clean.stage(reviewed) }
        assertFailsWith<IllegalStateException> { clean.addPathRule("/sd/b.txt") }
        assertTrue(storage.bin.isEmpty())
        settings.saveDisplayOption(DisplayOption.PROTECT, false)
        assertEquals(1, clean.stage(reviewed).succeeded)
        val item = clean.recycleBin.first().single()
        settings.saveDisplayOption(DisplayOption.PROTECT, true)
        assertFailsWith<IllegalStateException> { clean.restore(setOf(item.id)) }
        assertFailsWith<IllegalStateException> { clean.purge(setOf(item.id)) }
        assertEquals(item, clean.recycleBin.first().single())
        assertEquals(1, storage.bin.size)
    }

    @Test
    fun verifiesIdenticalContentAndKeepsProtectedKeeper() = fixture {
        file("/primary/Download/a.txt", "same")
        file("/sd/b.txt", "same")
        file("/sd/wrong.txt", "else")
        dao.saveCleanupRule(CleanupRule("one", "Folder", "/primary/Download", "primary"))
        val results = repository.findings(verifyDuplicates = true)
        val duplicate = results.single { it.reason == CleanupReason.Duplicate }
        assertEquals("/sd/b.txt", duplicate.file.path)
        assertEquals("/primary/Download/a.txt", duplicate.keeper)
        assertTrue(duplicate.eligible)
        storage.write("/primary/Download/a.txt", "edit")
        assertEquals(0, repository.stage(listOf(duplicate)).succeeded)
        assertTrue("/sd/b.txt" in storage.files)
        assertTrue(dao.observeRecycleBin().first().isEmpty())
    }

    @Test
    fun protectsAppAndPathUntilExplicitRuleRemoval() = fixture {
        val empty = "/primary/Download/Business"
        file(empty, directory = true)
        dao.saveDirectory(FileScanDirectory(empty, "/primary", "Ready", 42, 42, verifiedEntries = 0))
        val reviewed = repository.findings(false).single()
        assertTrue(reviewed.eligible)
        assertTrue(repository.addPathRule(reviewed))
        assertEquals(0, repository.stage(listOf(reviewed)).succeeded)
        assertEquals("Protected folder", repository.findings(false).single().protection)
        val rule = dao.cleanupRules().single()
        repository.removeRule(rule.id)
        file("/sd/Android/media/foo.bar/unused", directory = true, app = "foo.bar")
        dao.saveDirectory(FileScanDirectory("/sd/Android/media/foo.bar/unused", "/sd", "Ready", 42, 42, verifiedEntries = 0))
        repository.addAppRule("foo.bar")
        assertEquals("Protected app: foo.bar",
            repository.findings(false).single { it.app?.packageName == "foo.bar" }.protection)
    }

    @Test
    fun originalVolumeRecycleRestoreAndPurgePreserveTagsAndRefuseCollisions() = fixture {
        val original = "/sd/b.txt"
        file("/primary/a.txt", "identical")
        file(original, "identical")
        dao.insertTag(Tag(1, "Roadmap", "#ffffff"))
        dao.addExistingTags(original, listOf(1L))
        val reviewed = repository.findings(true).single()
        assertEquals(1, repository.stage(listOf(reviewed)).succeeded)
        val first = dao.observeRecycleBin().first().single()
        assertEquals("removable:sd", first.volume)
        assertEquals("Trashed", first.state)
        assertNull(dao.metadata(original))
        assertTrue(dao.tagIds(original).isEmpty())

        storage.write(original, "unrelated")
        assertEquals(0, repository.restore(setOf(first.id)).succeeded)
        assertEquals("unrelated", storage.contents[original])
        storage.files.remove(original)
        assertEquals(1, repository.restore(setOf(first.id)).succeeded)
        assertEquals("identical", storage.contents[original])
        assertEquals(listOf(1L), dao.tagIds(original))
        assertTrue(dao.observeRecycleBin().first().isEmpty())

        assertEquals(1, repository.stage(listOf(repository.findings(true).single())).succeeded)
        val second = dao.observeRecycleBin().first().single()
        assertNotEquals(first.id, second.id)
        assertEquals(1, repository.purge(setOf(second.id)).succeeded)
        assertEquals("Purged", dao.recycleEntry(second.id)?.state)
        assertNull(storage.bin[second.id])
        assertTrue("/primary/a.txt" in storage.files)
    }

    @Test
    fun leavesOriginalWhenCopyFailsAndRecoversOnlyVerifiedRemoval() = fixture {
        val left = "/primary/a.txt"
        val right = "/sd/b.txt"
        file(left, "fixture")
        file(right, "fixture")
        val finding = repository.findings(true).single()
        storage.noSpace = true
        assertEquals(0, repository.stage(listOf(finding)).succeeded)
        assertTrue(right in storage.files)
        val failed = dao.observeRecycleBin().first().single()
        assertEquals("NeedsReview", failed.state)
        assertNull(failed.payloadSha256)

        storage.noSpace = false
        val source = requireNotNull(storage.inspect(right))
        val payload = storage.stageInBin(source, "verified")
        val batch = FileOperation("run", "Cleanup stage", 19)
        val item = FileOperationItem("checkpoint", "run", right, null, source.identity.stamp, null, null, null,
            "Cleanup prepared", null, "", "", "")
        dao.saveOperation(batch)
        dao.beginRecycleItem(RecycleEntry("verified", source.volume, right, "b.txt", payload.size, false, 19,
            "PayloadVerified", "Duplicate", null, source.identity.stamp, payload.sha256, null, "", item.id), item)
        storage.removeOriginal(source)
        repository.recoverInterrupted()
        assertEquals("Trashed", dao.recycleEntry("verified")?.state)
        assertNull(dao.metadata(right))
        assertEquals("Trashed", dao.operationItems("run").single().state)
    }

    @Test
    fun offlineVolumeAndAccessLossLeaveTheVerifiedBinEntryRecoverable() = fixture {
        val original = "/sd/b.txt"
        file("/primary/a.txt", "identical")
        file(original, "identical")
        assertEquals(1, repository.stage(repository.findings(true)).succeeded)
        val entry = dao.observeRecycleBin().first().single()
        storage.sdAvailable = false
        assertEquals(0, repository.restore(setOf(entry.id)).succeeded)
        assertNotNull(storage.bin[entry.id])
        storage.sdAvailable = true
        storage.sdAccess = false
        assertEquals(0, repository.purge(setOf(entry.id)).succeeded)
        assertNotNull(storage.bin[entry.id])
        storage.sdAccess = true
        assertEquals(1, repository.restore(setOf(entry.id)).succeeded)
        assertEquals("identical", storage.contents[original])
    }

    @Test
    fun scopedSummaryUsesFolderBoundariesAndReportsPartialCoverage() = fixture {
        val folder = "/primary/Documents"
        file("$folder/Project", directory = true)
        file("$folder/Project/note.pdf", "123456")
        file("$folder/photo.jpg", "12")
        file("${folder}Old/other.txt", "outside")
        dao.saveDirectory(FileScanDirectory(folder, "/primary", "Ready", 20, 20, verifiedEntries = 2))
        dao.saveDirectory(FileScanDirectory("$folder/Project", "/primary", "Restricted", 10, 20))
        dao.insertTag(Tag(1, "Keep", "#ffffff"))
        dao.addExistingTags("$folder/photo.jpg", listOf(1L))
        val diagnostics = FileDiagnosticsRepository(dao, storage, repository)
        val summary = diagnostics.summarize(folder)
        assertEquals("Partial", summary.coverage)
        assertEquals(8L, summary.bytes)
        assertEquals(2, summary.fileCount)
        assertEquals(6L, summary.largest.first().bytes)
        assertEquals("note.pdf", diagnostics.query(folder, FolderQuery.Untagged).single().entry.name)
    }

    private fun fixture(test: suspend Fixture.() -> Unit) = runBlocking {
        val database = Room.inMemoryDatabaseBuilder<AppDatabase>(factory = ::AppDatabase_Impl)
            .setDriver(BundledSQLiteDriver()).build()
        try {
            Fixture(database.fileMetadataDao()).test()
        } finally {
            database.close()
        }
    }

    private class Fixture(val dao: FileMetadataDao) {
        val storage = FakeStorage()
        val coordinator = FileStorageCoordinator()
        val repository = FileClearRepository(dao, storage, SystemTimeProvider(), coordinator)

        suspend fun file(path: String, contents: String = "", directory: Boolean = false, app: String? = null) {
            val record = storage.write(path, contents, directory, app)
            dao.upsertFiles(listOf(FileMetadata.fromDomain(record.identity.file)))
        }
    }

    private class FakeStorage : CleanupStorage {
        val files = mutableMapOf<String, CleanupFile>()
        val contents = mutableMapOf<String, String>()
        val bin = mutableMapOf<String, Pair<RecyclePayload, String>>()
        var noSpace = false
        var sdAvailable = true
        var sdAccess = true
        private var revision = 0

        fun write(path: String, content: String, directory: Boolean = false, app: String? = null): CleanupFile {
            val item = FileItem(path, path.substringAfterLast('/'), directory, 42, content.length.toLong(), path.substringBeforeLast('/'))
            revision++
            val file = CleanupFile(FileIdentity(item, "stamp:$revision", "key:$revision"),
                if (path.startsWith("/sd/")) "removable:sd" else "primary",
                app?.let { FileAppContext(it, null, "Media folder") }, ownedCache = false, managedDirectory = false)
            files[path] = file
            contents[path] = content
            return file
        }
        override suspend fun roots() = if (sdAvailable) listOf("/primary", "/sd") else listOf("/primary")
        override suspend fun volumeAt(path: String): String {
            if (path != "/sd" && !path.startsWith("/sd/")) return "primary"
            if (!sdAvailable) throw FileStorageException(FileAccess.Unavailable)
            if (!sdAccess) throw FileStorageException(FileAccess.Restricted)
            return "removable:sd"
        }
        override suspend fun inspect(path: String) = files[path]
        override suspend fun contextFor(path: String) = files[path]?.app
        override suspend fun cacheFiles(olderThan: Long) = emptyList<String>()
        override suspend fun emptyDirectory(path: String, expected: String): Boolean =
            files[path]?.identity?.stamp == expected && files.keys.none { it.startsWith("$path/") }

        var onDigest: suspend () -> Unit = {}
        override suspend fun digest(path: String, expected: String): String {
            onDigest()
            check(files[path]?.identity?.stamp == expected)
            return MessageDigest.getInstance("SHA-256").digest(contents.getValue(path).encodeToByteArray()).toHexString()
        }

        override suspend fun stageInBin(source: CleanupFile, id: String): RecyclePayload {
            check(!noSpace) { "Not enough free storage" }
            val file = source.identity.file
            val payload = RecyclePayload(if (file.isDirectory) "" else digest(file.path, source.identity.stamp),
                file.size, file.isDirectory)
            bin[id] = payload to contents.getValue(file.path)
            return payload
        }

        override suspend fun binPayload(volume: String, id: String) = bin[id]?.first

        override suspend fun removeOriginal(source: CleanupFile) {
            val path = source.identity.file.path
            check(files[path] == source)
            files.remove(path)
            contents.remove(path)
        }

        override suspend fun restoreFromBin(volume: String, id: String, path: String, expected: RecyclePayload): FileIdentity {
            check(path !in files && bin[id]?.first == expected && volumeAt(path) == volume)
            return write(path, bin.getValue(id).second, expected.directory).identity
        }

        override suspend fun purgeBin(volume: String, id: String, expected: RecyclePayload) {
            check(bin[id]?.first == expected)
            bin.remove(id)
        }
    }
}
