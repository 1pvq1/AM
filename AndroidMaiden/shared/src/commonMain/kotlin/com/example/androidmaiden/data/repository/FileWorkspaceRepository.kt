@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)

package com.example.androidmaiden.data.repository

import com.example.androidmaiden.core.experimental.time.TimeProvider
import com.example.androidmaiden.data.local.*
import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

enum class FileOperationKind { Move, Copy, Tag, Stage }
enum class FileConflictPolicy { Skip, KeepBoth, Overwrite }

data class FileConflict(val source: String, val destination: String, val stamp: String?, val issue: String? = null)
data class FileConflictDecision(val policy: FileConflictPolicy, val approvedStamp: String?)
data class TransferReview(val folder: String, val folderKey: String, val conflicts: List<FileConflict>, val entries: List<FileTrayEntry>)

class FileWorkspaceRepository(
    private val dao: FileMetadataDao,
    private val storage: FileStorage,
    private val clock: TimeProvider,
    private val scope: CoroutineScope,
    private val coordinator: FileStorageCoordinator,
    private val indexer: FileIndexer,
    private val privacy: SettingsRepository? = null
) {
    val tray = dao.observeTray()
    val settings = dao.observeWorkspace().map { rows -> rows.associate { it.key to it.value } }
    val history = dao.observeOperations()
    val volumes = dao.observeVolumes()

    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _notice = MutableStateFlow<String?>(null)
    val notice = _notice.asStateFlow()

    init {
        launchOperation(recovery = true) { recoverInterrupted() }
        scope.launch { indexer.recoverInterrupted() }
    }

    fun clearNotice() { _notice.value = null }

    suspend fun saveSetting(key: String, value: String) {
        dao.saveSetting(FileWorkspaceSetting(key, value))
    }

    suspend fun volumesNow() = storage.volumes()

    suspend fun browse(path: String): DirectoryListing = storage.list(path)

    suspend fun refreshDirectory(path: String, force: Boolean = true) = indexer.refreshDirectory(path, force)

    suspend fun checkStorageAccess() {
        try {
            indexer.checkAccess()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            _notice.value = "Could not check storage. Refresh to try again."
        }
    }

    suspend fun capability(path: String) = storage.capability(path)

    suspend fun refreshVolumes() = indexer.refresh()

    suspend fun refreshSubtree(path: String) = indexer.refreshSubtree(path)

    val scanRuns = dao.observeScanRuns()

    suspend fun stage(path: String, expected: FileIdentity? = null) {
        try {
            val identity = storage.identify(path) ?: throw FileStorageException(FileAccess.Missing)
            if (expected != null && (expected.stamp != identity.stamp || expected.objectKey != identity.objectKey)) {
                _notice.value = "File changed. Refresh the review."
                return
            }
            val file = identity.file
            if (file.isDirectory) return
            dao.stageFile(FileTrayEntry(file.path, file.name, file.size, identity.stamp, clock.nowMillis(), null))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _notice.value = issue(error)
        }
    }

    suspend fun reviewFile(path: String): FileIdentity {
        check(privacy?.filesProtected() != true)
        val source = requireNotNull(storage.identify(path))
        require(!source.file.isDirectory && source.file.path == path)
        requireWritable(path)
        return source
    }

    // Use the same exclusive copy, verification, journal and Undo as a move.
    fun rename(expected: FileIdentity, name: String) = launchOperation {
        val file = expected.file
        if (name.isBlank() || name != name.trim() || name in listOf(".", "..", file.name) ||
            name.any { it == '/' || it == '\\' || it.isISOControl() }) {
            _notice.value = "Choose a different file name without path separators"
            return@launchOperation
        }
        val current = reviewFile(file.path)
        if (current.stamp != expected.stamp || current.objectKey != expected.objectKey) {
            _notice.value = "File changed. Refresh and try again."
            return@launchOperation
        }
        val destination = child(file.parentPath, name)
        val entry = FileTrayEntry(file.path, name, file.size, expected.stamp, clock.nowMillis(), null)
        val review = review(file.parentPath, listOf(entry))
        if (review.conflicts.isNotEmpty() || dao.tagIds(destination).isNotEmpty()) {
            _notice.value = "Destination is occupied or unavailable"
            return@launchOperation
        }
        val operation = FileOperation(Uuid.random().toString(), FileOperationKind.Move.name, clock.nowMillis())
        val item = newItem(operation, entry, destination)
        dao.beginOperation(operation, listOf(item))
        runTransfer(operation, listOf(item), review, emptyMap())
        _notice.value = dao.operationItem(item.id)?.issue ?: "File renamed. Undo in History."
    }

    fun recycle(expected: FileIdentity, cleanup: FileClearRepository) {
        scope.launch {
            try {
                val outcome = cleanup.recycleFile(expected)
                _notice.value = outcome.issues.values.firstOrNull() ?: "Moved to Recycle Bin"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _notice.value = "File unavailable or protected. Refresh and try again."
            }
        }
    }

    suspend fun unstage(path: String) = dao.unstageFile(path)

    suspend fun review(folder: String): TransferReview = review(folder, dao.stagedFiles())

    internal suspend fun review(folder: String, entries: List<FileTrayEntry>): TransferReview {
        val directory = storage.identify(folder)?.takeIf { it.file.isDirectory }
            ?: throw FileStorageException(FileAccess.Missing)
        requireWritable(folder)
        val conflicts = mutableListOf<FileConflict>()
        val plannedNames = mutableSetOf<String>()
        for (entry in entries) {
            val path = child(folder, entry.name)
            val unique = plannedNames.add(entry.name.lowercase())
            val target = try {
                storage.identify(path)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                conflicts.add(FileConflict(entry.path, path, null, issue(error)))
                continue
            }
            if (!unique || target != null) {
                conflicts.add(FileConflict(entry.path, path,
                    target?.takeUnless { it.file.isDirectory || it.file.path == entry.path }?.stamp))
            }
        }
        return TransferReview(folder, directory.objectKey, conflicts, entries)
    }

    fun transfer(kind: FileOperationKind, review: TransferReview, decisions: Map<String, FileConflictDecision>) {
        require(kind == FileOperationKind.Move || kind == FileOperationKind.Copy)
        launchOperation {
            val staged = dao.stagedFiles().associateBy { it.path }
            val entries = review.entries.filter { staged[it.path]?.stamp == it.stamp }
            if (entries.isEmpty()) return@launchOperation
            val operation = FileOperation(Uuid.random().toString(), kind.name, clock.nowMillis())
            val items = entries.map { entry -> newItem(operation, entry, child(review.folder, entry.name)) }
            dao.beginOperation(operation, items)
            runTransfer(operation, items, review, decisions)
        }
    }

    private suspend fun runTransfer(
        operation: FileOperation, items: List<FileOperationItem>, review: TransferReview,
        decisions: Map<String, FileConflictDecision>
    ) {
        try {
            requireWritable(review.folder)
            val directory = storage.identify(review.folder)
            if (directory == null || !directory.file.isDirectory || directory.objectKey != review.folderKey) {
                throw FileStorageException(FileAccess.Missing, "Destination folder changed or is unavailable")
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            for (item in items) failTransfer(operation, item, "Failed", issue(error))
            return
        }
        val results = mutableSetOf<String>()
        dao.addDirtyDirectory(FileDirtyDirectory(review.folder, false))
        val blocked = review.conflicts.mapNotNull { conflict -> conflict.issue?.let { conflict.source to it } }.toMap()
        for (item in items) {
            val reason = blocked[item.source]
            if (reason == null) transferItem(operation, item, review.folder, decisions[item.source], results)
            else failTransfer(operation, item, "Skipped", reason)
        }
    }

    fun changeTags(add: Set<Long>, remove: Set<Long>) = launchOperation {
        if (add.isEmpty() && remove.isEmpty()) return@launchOperation
        val entries = dao.stagedFiles()
        if (entries.isEmpty()) return@launchOperation
        val operation = FileOperation(Uuid.random().toString(), FileOperationKind.Tag.name, clock.nowMillis())
        val items = entries.map { newItem(operation, it, null) }
        dao.beginOperation(operation, items)
        for (item in items) applyTags(item, add, remove, unstage = true)
    }

    internal fun applySuggestion(
        draft: FileSuggestionDraft,
        rule: FileOrganizationRule,
        selection: List<FileSuggestionSelection>,
        action: OrganizationAction
    ) = launchOperation {
        if (selection.isEmpty()) return@launchOperation
        val kind = when (action) {
            OrganizationAction.Stage -> FileOperationKind.Stage
            is OrganizationAction.Tags -> FileOperationKind.Tag
            is OrganizationAction.Move -> FileOperationKind.Move
        }
        val operation = FileOperation(Uuid.random().toString(), kind.name, clock.nowMillis(), rule.id, rule.name)
        val destination = (action as? OrganizationAction.Move)?.review?.folder
        val entries = selection.map { it.toTrayEntry(clock.nowMillis(), operation.id) }
        val items = entries.map { entry -> newItem(operation, entry, destination?.let { child(it, entry.name) }) }
        if (action is OrganizationAction.Move) {
            check(action.review.entries.map { it.path to it.stamp } == entries.map { it.path to it.stamp }) {
                "Selection changed. Review the destination again."
            }
        }
        dao.beginSuggestionOperation(draft, selection, operation, items)
        when (action) {
            OrganizationAction.Stage -> for ((item, entry) in items.zip(entries)) {
                try {
                    requireSource(item)
                    dao.applyStage(item, entry)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    save(item.copy(state = "Failed", issue = issue(error)))
                }
            }
            is OrganizationAction.Tags -> for (item in items) applyTags(item, action.add, action.remove, unstage = false)
            is OrganizationAction.Move -> runTransfer(operation, items, action.review, action.decisions)
        }
    }

    private suspend fun applyTags(item: FileOperationItem, add: Set<Long>, remove: Set<Long>, unstage: Boolean) {
        try {
            requireSource(item)
            val existing = dao.tagIds(item.source)
            val tags = ((existing.toSet() - remove) + add).sorted()
            dao.applyTags(item.copy(state = "Succeeded", sourceTags = encode(existing), appliedTags = encode(tags)),
                tags, unstage)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (unstage) fail(item, "Failed", issue(error))
            else save(item.copy(state = "Failed", issue = issue(error)))
        }
    }

    fun undo(operationId: String) = launchOperation {
        val operation = dao.operation(operationId) ?: return@launchOperation
        for (item in dao.operationItems(operationId).asReversed()) {
            if (item.state == "Succeeded" || item.state == "UndoConflict") undoItem(operation, item)
        }
    }

    fun restoreBackup(itemId: String) = launchOperation {
        val item = dao.operationItem(itemId) ?: return@launchOperation
        if (item.state != "NeedsReview") return@launchOperation
        val path = item.destination ?: return@launchOperation
        val backup = item.backupStamp ?: return@launchOperation
        if (storage.identify(path) != null) {
            _notice.value = "Recovery destination is occupied"
            return@launchOperation
        }
        val restored = storage.restore(item.id, backup, path)
        dao.applyUndo(item.copy(state = "Recovered", issue = null), listOf(FileMetadata.fromDomain(restored.file)),
            dao.tagIds(item.source), decode(item.previousDestinationTags))
    }

    fun discardBackup(itemId: String) = launchOperation {
        val item = dao.operationItem(itemId) ?: return@launchOperation
        if (item.state !in setOf("Succeeded", "Undone", "Recovered", "UndoConflict")) return@launchOperation
        if (item.backupStamp == null || storage.backupIdentity(item.id) != item.backupStamp) {
            _notice.value = "Recovery backup is unavailable"
            return@launchOperation
        }
        storage.discardBackup(item.id)
        save(item.copy(backupStamp = null, state = if (item.state == "Succeeded" || item.state == "UndoConflict") "BackupDiscarded" else item.state))
    }

    private suspend fun transferItem(
        operation: FileOperation,
        original: FileOperationItem,
        folder: String,
        decision: FileConflictDecision?,
        results: MutableSet<String>
    ) {
        var item = original
        try {
            val source = requireSource(item)
            var destination = requireNotNull(item.destination)
            requireWritable(folder)
            if (operation.kind == FileOperationKind.Move.name) {
                requireWritable(item.source)
                dao.addDirtyDirectory(FileDirtyDirectory(source.file.parentPath, false))
            }
            val occupied = storage.identify(destination)
            val batchCollision = destination.lowercase() in results
            if (destination == item.source && operation.kind == FileOperationKind.Move.name) {
                return failTransfer(operation, item, "Skipped", "Already in destination")
            }
            if (occupied != null || batchCollision) {
                when (decision?.policy ?: FileConflictPolicy.Skip) {
                    FileConflictPolicy.Skip -> return failTransfer(operation, item, "Skipped", "Name already exists")
                    FileConflictPolicy.KeepBoth -> destination = availableName(folder, source.file.name, results)
                    FileConflictPolicy.Overwrite -> {
                        if (batchCollision || occupied == null || occupied.file.isDirectory ||
                            occupied.file.path == source.file.path || occupied.stamp != decision?.approvedStamp
                        ) return failTransfer(operation, item, "Skipped", "Destination changed since review")
                    }
                }
            }
            val replacing = occupied?.takeIf { it.file.path == destination }
            val tags = dao.tagIds(item.source)
            item = item.copy(destination = destination, sourceTags = encode(tags), appliedTags = encode(tags),
                previousDestinationTags = encode(dao.tagIds(destination)), overwrittenStamp = replacing?.stamp)
            save(item)
            if (replacing != null) {
                item = item.copy(state = "BackingUp")
                save(item)
                val backup = storage.backup(destination, replacing.stamp, item.id)
                item = item.copy(state = "RemovingTarget", backupStamp = backup)
                save(item)
                storage.remove(destination, replacing.stamp)
            }
            item = item.copy(state = "Writing")
            save(item)
            val copied = storage.copy(item.source, item.sourceStamp, destination)
            item = item.copy(state = "Published", destinationStamp = copied.stamp)
            save(item)
            val moved = operation.kind == FileOperationKind.Move.name
            if (moved) {
                item = item.copy(state = "RemovingSource")
                save(item)
                storage.remove(item.source, item.sourceStamp)
            }
            completeTransfer(operation, item, copied, moved)
            results.add(destination.lowercase())
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            val state = if (item.state == "Prepared") "Failed" else "NeedsReview"
            failTransfer(operation, item, state, issue(error))
        }
    }

    private suspend fun completeTransfer(operation: FileOperation, item: FileOperationItem, destination: FileIdentity, moved: Boolean) {
        val prior = dao.metadata(item.source)
        val indexed = FileMetadata.fromDomain(destination.file).copy(isFavorite = prior?.isFavorite == true)
        dao.applyTransfer(item.copy(state = "Succeeded", issue = null), indexed, moved, decode(item.appliedTags), unstage = operation.ruleId == null)
    }

    private suspend fun requireSource(item: FileOperationItem): FileIdentity {
        val current = storage.identify(item.source) ?: throw FileStorageException(FileAccess.Missing)
        if (current.file.isDirectory || current.stamp != item.sourceStamp) {
            throw IllegalStateException("Source changed since staging")
        }
        return current
    }

    private suspend fun undoItem(operation: FileOperation, original: FileOperationItem) {
        var item = original
        try {
            if (operation.kind == FileOperationKind.Stage.name) {
                requireSource(item)
                dao.undoStage(item)
                return
            }
            if (operation.kind == FileOperationKind.Tag.name) {
                requireSource(item)
                if (dao.tagIds(item.source) != decode(item.appliedTags)) throw IllegalStateException("Tags changed")
                dao.applyTags(item.copy(state = "Undone", issue = null), decode(item.sourceTags), unstage = false)
                return
            }
            val destination = requireNotNull(item.destination)
            val current = storage.identify(destination)
            val moved = operation.kind == FileOperationKind.Move.name
            if (current == null || current.stamp != item.destinationStamp ||
                (moved && storage.identify(item.source) != null) ||
                dao.tagIds(destination) != decode(item.appliedTags) ||
                (moved && dao.tagIds(item.source).isNotEmpty())
            ) throw IllegalStateException("Files or tags changed since the operation")
            val backup = item.backupStamp
            if (item.overwrittenStamp != null && (backup == null || storage.backupIdentity(item.id) != backup)) {
                throw IllegalStateException("Recovery backup is unavailable")
            }
            item = item.copy(state = "Undoing")
            dao.addDirtyDirectory(FileDirtyDirectory(destination.substringBeforeLast('/').ifEmpty { "/" }, false))
            if (moved) dao.addDirtyDirectory(FileDirtyDirectory(item.source.substringBeforeLast('/').ifEmpty { "/" }, false))
            save(item)
            val restored = mutableListOf<FileMetadata>()
            if (moved) {
                val originalFile = storage.copy(destination, current.stamp, item.source)
                restored.add(FileMetadata.fromDomain(originalFile.file))
            }
            storage.remove(destination, current.stamp)
            if (backup != null) restored.add(FileMetadata.fromDomain(storage.restore(item.id, backup, destination).file))
            dao.applyUndo(item.copy(state = "Undone", issue = null), restored,
                if (moved) decode(item.sourceTags) else dao.tagIds(item.source), decode(item.previousDestinationTags))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            save(item.copy(state = if (item.state == "Undoing") "NeedsReview" else "UndoConflict", issue = issue(error)))
        }
    }

    private suspend fun recoverInterrupted() {
        for (item in dao.interruptedItems()) {
            try {
                val operation = dao.operation(item.operationId) ?: continue
                val moved = operation.kind == FileOperationKind.Move.name
                if (item.state == "Published" || item.state == "RemovingSource") {
                    val destination = item.destination?.let { storage.identify(it) }
                    if (destination != null && destination.stamp == item.destinationStamp &&
                        (!moved || storage.identify(item.source) == null)
                    ) {
                        completeTransfer(operation, item, destination, moved)
                        continue
                    }
                }
                if (item.state == "Prepared") failTransfer(operation, item, "Failed", "Interrupted before writing")
                else failTransfer(operation, item, "NeedsReview", "Interrupted during file changes")
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                save(item.copy(state = "NeedsReview", issue = issue(error)))
            }
        }
    }

    private suspend fun availableName(folder: String, name: String, results: Set<String>): String {
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.take(dot) else name
        val extension = if (dot > 0) name.substring(dot) else ""
        var index = 1
        while (true) {
            val candidate = child(folder, "$base ($index)$extension")
            if (candidate.lowercase() !in results && storage.identify(candidate) == null) return candidate
            index++
        }
    }

    private fun launchOperation(recovery: Boolean = false, action: suspend () -> Unit) {
        if (!_busy.compareAndSet(false, true)) {
            _notice.value = "An operation is already running. Try again when it finishes."
            return
        }
        scope.launch {
            coordinator.exclusive {
                try {
                    if (!recovery && privacy?.filesProtected() == true) {
                        _notice.value = "File protection active"
                        return@exclusive
                    }
                    action()
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    _notice.value = issue(error)
                }
            }
        }.invokeOnCompletion { _busy.value = false }
    }

    private fun newItem(operation: FileOperation, entry: FileTrayEntry, destination: String?) =
        FileOperationItem(Uuid.random().toString(), operation.id, entry.path, destination, entry.stamp,
            null, null, null, "Prepared", null, "", "", "")

    private suspend fun save(item: FileOperationItem) = dao.saveOperationItems(listOf(item))

    private suspend fun fail(item: FileOperationItem, state: String, message: String) {
        save(item.copy(state = state, issue = message))
        dao.setTrayIssue(item.source, message)
    }

    private suspend fun requireWritable(path: String) {
        val capability = storage.capability(path)
        if (capability.write != FileAccess.Ready) {
            val message = when (capability.issue) {
                DirectoryIssue.ReadOnlyMount -> "Storage is mounted read-only"
                DirectoryIssue.VolumeUnavailable -> "Reconnect the storage volume"
                DirectoryIssue.ProtectedPath -> "Android protects this path"
                DirectoryIssue.PermissionRequired -> "Storage permission is required"
                else -> "The path cannot be written"
            }
            throw FileStorageException(capability.write, message)
        }
    }

    private suspend fun failTransfer(operation: FileOperation, item: FileOperationItem, state: String, detail: String) {
        if (operation.ruleId == null) fail(item, state, detail)
        else save(item.copy(state = state, issue = detail))
    }

    private fun child(parent: String, name: String) = parent.trimEnd('/') + "/" + name
    private fun encode(tags: List<Long>) = tags.joinToString(",")
    private fun decode(tags: String) = tags.split(',').mapNotNull(String::toLongOrNull)
    private fun issue(error: Exception) = (error as? FileStorageException)?.detail ?: when ((error as? FileStorageException)?.reason) {
        FileAccess.Restricted -> "Storage access is limited"
        FileAccess.Missing -> "File or storage is unavailable"
        FileAccess.Error -> "Storage operation failed"
        else -> error.message ?: "File operation failed"
    }
}
