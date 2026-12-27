package com.example.androidmaiden.data.repository

import com.example.androidmaiden.core.experimental.time.TimeProvider
import com.example.androidmaiden.data.local.*
import com.example.androidmaiden.domain.service.DirectoryIssue
import com.example.androidmaiden.domain.service.DirectoryListing
import com.example.androidmaiden.domain.service.FileAccess
import com.example.androidmaiden.domain.service.FileStorage
import com.example.androidmaiden.domain.service.StorageCapability
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class FileStorageCoordinator {
    private val mutex = Mutex()

    private var revision = 0L

    suspend fun <T> exclusive(action: suspend () -> T): T = mutex.withLock {
        revision++
        action()
    }

    suspend fun snapshotRevision() = mutex.withLock { revision }

    suspend fun publishIfUnchanged(expected: Long, publish: suspend () -> Unit) = mutex.withLock {
        check(expected == revision) { "Storage changed during verification. Refresh the review." }
        publish()
    }
}

/** Owns Room reconciliation independently of Android storage access. */
class FileIndexer(
    private val dao: FileMetadataDao,
    private val storage: FileStorage,
    private val clock: TimeProvider,
    private val coordinator: FileStorageCoordinator
) {
    private val scanLock = Mutex()
    private var initialized = false
    private val registry = Mutex()
    private val requested = mutableMapOf<String, CompletableDeferred<FileAccess>>()

    suspend fun recoverInterrupted() = scanLock.withLock { recoverUnderLock() }

    private suspend fun recoverUnderLock() {
        if (!initialized) {
            dao.interruptScanRuns(clock.nowMillis())
            initialized = true
        }
    }

    suspend fun refresh() = coalesce("volumes") {
        recoverUnderLock()
        val volumes = storage.volumes()
        val mounted = volumes.mapTo(mutableSetOf()) { it.path }
        dao.scanVolumes().filter { it.path !in mounted }.forEach {
            dao.markVolumeUnavailable(it.path)
            dao.saveVolume(it.copy(state = FileAccess.Unavailable.name, finishedAt = clock.nowMillis()))
        }
        val outcomes = volumes.map { scanVolume(it.path) }.distinct()
        when (outcomes.size) {
            0 -> FileAccess.Unavailable
            1 -> outcomes.single()
            else -> FileAccess.Partial
        }
    }

    private suspend fun scanVolume(root: String): FileAccess {
        val prior = dao.scanVolume(root)
        val outcome = recordScan(root, recursive = true) { scanTree(root, root) }
        val finished = clock.nowMillis()
        dao.saveVolume(FileScanVolume(root, outcome.name, finished,
            if (outcome == FileAccess.Ready) finished else prior?.lastSuccessfulAt))
        return outcome
    }

    suspend fun refreshDirectory(path: String, force: Boolean = true) = coalesce("listing:$force:$path") {
        recoverUnderLock()
        val status = dao.scanDirectory(path)
        if (!force && status?.state == FileAccess.Ready.name && status.lastSuccessfulAt != null &&
            dao.dirtyDirectory(path) == null) return@coalesce FileAccess.Ready
        val root = volumeFor(path)
        recordScan(path, recursive = false) { coordinator.exclusive { reconcile(path, root).access } }
    }

    suspend fun refreshSubtree(path: String) = coalesce("tree:$path") {
        recoverUnderLock()
        val root = volumeFor(path)
        if (root == path && storage.volumes().any { it.path == root }) scanVolume(root)
        else recordScan(path, recursive = true) { scanTree(path, root) }
    }

    suspend fun checkAccess() = coalesce("access") {
        val mounted = storage.volumes().mapTo(hashSetOf()) { it.path }
        var outcome = FileAccess.Ready
        for (volume in dao.scanVolumes()) {
            val current = try {
                storage.capability(volume.path)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                StorageCapability(FileAccess.Error, FileAccess.Error, DirectoryIssue.IoFailure)
            }
            val capability = if (volume.path in mounted || current.read != FileAccess.Ready) current else
                StorageCapability(FileAccess.Unavailable, FileAccess.Unavailable, DirectoryIssue.VolumeUnavailable)
            if (capability.read != FileAccess.Ready) {
                outcome = FileAccess.Partial
                dao.markVolumeAccess(volume.path, capability.read.name, capability.issue?.name)
                dao.saveVolume(volume.copy(state = capability.read.name))
            } else if (volume.state == FileAccess.Unavailable.name || volume.state == FileAccess.Restricted.name) {
                dao.saveVolume(volume.copy(state = "Cached"))
            }
        }
        outcome
    }

    private suspend fun coalesce(key: String, action: suspend () -> FileAccess): FileAccess {
        val mine = CompletableDeferred<FileAccess>()
        val pending = registry.withLock { requested.getOrPut(key) { mine } }
        if (pending !== mine) return pending.await()
        try {
            val result = scanLock.withLock { action() }
            mine.complete(result)
            return result
        } catch (failure: Throwable) {
            mine.completeExceptionally(failure)
            throw failure
        } finally {
            withContext(NonCancellable) { registry.withLock { requested.remove(key) } }
        }
    }

    private suspend fun volumeFor(path: String): String =
        storage.volumes().firstOrNull { path == it.path || path.startsWith(it.path.trimEnd('/') + "/") }?.path
            ?: dao.scanDirectory(path)?.volume ?: path

    private suspend fun recordScan(path: String, recursive: Boolean, scan: suspend () -> FileAccess): FileAccess {
        val run = FileScanRun("${if (recursive) "tree" else "directory"}:$path", path, recursive,
            clock.nowMillis(), null, "Running")
        dao.beginScanRun(run, FileDirtyDirectory(path, recursive))
        var result = "Interrupted"
        try {
            return scan().also { result = it.name }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            result = FileAccess.Error.name
            return FileAccess.Error
        } finally {
            withContext(NonCancellable) {
                dao.saveScanRun(run.copy(finishedAt = clock.nowMillis(), state = result))
                if (result == FileAccess.Ready.name || (recursive && result == FileAccess.Partial.name)) {
                    if (recursive) dao.clearDirtyDirectory(path) else dao.clearDirtyListing(path)
                }
            }
        }
    }

    private suspend fun scanTree(path: String, root: String): FileAccess {
        val pending = ArrayDeque<String>().apply { add(path) }
        var outcome = FileAccess.Ready
        while (pending.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val directory = pending.removeLast()
            val listing = coordinator.exclusive { reconcile(directory, root) }
            val complete = listing.access == FileAccess.Ready
            if (!complete && directory == path) outcome = listing.access
            else if (!complete && outcome == FileAccess.Ready) outcome = FileAccess.Partial
            if (complete && directory != path) dao.clearDirtyListing(directory)
            listing.entries.asReversed().forEach { if (it.isDirectory) pending.add(it.path) }
        }
        return outcome
    }

    private suspend fun reconcile(directory: String, root: String): DirectoryListing {
        val listing = try {
            storage.list(directory)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            DirectoryListing(FileAccess.Error, issue = DirectoryIssue.IoFailure)
        }
        val complete = listing.access == FileAccess.Ready
        val previous = dao.scanDirectory(directory)
        val now = clock.nowMillis()
        val snapshot = FileScanDirectory(directory, root, listing.access.name,
            if (complete) now else previous?.lastSuccessfulAt, now, listing.issue?.name,
            if (complete) listing.entryCount else previous?.verifiedEntries)
        dao.reconcileDirectory(snapshot, complete, listing.entries.map(FileMetadata::fromDomain))
        return listing
    }
}
