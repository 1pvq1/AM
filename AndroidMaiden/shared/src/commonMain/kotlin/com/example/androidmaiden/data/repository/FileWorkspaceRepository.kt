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

enum class FileOperationKind { Move, Copy, Tag }
enum class FileConflictPolicy { Skip, KeepBoth, Overwrite }

data class FileConflict(val source: String, val destination: String, val stamp: String?)
data class FileConflictDecision(val policy: FileConflictPolicy, val approvedStamp: String?)
data class TransferReview(val folder: String, val folderKey: String, val conflicts: List<FileConflict>, val entries: List<FileTrayEntry>)

class FileWorkspaceRepository(
    private val dao: FileMetadataDao,
    private val storage: FileStorage,
    private val clock: TimeProvider,
    private val scope: CoroutineScope,
    private val coordinator: FileStorageCoordinator,
    private val indexer: FileIndexer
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
        launchOperation { recoverInterrupted() }
        scope.launch { indexer.recoverInterrupted() }
    }

    fun clearNotice() { _notice.value = null }

    suspend fun saveSetting(key: String, value: String) {
        dao.saveSetting(FileWorkspaceSetting(key, value))
    }

    suspend fun volumesNow() = storage.volumes()

    suspend fun browse(path: String): DirectoryListing = storage.list(path)

    suspend fun refreshDirectory(path: String) = indexer.refreshDirectory(path)

    suspend fun refreshSubtree(path: String) = indexer.refreshSubtree(path)

    val scanRuns = dao.observeScanRuns()

    suspend fun stage(path: String) {
        try {
            val identity = storage.identify(path) ?: throw FileStorageException(FileAccess.Missing)
            val file = identity.file
            if (file.isDirectory) return
            dao.stageFile(FileTrayEntry(file.path, file.name, file.size, identity.stamp, clock.nowMillis(), null))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _notice.value = issue(error)
        }
    }

    suspend fun unstage(path: String) = dao.unstageFile(path)

    suspend fun review(folder: String): TransferReview {
        val directory = storage.identify(folder)?.takeIf { it.file.isDirectory }
            ?: throw FileStorageException(FileAccess.Missing)
        val conflicts = mutableListOf<FileConflict>()
        val plannedNames = mutableSetOf<String>()
        val entries = dao.stagedFiles()
        for (entry in entries) {
            val path = child(folder, entry.name)
            val target = storage.identify(path)
            if (!plannedNames.add(entry.name.lowercase()) || target != null) {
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
            try {
                val directory = storage.identify(review.folder)
                if (directory == null || !directory.file.isDirectory || directory.objectKey != review.folderKey) {
                    throw FileStorageException(FileAccess.Missing, "Destination folder changed or is unavailable")
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val reason = issue(error)
                for (item in items) fail(item, "Failed", reason)
                return@launchOperation
            }
            val results = mutableSetOf<String>()
            for (item in items) {
                transferItem(operation, item, review.folder, decisions[item.source], results)
            }
        }
    }

    fun changeTags(add: Set<Long>, remove: Set<Long>) = launchOperation {
        if (add.isEmpty() && remove.isEmpty()) return@launchOperation
        val entries = dao.stagedFiles()
        if (entries.isEmpty()) return@launchOperation
        val operation = FileOperation(Uuid.random().toString(), FileOperationKind.Tag.name, clock.nowMillis())
        val items = entries.map { newItem(operation, it, null) }
        dao.beginOperation(operation, items)
        for (item in items) {
            try {
                requireSource(item)
                val existing = dao.tagIds(item.source)
                val tags = ((existing.toSet() - remove) + add).sorted()
                dao.applyTags(item.copy(state = "Succeeded", sourceTags = encode(existing), appliedTags = encode(tags)),
                    tags, unstage = true)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                fail(item, "Failed", issue(error))
            }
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
            val occupied = storage.identify(destination)
            val batchCollision = destination.lowercase() in results
            if (destination == item.source && operation.kind == FileOperationKind.Move.name) {
                return fail(item, "Skipped", "Already in destination")
            }
            if (occupied != null || batchCollision) {
                when (decision?.policy ?: FileConflictPolicy.Skip) {
                    FileConflictPolicy.Skip -> return fail(item, "Skipped", "Name already exists")
                    FileConflictPolicy.KeepBoth -> destination = availableName(folder, source.file.name, results)
                    FileConflictPolicy.Overwrite -> {
                        if (batchCollision || occupied == null || occupied.file.isDirectory ||
                            occupied.file.path == source.file.path || occupied.stamp != decision?.approvedStamp
                        ) return fail(item, "Skipped", "Destination changed since review")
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
            completeTransfer(item, copied, moved)
            results.add(destination.lowercase())
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            val state = if (item.state == "Prepared") "Failed" else "NeedsReview"
            fail(item, state, issue(error))
        }
    }

    private suspend fun completeTransfer(item: FileOperationItem, destination: FileIdentity, moved: Boolean) {
        val prior = dao.metadata(item.source)
        val indexed = FileMetadata.fromDomain(destination.file).copy(isFavorite = prior?.isFavorite == true)
        dao.applyTransfer(item.copy(state = "Succeeded", issue = null), indexed, moved, decode(item.appliedTags))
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
                        completeTransfer(item, destination, moved)
                        continue
                    }
                }
                if (item.state == "Prepared") fail(item, "Failed", "Interrupted before writing")
                else fail(item, "NeedsReview", "Interrupted during file changes")
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                fail(item, "NeedsReview", issue(error))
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

    private fun launchOperation(action: suspend () -> Unit) {
        if (!_busy.compareAndSet(false, true)) return
        scope.launch {
            coordinator.exclusive {
                try {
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
