@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)

package com.example.androidmaiden.data.repository

import com.example.androidmaiden.core.experimental.time.TimeProvider
import com.example.androidmaiden.data.local.*
import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

enum class CleanupReason {
    Duplicate, Empty, Temporary, ManagedDirectory, Apk, LargeMedia, PossibleAds, Stale
}

data class CleanupFinding(
    val file: FolderIndexEntry,
    val reason: CleanupReason,
    val app: FileAppContext? = null,
    val reviewed: CleanupFile? = null,
    val protection: String? = null,
    val keeper: String? = null,
    val sha256: String? = null
) {
    val appClutter get() = reason in setOf(
        CleanupReason.Apk, CleanupReason.LargeMedia, CleanupReason.PossibleAds, CleanupReason.Stale
    )

    val evidence: String get() = app?.source ?: when (reason) {
        CleanupReason.Apk -> "APK filename extension"
        CleanupReason.PossibleAds -> "Ad-related folder name"
        CleanupReason.LargeMedia -> "Media type and indexed size"
        CleanupReason.Stale -> "Android media folder and modification date"
        else -> ""
    }

    val eligible get() = reviewed != null && protection == null &&
        reason in setOf(CleanupReason.Duplicate, CleanupReason.Empty, CleanupReason.Temporary)
}

data class CleanupBatchResult(val succeeded: Int, val issues: Map<String, String>)

private const val DayMillis = 24 * 60 * 60 * 1000L
private const val LargeBytes = 100_000_000L

/** Reads and verifies suggestions without writing to the filesystem. All mutations run through the journal. */
class FileClearRepository(
    private val dao: FileMetadataDao,
    private val storage: CleanupStorage,
    private val clock: TimeProvider,
    private val coordinator: FileStorageCoordinator
) {
    val rules = dao.observeCleanupRules()
    val recycleBin = dao.observeRecycleBin()
    val legacyTrash = dao.getAllTrashEntries()

    suspend fun addPathRule(finding: CleanupFinding): Boolean = addPathRule(finding.file.path)

    suspend fun addPathRule(path: String): Boolean = coordinator.exclusive {
        val normalized = path.trim().trimEnd('/')
        val reviewed = inspectOrNull(normalized) ?: return@exclusive false
        val kind = if (reviewed.identity.file.isDirectory) "Folder" else "Path"
        val actualPath = reviewed.identity.file.path
        dao.saveCleanupRule(CleanupRule("$kind:${reviewed.volume}:$actualPath", kind, actualPath, reviewed.volume))
        true
    }

    suspend fun addAppRule(packageName: String) = coordinator.exclusive {
        val name = packageName.trim()
        require(Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+").matches(name)) { "Enter an Android package name" }
        dao.saveCleanupRule(CleanupRule("app:$name", "App", name, null))
    }

    suspend fun availableVolumes(): Set<String> =
        storage.roots().mapNotNull { root -> attempt { storage.volumeAt(root) }.getOrNull() }.toSet()

    suspend fun removeRule(id: String) = coordinator.exclusive { dao.removeCleanupRule(id) }

    suspend fun findings(verifyDuplicates: Boolean): List<CleanupFinding> = withContext(Dispatchers.Default) {
        val roots = (storage.roots() + dao.scanVolumes().map { it.path }).distinct()
        val entries = mutableListOf<FolderIndexEntry>()
        val directoryStatus = mutableMapOf<String, FileScanDirectory>()
        for (root in roots) {
            val index = dao.folderIndex(root)
            entries.addAll(index.entries)
            index.directories.associateByTo(directoryStatus) { it.path }
        }
        val rules = dao.cleanupRules()
        val now = clock.nowMillis()
        val result = linkedMapOf<String, CleanupFinding>()
        if (verifyDuplicates) {
            for (finding in verifiedDuplicates(entries, rules)) {
                if (reviewReason(finding.file, now) == null) result[finding.file.path] = finding
            }
        }
        for (entry in entries) {
            val reason = if (entry.isDirectory) {
                if (directoryStatus[entry.path]?.let { it.state == "Ready" && it.verifiedEntries == 0 } == true) {
                    CleanupReason.Empty
                } else null
            } else {
                reviewReason(entry, now)
            } ?: continue
            if (entry.path in result) continue
            val inspected = inspectOrNull(entry.path)
            if (inspected == null) {
                val cached = CleanupFinding(entry, reason)
                if (cached.appClutter) {
                    val volume = attempt { storage.volumeAt(entry.path) }.getOrNull()
                    val protected = volume?.let { matchingRule(rules, entry.path, it, null) }
                    result[entry.path] = cached.copy(protection = protected)
                }
                continue
            }
            val app = if (reason == CleanupReason.Apk) {
                attempt { storage.contextFor(entry.path) }.getOrNull() ?: inspected.app
            } else inspected.app
            val protected = matchingRule(rules, entry.path, inspected.volume, app)
            val actualReason = if (reason == CleanupReason.Empty && inspected.managedDirectory) CleanupReason.ManagedDirectory else reason
            val fresh = actualReason != CleanupReason.Empty ||
                attempt { storage.emptyDirectory(entry.path, inspected.identity.stamp) }.getOrNull() == true
            if (fresh) result[entry.path] = CleanupFinding(entry, actualReason, app, inspected, protected)
        }
        for (path in storage.cacheFiles(now - 7 * DayMillis)) {
            if (path in result) continue
            val inspected = inspectOrNull(path) ?: continue
            val file = inspected.identity.file
            if (!inspected.ownedCache || file.isDirectory || file.lastModified >= now - 7 * DayMillis) continue
            val entry = FolderIndexEntry(path, file.name, false, file.size, file.lastModified, dao.tagIds(path).isNotEmpty())
            result[path] = CleanupFinding(entry, CleanupReason.Temporary, inspected.app, inspected,
                matchingRule(rules, path, inspected.volume, inspected.app))
        }
        result.values.sortedWith(compareBy<CleanupFinding> { !it.eligible }.thenByDescending { it.file.size }.thenBy { it.file.path })
    }

    suspend fun duplicatesIn(scope: String): List<CleanupFinding> = withContext(Dispatchers.Default) {
        verifiedDuplicates(dao.folderIndex(scope).entries, dao.cleanupRules())
    }

    private suspend fun verifiedDuplicates(entries: List<FolderIndexEntry>, rules: List<CleanupRule>): List<CleanupFinding> {
        val sizes = entries.filter { !it.isDirectory && it.size > 0 }.groupBy { it.size }.values
        val duplicates = mutableListOf<CleanupFinding>()
        for (group in sizes) {
            if (group.size < 2) continue
            val digests = linkedMapOf<String, MutableList<CleanupFinding>>()
            for (entry in group.sortedBy { it.path }) {
                val file = inspectOrNull(entry.path) ?: continue
                if (file.identity.file.isDirectory || file.identity.file.size != entry.size) continue
                val stamp = file.identity.stamp
                val hash = dao.cleanupFingerprint(file.volume, entry.path, stamp)?.sha256
                    ?: attempt { storage.digest(entry.path, stamp) }.getOrNull()?.also {
                        dao.saveCleanupFingerprint(CleanupFingerprint(file.volume, entry.path, stamp, it))
                    } ?: continue
                val protection = matchingRule(rules, entry.path, file.volume, file.app)
                digests.getOrPut(hash) { mutableListOf() }
                    .add(CleanupFinding(entry, CleanupReason.Duplicate, file.app, file, protection, sha256 = hash))
            }
            for (matches in digests.values) {
                val keeper = matches.firstOrNull { it.protection != null } ?: matches.first()
                val key = keeper.reviewed?.identity?.objectKey
                for (match in matches) {
                    if (match.reviewed?.identity?.objectKey != key) duplicates.add(match.copy(keeper = keeper.file.path))
                }
            }
        }
        return duplicates
    }

    private fun reviewReason(entry: FolderIndexEntry, now: Long): CleanupReason? {
        val extension = entry.name.substringAfterLast('.', "").lowercase()
        val media = extension in mediaExtensions
        return when {
            extension == "apk" -> CleanupReason.Apk
            media && entry.path.split('/').any { it.lowercase() in adFolderNames } -> CleanupReason.PossibleAds
            media && entry.size >= LargeBytes -> CleanupReason.LargeMedia
            entry.lastModified > 0 && entry.lastModified < now - 90 * DayMillis &&
                entry.path.contains("/Android/media/", ignoreCase = true) -> CleanupReason.Stale
            else -> null
        }
    }

    suspend fun stage(findings: List<CleanupFinding>): CleanupBatchResult = coordinator.exclusive {
        val selected = findings.mapTo(hashSetOf()) { it.file.path }
        val eligible = findings.distinctBy { it.file.path }
        val issues = linkedMapOf<String, String>()
        var succeeded = 0
        val operation = FileOperation(id(), "Cleanup stage", clock.nowMillis())
        if (eligible.isNotEmpty()) dao.saveOperation(operation)
        for (finding in eligible) {
            val path = finding.file.path
            val item = journalItem(operation, path, finding.reviewed?.identity?.stamp.orEmpty())
            val authorization = attempt { revalidate(finding, selected) }
            val source = authorization.getOrNull()
            if (source == null) {
                val issue = message(requireNotNull(authorization.exceptionOrNull()))
                dao.saveOperationItems(listOf(item.copy(state = "Skipped", issue = issue)))
                issues[path] = issue
                continue
            }
            val entry = RecycleEntry(id(), source.volume, path, source.identity.file.name,
                source.identity.file.size, source.identity.file.isDirectory, clock.nowMillis(),
                "Preparing", finding.reason.name, null, source.identity.stamp,
                null, null, dao.tagIds(path).joinToString(","), item.id, finding.app?.packageName)
            dao.beginRecycleItem(entry, item)
            val result = attempt { stageItem(entry, item, source, finding, selected) }
            if (result.isSuccess) succeeded++
            else {
                val issue = message(requireNotNull(result.exceptionOrNull()))
                recordFailure(entry, item, issue)
                issues[path] = issue
            }
        }
        CleanupBatchResult(succeeded, issues)
    }

    private suspend fun stageItem(
        entry: RecycleEntry,
        item: FileOperationItem,
        source: CleanupFile,
        finding: CleanupFinding,
        selected: Set<String>
    ) {
        val payload = storage.stageInBin(source, entry.id)
        val expectedHash = if (entry.directory) "" else storage.digest(entry.path, source.identity.stamp)
        check(payload == RecyclePayload(expectedHash, entry.bytes, entry.directory)) { "Recycle Bin bytes could not be verified" }
        val verified = entry.copy(state = "PayloadVerified", payloadSha256 = payload.sha256)
        dao.saveRecycleEntry(verified)
        revalidate(finding, selected)
        requirePayload(verified)
        storage.removeOriginal(source)
        dao.finishRecycle(verified.copy(state = "Trashed"), item.copy(state = "Trashed"))
    }

    private suspend fun revalidate(finding: CleanupFinding, selected: Set<String>): CleanupFile {
        val old = finding.reviewed ?: error("Review this item again")
        check(finding.eligible) { finding.protection ?: "Review-only finding" }
        val file = storage.inspect(finding.file.path) ?: error("Source is unavailable")
        check(file.volume == old.volume && file.identity.stamp == old.identity.stamp) { "Source changed" }
        val protected = matchingRule(dao.cleanupRules(), finding.file.path, file.volume, file.app)
        check(protected == null) { requireNotNull(protected) }
        val path = finding.file.path
        when (finding.reason) {
            CleanupReason.Empty -> check(!file.managedDirectory && storage.emptyDirectory(path, file.identity.stamp)) {
                "Folder changed or is managed by the system or an app"
            }
            CleanupReason.Temporary -> check(file.ownedCache && file.identity.file.lastModified < clock.nowMillis() - 7 * DayMillis) {
                "File is no longer eligible cache"
            }
            CleanupReason.Duplicate -> {
                check(reviewReason(finding.file, clock.nowMillis()) == null) { "Review-only finding" }
                val keeperPath = requireNotNull(finding.keeper)
                check(keeperPath !in selected) { "Keep one verified copy" }
                val keeper = storage.inspect(keeperPath) ?: error("The keeper is unavailable")
                check(file.identity.objectKey != keeper.identity.objectKey &&
                    storage.digest(path, file.identity.stamp) == finding.sha256 &&
                    storage.digest(keeperPath, keeper.identity.stamp) == finding.sha256) { "The duplicate or keeper changed" }
            }
            else -> error("Review-only finding")
        }
        return file
    }

    suspend fun restore(binIds: Set<String>): CleanupBatchResult = coordinator.exclusive {
        changeBin(binIds, purge = false)
    }

    suspend fun purge(binIds: Set<String>): CleanupBatchResult = coordinator.exclusive {
        changeBin(binIds, purge = true)
    }

    private suspend fun changeBin(binIds: Set<String>, purge: Boolean): CleanupBatchResult {
        val issues = linkedMapOf<String, String>()
        var succeeded = 0
        val operation = FileOperation(id(), if (purge) "Cleanup purge" else "Cleanup restore", clock.nowMillis())
        if (binIds.isNotEmpty()) dao.saveOperation(operation)
        for (entryId in binIds) {
            val entry = dao.recycleEntry(entryId) ?: continue
            if (entry.state != "Trashed" && entry.state != "NeedsReview") continue
            val item = journalItem(operation, entry.path, entry.sourceStamp)
            val result = attempt {
                check(storage.volumeAt(entry.path) == entry.volume) { "Storage volume changed" }
                val expected = requirePayload(entry)
                if (purge) {
                    val protected = matchingRule(dao.cleanupRules(), entry.path, entry.volume,
                        entry.appPackage?.let { FileAppContext(it, null, "Recorded app") })
                    check(protected == null) { requireNotNull(protected) }
                } else {
                    check(storage.inspect(entry.path) == null) { "Original path is occupied" }
                }
                val running = entry.copy(state = if (purge) "Purging" else "Restoring", issue = null, journalItemId = item.id)
                dao.beginRecycleItem(running, item)
                if (purge) {
                    storage.purgeBin(entry.volume, entry.id, expected)
                    dao.finishRecycle(running.copy(state = "Purged"), item.copy(state = "Purged"))
                } else {
                    val restored = storage.restoreFromBin(entry.volume, entry.id, entry.path, expected)
                    val verified = running.copy(state = "RestoreVerified", restoreStamp = restored.stamp)
                    dao.saveRecycleEntry(verified)
                    val current = storage.inspect(entry.path)
                    check(current?.volume == entry.volume && current.identity.stamp == restored.stamp) { "Restored file changed" }
                    storage.purgeBin(entry.volume, entry.id, expected)
                    dao.finishRecycle(verified.copy(state = "Restored"), item.copy(state = "Restored"),
                        FileMetadata.fromDomain(restored.file))
                }
            }
            if (result.isSuccess) succeeded++
            else {
                val issue = message(requireNotNull(result.exceptionOrNull()))
                val pending = dao.recycleEntry(entry.id) ?: entry
                val journal = dao.operationItem(item.id)
                if (journal != null) recordFailure(pending, journal, issue)
                else {
                    dao.saveRecycleEntry(pending.copy(issue = issue))
                    dao.saveOperationItems(listOf(item.copy(state = "Skipped", issue = issue)))
                }
                issues[entry.path] = issue
            }
        }
        return CleanupBatchResult(succeeded, issues)
    }

    suspend fun recoverInterrupted() = coordinator.exclusive {
        for (entry in dao.pendingRecycleEntries()) {
            val item = dao.operationItem(entry.journalItemId) ?: continue
            val recovered = attempt {
                when (entry.state) {
                    "PayloadVerified" -> {
                        requirePayload(entry)
                        check(storage.volumeAt(entry.path) == entry.volume)
                        check(storage.inspect(entry.path) == null)
                        dao.finishRecycle(entry.copy(state = "Trashed"), item.copy(state = "Trashed"))
                    }
                    "RestoreVerified" -> {
                        check(storage.binPayload(entry.volume, entry.id) == null)
                        val restored = requireNotNull(storage.inspect(entry.path))
                        check(restored.volume == entry.volume && restored.identity.stamp == entry.restoreStamp)
                        dao.finishRecycle(entry.copy(state = "Restored"), item.copy(state = "Restored"),
                            FileMetadata.fromDomain(restored.identity.file))
                    }
                    "Purging" -> {
                        check(storage.binPayload(entry.volume, entry.id) == null)
                        dao.finishRecycle(entry.copy(state = "Purged"), item.copy(state = "Purged"))
                    }
                    else -> error("Copy did not reach a verified checkpoint")
                }
            }
            if (recovered.isFailure) recordFailure(entry, item, "Interrupted. Review the original and the Recycle Bin copy.")
        }
    }

    private suspend fun requirePayload(entry: RecycleEntry): RecyclePayload {
        val sha256 = requireNotNull(entry.payloadSha256) { "No verified Recycle Bin copy" }
        val expected = RecyclePayload(sha256, entry.bytes, entry.directory)
        check(storage.binPayload(entry.volume, entry.id) == expected) { "Recycle Bin copy is missing or changed" }
        return expected
    }

    private suspend fun recordFailure(entry: RecycleEntry, item: FileOperationItem, issue: String) {
        val current = dao.recycleEntry(entry.id) ?: entry
        dao.finishRecycle(current.copy(state = "NeedsReview", issue = issue), item.copy(state = "NeedsReview", issue = issue))
    }

    private fun matchingRule(rules: List<CleanupRule>, path: String, volume: String, app: FileAppContext?): String? =
        rules.firstNotNullOfOrNull { rule ->
            val sameVolume = rule.volume == volume
            val pathForMatch = if (volume.startsWith("removable:")) path.lowercase() else path
            val rulePath = if (volume.startsWith("removable:")) rule.value.lowercase() else rule.value
            when {
                rule.kind == "App" && rule.value == app?.packageName -> "Protected app: ${rule.value}"
                rule.kind == "Path" && sameVolume && pathForMatch == rulePath -> "Protected path"
                rule.kind == "Folder" && sameVolume &&
                    (pathForMatch == rulePath || pathForMatch.startsWith(rulePath.trimEnd('/') + "/")) -> "Protected folder"
                else -> null
            }
        }

    private suspend fun inspectOrNull(path: String): CleanupFile? = attempt { storage.inspect(path) }.getOrNull()

    private fun journalItem(operation: FileOperation, path: String, stamp: String) =
        FileOperationItem(id(), operation.id, path, null, stamp, null, null, null, "Cleanup prepared", null, "", "", "")

    private fun id() = Uuid.random().toString()

    private fun message(error: Throwable): String =
        (error as? FileStorageException)?.detail ?: error.message ?: "Could not complete this item"

    private inline fun <T> attempt(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Result.failure(error)
    }

    private companion object {
        val mediaExtensions = setOf("mp4", "mkv", "mov", "avi", "mp3", "flac", "wav", "jpg", "jpeg", "png", "webp")
        val adFolderNames = setOf("ads", "advertising", "adcache", "ad_cache")
    }
}
