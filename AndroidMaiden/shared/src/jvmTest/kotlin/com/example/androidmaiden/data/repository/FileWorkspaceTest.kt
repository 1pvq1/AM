@file:OptIn(kotlin.time.ExperimentalTime::class)
package com.example.androidmaiden.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.androidmaiden.domain.model.DisplayOption
import kotlin.io.path.createTempDirectory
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
    fun renameUsesReviewedIdentityPreservesTagsAndSupportsUndo() = fixture { dao, storage, indexer, workspace ->
        val old = "/internal/source.txt"
        val next = "/internal/renamed.txt"
        val source = storage.put(old)
        indexer.refresh()
        dao.insertTag(Tag(1, "Project", "#ffffff"))
        dao.addExistingTags(old, listOf(1L))
        workspace.rename(source, "../escape")
        idle(workspace)
        assertTrue(workspace.history.first().isEmpty())
        workspace.rename(source, "renamed.txt")
        idle(workspace)
        assertNull(dao.metadata(old))
        assertEquals(listOf(1L), dao.tagIds(next))
        workspace.undo(workspace.history.first().single().operation.id)
        idle(workspace)
        assertEquals(listOf(1L), dao.tagIds(old))
        assertNull(dao.metadata(next))
        workspace.rename(source, "renamed.txt")
        idle(workspace)
        assertNull(storage.identify(next))
        storage.put(next, "different")
        workspace.rename(workspace.reviewFile(old), "renamed.txt")
        idle(workspace)
        assertEquals("different", storage.files[next]?.contents)
    }

    @Test
    fun concurrentRequestsAwaitTheSameScan() = fixture { dao, storage, indexer, _ ->
        coroutineScope {
            storage.pause = CompletableDeferred()
            val first = async { indexer.refresh() }
            withTimeout(5000) { storage.entered.await() }
            val second = async(start = CoroutineStart.UNDISPATCHED) { indexer.refresh() }
            assertFalse(second.isCompleted)
            storage.pause?.complete(Unit)
            assertEquals(FileAccess.Ready, second.await())
            assertEquals(FileAccess.Ready, first.await())
            assertEquals(2, storage.listings)
            assertEquals(2, dao.scanVolumes().size)
        }
    }

    @Test
    fun suggestionDraftRetainsTagTypeAgeAndSizeAndSearchIsLiteral() = fixture { dao, storage, _, workspace ->
        val repo = FileOrganizationRepository(dao, storage, workspace, SystemTimeProvider())
        val rule = FileOrganizationRepository.newRule().copy(name = "Review")
        repo.saveRule(rule)
        val rows = listOf("a_%.txt", "abc.txt", "old.txt", "small.txt", "photo.jpg").map { name ->
            FileMetadata("/internal/$name", name, false, if (name == "old.txt") 1L else 50L,
                if (name == "small.txt") LARGE_FILE_BYTES else LARGE_FILE_BYTES + 1, "/internal")
        }
        dao.upsertFiles(rows)
        dao.insertTag(Tag(1, "Review", "#ffffff"))
        rows.filterNot { it.name == "abc.txt" }.forEach { dao.addExistingTags(it.path, listOf(1L)) }
        val query = ClassifyQuery("RecentFiles", "/internal", tag = 1L, recentSince = 12L, large = true, fileType = "Documents")
        repo.start(rule.id, SuggestionScope(query))
        assertEquals(listOf(rows.first()), FileOrganizationRepository(dao, storage, workspace, SystemTimeProvider()).preview().files)
        val preview = repo.preview()
        assertEquals(1L, preview.draft.filterTag)
        assertEquals("Documents", preview.draft.filterType)
        assertEquals(LARGE_FILE_BYTES + 1, preview.draft.filterMinimum)
        assertEquals(listOf(rows.first()), dao.observeClassifyPage("", null, null, null, null, false, "_%", "NAME", 10).first())
        assertEquals(4, dao.diagnosticPage("/internal/", "/internal0", true, 100, 0).size)
        assertEquals("abc.txt", dao.diagnosticPage("/internal/", "/internal0", false, 100, 0).single().name)
    }

    @Test
    fun classifyIndexReachesUnloadedGroupsAndRestoresFilteredPositions() = fixture { dao, _, _, _ ->
        val rows = List(3000) { i ->
            val name = (if (i < 2900) "a" else "Z") + i.toString().padStart(4, '0') + ".txt"
            FileMetadata("/data/$name", name, false, 1700000000000L + i, i.toLong(), "/data")
        }
        dao.upsertFiles(rows)
        val q = ClassifyQuery("Documents", "/data")
        assertEquals(listOf(FileBucket("A", 2900), FileBucket("Z", 100)), dao.classifyGroups(q.groups()).first())
        assertEquals(2900, dao.classifyPosition(q.position(rows[2900].path)))
        assertEquals(rows.slice(2899..2901), dao.classifyWindow(q.window(2899, 3)).first())
        assertEquals(rows.last(), dao.classifyWindow(q.copy(descending = true).window(0, 1)).first().single())
        dao.insertTag(Tag(91, "test", "#ffffff"))
        dao.insertFileTagXRef(FileTagXRef(rows.last().path, 91))
        val tagged = q.copy(tag = 91)
        assertEquals(listOf(FileBucket("Z", 1)), dao.classifyGroups(tagged.groups()).first())
        assertNull(dao.classifyPosition(tagged.position(rows.first().path)))
        assertEquals(0, dao.classifyPosition(tagged.position(rows.last().path)))
        assertEquals(emptyList(), dao.classifyGroups(q.copy(large = true).groups()).first())
        assertEquals(1, dao.classifyGroups(q.copy(recentSince = rows[2998].lastModified).groups()).first().single().total)
    }

    @Test
    fun classifyBoundariesAndTieBreakers() = fixture { dao, _, _, _ ->
        val sizes = listOf(1L, 104857600L, 524288000L, 1073741824L)
        dao.upsertFiles(sizes.mapIndexed { i, size ->
            FileMetadata("/$i.txt", "$i.txt", false, if (i < 2) 1700000000000L else 1600000000000L, size, "/")
        })
        val q = ClassifyQuery("Documents")
        val large = ClassifyQuery("LargeFiles", fileType = "Documents")
        assertEquals(3, dao.classifyWindow(large.window(0, 100)).first().size)
        assertTrue(dao.classifyGroups(large.copy(fileType = "Images").groups()).first().isEmpty())
        assertEquals(listOf("3", "2", "1", "0"), dao.classifyGroups(q.copy(order = FileOrder.SIZE, descending = true).groups()).first().map { it.label })
        assertEquals(listOf(2, 2), dao.classifyGroups(q.copy(order = FileOrder.DATE).groups()).first().map { it.total })
        dao.upsertFiles(listOf(FileMetadata("/中文.txt", "中文.txt", false, 1, 2, "/")))
        assertEquals(listOf(FileBucket("#", 5)), dao.classifyGroups(q.groups()).first())
        assertEquals("/0.txt", dao.classifyWindow(q.copy(order = FileOrder.DATE, descending = true).window(0, 1)).first().single().path)
    }

    @Test
    fun protectionBlocksStaleTransferAndTagCommandsButAllowsStaging() = fixture { dao, storage, indexer, _ ->
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val directory = createTempDirectory("protected-workspace").toFile()
        try {
            val settings = SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) {
                directory.resolve("settings.preferences_pb")
            })
            val workspace = FileWorkspaceRepository(dao, storage, SystemTimeProvider(), scope,
                FileStorageCoordinator(), indexer, settings)
            idle(workspace)
            val path = "/internal/private.jpg"
            storage.put(path)
            workspace.stage(path)
            val review = workspace.review("/sd")
            settings.saveDisplayOption(DisplayOption.PROTECT, true)
            workspace.transfer(FileOperationKind.Move, review, emptyMap())
            idle(workspace)
            dao.insertTag(Tag(1, "personal", "#ffffff"))
            workspace.changeTags(setOf(1L), emptySet())
            idle(workspace)
            assertTrue(dao.tagIds(path).isEmpty())
            assertNotNull(storage.files[path])
            assertNull(storage.files["/sd/private.jpg"])
            storage.put("/internal/second.jpg")
            workspace.stage("/internal/second.jpg")
            assertEquals(2, dao.stagedFiles().size)
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
            directory.deleteRecursively()
        }
    }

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

    @Test
    fun suggestionReviewScopesSelectionAndJournaledStageUndoPreservesExistingTray() = fixture { dao, storage, indexer, workspace ->
        val folder = "/internal/Download"
        val existing = "$folder/existing.txt"
        val new = "$folder/new.txt"
        val foreign = "/internal/existing.txt"
        storage.put(folder, directory = true)
        for (path in listOf(existing, new, foreign)) storage.put(path)
        indexer.refresh()
        workspace.stage(existing)
        workspace.stage(foreign)
        val alreadyStaged = dao.stagedFiles()
        val clock = SystemTimeProvider()
        val organization = FileOrganizationRepository(dao, storage, workspace, clock)
        val rule = FileOrganizationRepository.newRule().copy(name = "Downloads", category = "Documents", minimumBytes = 5)
        organization.saveRule(rule)
        organization.start(rule.id, SuggestionScope(folder, "Documents"))
        val preview = organization.preview()
        assertEquals(setOf(existing, new), preview.files.map { it.path }.toSet())
        for (file in preview.files) organization.select(preview, file, true)

        val reopened = FileOrganizationRepository(dao, storage, workspace, clock)
        val restored = reopened.preview()
        assertEquals(setOf(existing, new), restored.selected.map { it.path }.toSet())
        reopened.apply(restored, OrganizationAction.Stage)
        idle(workspace)
        val history = workspace.history.first().single()
        assertEquals("Downloads", history.operation.ruleName)
        assertEquals(mapOf(existing to "Skipped", new to "Succeeded"), history.items.associate { it.source to it.state })
        assertEquals(listOf(existing, foreign, new).sorted(), dao.stagedFiles().map { it.path }.sorted())

        workspace.undo(history.operation.id)
        idle(workspace)
        assertEquals(alreadyStaged, dao.stagedFiles())

        reopened.deleteRule(rule.id)
        assertNull(dao.suggestionDraft())
        assertTrue(dao.suggestionSelection().isEmpty())
        assertEquals("Downloads", workspace.history.first().single().operation.ruleName)
    }

    @Test
    fun changedRuleRejectsStaleReviewAndChangedFileDoesNotBlockSibling() = fixture { dao, storage, indexer, workspace ->
        val changed = "/internal/test-a.txt"
        val sibling = "/internal/test-b.txt"
        val other = "/internal/existing.txt"
        for (file in listOf(changed, sibling, other)) storage.put(file)
        indexer.refresh()
        val tag = dao.insertTag(Tag(0, "Reviewed", "#000000"))
        workspace.stage(other)
        val organization = FileOrganizationRepository(dao, storage, workspace, SystemTimeProvider())
        val rule = FileOrganizationRepository.newRule().copy(name = "Review text files")
        organization.saveRule(rule)
        organization.start(rule.id, SuggestionScope("/internal", search = "test-"))
        var preview = organization.preview()
        for (file in preview.files) organization.select(preview, file, true)
        preview = organization.preview()
        organization.saveRule(rule.copy(name = "Updated"))
        organization.apply(preview, OrganizationAction.Tags(setOf(tag), emptySet()))
        idle(workspace)
        assertTrue(workspace.history.first().isEmpty())
        assertTrue(dao.tagIds(changed).isEmpty())

        organization.start(rule.id, SuggestionScope("/internal", search = "test-"))
        preview = organization.preview()
        for (file in preview.files) organization.select(preview, file, true)
        storage.put(changed, contents = "new content")
        preview = organization.preview()
        assertEquals(setOf(changed), preview.exclusions.keys)
        organization.apply(preview, OrganizationAction.Tags(setOf(tag), emptySet()))
        idle(workspace)
        assertTrue(dao.tagIds(changed).isEmpty())
        assertEquals(listOf(tag), dao.tagIds(sibling))
        assertTrue(dao.tagIds(other).isEmpty())
        assertEquals(other, dao.stagedFiles().single().path)
        assertEquals(setOf("Succeeded", "Failed"), workspace.history.first().single().items.map { it.state }.toSet())
    }

    @Test
    fun reviewsOnlySelectedMoveAndRecoversFromReadOnlyDestination() = fixture { dao, storage, indexer, workspace ->
        val file = "/internal/a.txt"
        val unrelated = "/internal/other.txt"
        storage.put(file)
        storage.put(unrelated)
        storage.put("/sd/a.txt", contents = "original")
        indexer.refresh()
        workspace.stage(unrelated)
        val organization = FileOrganizationRepository(dao, storage, workspace, SystemTimeProvider())
        val rule = FileOrganizationRepository.newRule().copy(name = "Archive")
        organization.saveRule(rule)
        organization.start(rule.id, SuggestionScope("/internal", search = "a.txt"))
        val preview = organization.preview()
        organization.select(preview, preview.files.single(), true)
        val selected = organization.preview()
        val transfer = organization.reviewMove(selected, "/sd")
        assertEquals(listOf(file), transfer.entries.map { it.path })
        storage.readOnly = true
        organization.apply(selected, OrganizationAction.Move(transfer, emptyMap()))
        idle(workspace)
        assertEquals("Failed", workspace.history.first().single().items.single().state)
        assertEquals("original", storage.files["/sd/a.txt"]?.contents)

        storage.readOnly = false
        organization.apply(selected, OrganizationAction.Move(transfer,
            mapOf(file to FileConflictDecision(FileConflictPolicy.KeepBoth, null))))
        idle(workspace)
        assertNull(storage.files[file])
        assertEquals("test bytes", storage.files["/sd/a (1).txt"]?.contents)
        assertEquals(unrelated, dao.stagedFiles().single().path)
    }

    @Test
    fun largeIndexUsesBoundedProjectionsAndStablePages() = fixture { dao, _, _, _ ->
        val folder = "/internal/fixture"
        for (base in 0 until 100_000 step 1_000) {
            dao.upsertFiles(List(1_000) { offset ->
                val name = "fixture-${(base + offset).toString().padStart(6, '0')}.txt"
                FileMetadata("$folder/$name", name, false, 100, 25, folder)
            })
        }
        val report = dao.folderReport(folder)
        assertEquals(100_000, report.totals.files)
        assertEquals(2_500_000L, report.totals.bytes)
        assertEquals(8, report.largest.size)
        assertEquals("Documents", report.types.single().category)
        val totals = dao.observeCategoryTotals("$folder/", "${folder}0", 1).first().single()
        assertEquals(100_000, totals.recentCount)
        assertEquals("doc_code", totals.subcategory)
        val first = dao.suggestionPage("$folder/", "${folder}0", "Documents", null, 0, null, null, "", "", 60)
        val second = dao.suggestionPage("$folder/", "${folder}0", "Documents", null, 0, null, null, "", first.last().path, 60)
        assertEquals(60, first.size)
        assertEquals(60, second.size)
        assertTrue(first.last().path < second.first().path)
        val organized = dao.observeOrganizePage(folder, "", emptySet(), emptySet(), 0, true, 101).first()
        assertEquals(101, organized.size)
        assertEquals(organized, dao.folderPage(folder, 101, 0).first())
        assertEquals(organized.last(), dao.folderPage(folder, 100, 100).first().first())
        assertEquals(101, dao.diagnosticPage("$folder/", "${folder}0", false, 101, 99000).size)
        assertEquals(first.first().path, organized.first().file.path)
    }

    @Test
    fun thumbnailsHaveSeparateCountsPagesAndRuleScopes() = fixture { dao, _, _, _ ->
        val paths = listOf("/DCIM/.thumbnails/preview.jpg", "/Pictures/.THUMBNAILS/sub/a.png",
            "/DCIM/photo.jpg", "/.thumbnails-backup/normal.jpg", "/.thumbnails/catalog.bin")
        dao.upsertFiles(paths.map { FileMetadata(it, it.substringAfterLast('/'), false, 1, 50, it.substringBeforeLast('/')) })
        val counts = dao.observeCategoryTotals("", null, 0).first().groupBy { it.category }
            .mapValues { (_, groups) -> groups.sumOf { it.count } }
        assertEquals(mapOf("Images" to 2, "Thumbnails" to 2, "Other" to 1), counts)
        for ((type, expected) in listOf("Images" to paths.slice(2..3), "Thumbnails" to paths.take(2))) {
            val rows = dao.observeClassifyPage("", null, type, null, null, false, "", "DATE", 100).first()
            assertEquals(expected.toSet(), rows.map { it.path }.toSet())
            val matches = dao.suggestionPage("/", "0", type, null, 0, null, null, "", "", 60)
            assertEquals(expected.toSet(), matches.map { it.path }.toSet())
        }
    }

    @Test
    fun appTreeCombinesIndexedSourcesAndRespectsVolumeAndTrash() = fixture { dao, _, _, _ ->
        val root = "/storage/emulated/0"
        val media = "$root/Android/media/org.sample.app/dir/song.mp3"
        val download = "$root/Download/song.mp3"
        val trashed = "$root/Download/deleted.mp3"
        val apk = "$root/Download/sample.apk"
        val sd = "/storage/other/Download/song.mp3"
        dao.upsertFiles(listOf(media, download, trashed, apk, sd).map {
            FileMetadata(it, it.substringAfterLast('/'), false, 1, 50, it.substringBeforeLast('/'), isTrash = it == trashed)
        })
        val attribution = object : AppAttribution {
            override suspend fun mediaOwners(volume: String?) =
                listOf(media, download, trashed, sd, "$root/missing").associateWith { "org.sample.app" }
            override suspend fun archivePackage(path: String) = "org.sample.app"
            override fun describe(packageName: String) = AppDescriptor("Sample", "Audio")
        }
        val repository = AppFilesRepository(dao, attribution)
        val branch = repository.refresh(root).branches.single()
        val reopened = AppFilesRepository(dao)
        val cached = assertNotNull(reopened.cached(root))
        assertEquals(3, cached.branches.single().count)
        assertEquals(150L, cached.branches.single().bytes)
        assertTrue(cached.scannedAt > 0)
        assertNull(reopened.cached("/storage/other"))
        assertTrue(branch.files.isEmpty())
        val members = reopened.members(root, branch.packageName).first()
        assertEquals("Sample", dao.appSources(listOf(media)).single().displayName)
        val failure = object : AppAttribution by attribution {
            override suspend fun mediaOwners(volume: String?): Map<String, String> = error("denied")
        }
        assertTrue(AppFilesRepository(dao, failure).refresh(root).partial)
        assertEquals(cached, reopened.cached(root))
        dao.deleteByPath(download)
        assertEquals(2, reopened.members(root, branch.packageName).first().size)
        assertEquals(2, repository.refresh(root).branches.single().count)
        assertEquals("org.example.music", packageFromFolder("/storage/abcd/Android/data/org.example.music/a.bin"))
        assertNull(packageFromFolder("/Download/org.example.music/a.bin"))
        assertEquals(setOf(media, download, apk), members.map { it.path }.toSet())
        assertEquals(150L, branch.bytes)
        assertEquals("Audio", branch.app.category)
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
        var readOnly = false
        override suspend fun capability(path: String) = if (readOnly && path.startsWith("/sd")) {
            StorageCapability(FileAccess.Ready, FileAccess.Restricted, DirectoryIssue.ReadOnlyMount)
        } else StorageCapability(FileAccess.Ready, FileAccess.Ready)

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

        var listings = 0
        var pause: CompletableDeferred<Unit>? = null
        val entered = CompletableDeferred<Unit>()
        override suspend fun list(path: String): DirectoryListing {
            listings++
            entered.complete(Unit)
            pause?.await()
            return when {
                path in unreadable -> DirectoryListing(FileAccess.Restricted)
                path in partial -> DirectoryListing(FileAccess.Partial, issue = DirectoryIssue.IncompleteListing)
                else -> DirectoryListing(FileAccess.Ready, files.values.map { it.identity.file }.filter { it.parentPath == path })
            }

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
