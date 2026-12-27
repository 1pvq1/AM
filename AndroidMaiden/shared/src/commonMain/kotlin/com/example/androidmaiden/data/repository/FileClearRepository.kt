@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)

package com.example.androidmaiden.data.repository

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import com.example.androidmaiden.core.experimental.time.TimeProvider
import com.example.androidmaiden.data.local.*
import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

internal enum class RecycleState {
    Preparing, PayloadVerified, Trashed, Restoring, RestoreVerified, Restored, Purging, Purged, NeedsReview;

    companion object {
        fun decode(raw: String) = entries.firstOrNull { it.name == raw } ?: NeedsReview
    }
}

enum class CleanupReason {
    Manual, Duplicate, Empty, Temporary, ManagedDirectory, Apk, LargeMedia, PossibleAds, Stale, EmptyFile, OlderDownload, PossibleRemnant
}

data class CleanupFinding(
    val file: FolderIndexEntry,
    val reason: CleanupReason,
    val app: FileAppContext? = null,
    val reviewed: CleanupFile? = null,
    val protection: String? = null,
    val keeper: String? = null,
    val sha256: String? = null,
    val generation: String? = null,
    val keeperStamp: String? = null,
    val keeperVolume: String? = null
) {
    val appClutter get() = reason in setOf(
        CleanupReason.Apk, CleanupReason.LargeMedia, CleanupReason.PossibleAds, CleanupReason.Stale, CleanupReason.PossibleRemnant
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
    private val coordinator: FileStorageCoordinator,
    private val privacy: SettingsRepository? = null,
    private val indexer: FileIndexer? = null
) {
    private val reviewLock = Mutex()
    val rules = dao.observeCleanupRules()
    val recycleBin = dao.observeRecycleBin()
    val legacyTrash = dao.getAllTrashEntries()

    suspend fun addPathRule(finding: CleanupFinding): Boolean = addPathRule(finding.file.path)

    suspend fun addPathRule(path: String): Boolean = coordinator.exclusive {
        check(privacy?.filesProtected() != true) { "File protection active" }
        val normalized = path.trim().trimEnd('/')
        val reviewed = inspectOrNull(normalized) ?: return@exclusive false
        val kind = if (reviewed.identity.file.isDirectory) "Folder" else "Path"
        val actualPath = reviewed.identity.file.path
        dao.saveCleanupRule(CleanupRule("$kind:${reviewed.volume}:$actualPath", kind, actualPath, reviewed.volume))
        true
    }

    suspend fun addAppRule(packageName: String) = coordinator.exclusive {
        check(privacy?.filesProtected() != true) { "File protection active" }
        val name = packageName.trim()
        require(Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+").matches(name)) { "Enter an Android package name" }
        dao.saveCleanupRule(CleanupRule("app:$name", "App", name, null))
    }

    suspend fun availableVolumes(): Set<String> =
        storage.roots().mapNotNull { root -> attempt { storage.volumeAt(root) }.getOrNull() }.toSet()

    suspend fun removeRule(id: String) = coordinator.exclusive {
        check(privacy?.filesProtected() != true) { "File protection active" }
        dao.removeCleanupRule(id)
    }

    val downloadDays = privacy?.downloadDays ?: flowOf(180)

    suspend fun savedReview() = dao.cleanReview()
    suspend fun totals(review: CleanReview) = dao.cleanTotals(review.generation)
    suspend fun page(review: CleanReview, reason: CleanupReason?, query: String, exact: String?, limit: Int, offset: Int) =
        dao.cleanPage(review.generation, reason?.name, query.trim(), exact, limit, offset).map { it.finding() }

    suspend fun verifyStorage() = indexer?.refresh()

    suspend fun findings(verifyDuplicates: Boolean): List<CleanupFinding> {
        val review = refreshReview(verifyDuplicates)
        return page(review, null, "", null, Int.MAX_VALUE, 0)
    }

    suspend fun refreshReview(verifyDuplicates: Boolean, progress: (Int) -> Unit = {}): CleanReview =
        withContext(Dispatchers.Default) {
            reviewLock.withLock { collectReview(verifyDuplicates, progress) }
        }

    private suspend fun collectReview(verifyDuplicates: Boolean, progress: (Int) -> Unit): CleanReview {
        val revision = coordinator.snapshotRevision()
        var checked = 0
        fun advance() {
            checked++
            if (checked % 32 == 0) progress(checked)
        }
        val days = downloadDays.first()
        val now = clock.nowMillis()
        val generation = id()
        val volumes = dao.scanVolumes()
        val mounted = storage.roots()
        // A removed card can disappear from both the provider and the current index.
        val previous = dao.cleanReview()?.volumeMap().orEmpty()
        val roots = (mounted + volumes.map { it.path } + previous.keys).distinct()
        val identities = mutableMapOf<String, String>()
        val unavailable = mutableSetOf<String>()
        val missed = mutableSetOf<String>()
        val incomplete = mutableSetOf<String>()
        for (root in roots) {
            val identity = if (root in mounted) attempt { storage.volumeAt(root) }.getOrNull() else null
            if (identity == null) {
                unavailable.add(root)
                continue
            }
            identities[root] = identity
            incomplete.addAll(dao.incompletePaths(root, "$root/", "${root}0"))
        }
        val rules = dao.cleanupRules()
        val result = linkedMapOf<String, CleanupFinding>()
        fun reason(entry: FolderIndexEntry) = reviewReason(entry, now, days, roots)
        val evidence = mutableMapOf<String, CleanupFinding>()
        if (verifyDuplicates) {
            forEachDuplicate(identities.keys, rules, missed, ::advance) { finding ->
                if (reason(finding.file) == null) result[finding.file.path] = finding
                else evidence[finding.file.path] = finding
            }
        }
        for (root in identities.keys) {
            var cursor = ""
            while (true) {
                val batch = dao.reviewCandidates("$root/", "${root}0", cursor, LargeBytes, now - days * DayMillis)
                if (batch.isEmpty()) break
                cursor = batch.last().path
                for (entry in batch) {
                    currentCoroutineContext().ensureActive()
                    advance()
                    val candidate = if (entry.isDirectory) CleanupReason.Empty else reason(entry)
                    if (candidate == null || entry.path in result) continue
                    val inspected = inspectOrNull(entry.path)
                    if (inspected == null) {
                        missed.add(entry.path)
                        if (!entry.isDirectory) result[entry.path] = CleanupFinding(entry, candidate)
                        continue
                    }
                    val file = inspected.identity.file
                    if (file.isDirectory != entry.isDirectory || (!entry.isDirectory && file.size != entry.size) ||
                        file.lastModified != entry.lastModified) {
                        missed.add(entry.path)
                        continue
                    }
                    val app = if (candidate == CleanupReason.Apk) {
                        attempt { storage.contextFor(entry.path) }.onFailure { missed.add(entry.path) }.getOrNull() ?: inspected.app
                    } else inspected.app
                    val actual = when {
                        candidate == CleanupReason.Empty && inspected.managedDirectory -> CleanupReason.ManagedDirectory
                        candidate == CleanupReason.Stale && app != null && app.installed != true -> CleanupReason.PossibleRemnant
                        else -> candidate
                    }
                    if (actual == CleanupReason.Empty && attempt {
                            storage.emptyDirectory(entry.path, inspected.identity.stamp)
                        }.onFailure { missed.add(entry.path) }.getOrNull() != true) continue
                    val duplicate = evidence[entry.path]?.takeIf { it.reviewed?.identity?.stamp == inspected.identity.stamp }
                    result[entry.path] = CleanupFinding(entry, actual, app, inspected,
                        matchingRule(rules, entry.path, inspected.volume, app), keeper = duplicate?.keeper,
                        keeperStamp = duplicate?.keeperStamp, keeperVolume = duplicate?.keeperVolume, sha256 = duplicate?.sha256)
                }
            }
        }
        val cache = attempt { storage.cacheFiles(now - 7 * DayMillis) }
        for (path in cache.getOrNull().orEmpty()) {
            if (path in result) continue
            val inspected = inspectOrNull(path)
            if (inspected == null) {
                missed.add(path)
                continue
            }
            val file = inspected.identity.file
            if (!inspected.ownedCache || file.isDirectory || file.lastModified >= now - 7 * DayMillis) continue
            val entry = FolderIndexEntry(path, file.name, false, file.size, file.lastModified, dao.tagIds(path).isNotEmpty())
            result[path] = CleanupFinding(entry, CleanupReason.Temporary, inspected.app, inspected,
                matchingRule(rules, path, inspected.volume, inspected.app))
        }
        val rows = result.mapValuesTo(mutableMapOf()) { (path, item) ->
            val volume = item.reviewed?.volume ?: identities.entries.firstOrNull { path.startsWith(it.key + "/") }?.value.orEmpty()
            item.row(generation, volume)
        }
        val issues = unavailable.size + missed.size + incomplete.size + volumes.count { it.state != "Ready" && it.path in mounted } +
            (if (cache.isFailure) 1 else 0)
        if (issues > 0 || mounted.isEmpty()) {
            // Keep inaccessible evidence for display only. Missing entries in complete listings disappear.
            for (old in dao.previousFindings()) {
                if (rows[old.path]?.cached == false) continue
                if (old.path in missed || old.volume !in identities.values || cache.isFailure && old.ownedCache ||
                    old.path.substringBeforeLast('/') in incomplete || old.path in incomplete ||
                    old.keeper != null && (old.keeper in missed || unavailable.any { old.keeper.startsWith("$it/") })) {
                    rows[old.path] = old.copy(generation = generation, cached = true)
                }
            }
        }
        val status = when {
            identities.isEmpty() -> "Unavailable"
            issues > 0 -> "Partial"
            else -> "Ready"
        }
        val review = CleanReview("all", generation, clock.nowMillis(), status, issues, days, verifyDuplicates,
            Json.encodeToString(previous.filterKeys { it in unavailable } + identities))
        val published = rows.values.toList()
        currentCoroutineContext().ensureActive()
        coordinator.publishIfUnchanged(revision) {
            check(storage.roots().toSet() == mounted.toSet() && identities.all { (path, id) -> storage.volumeAt(path) == id } &&
                dao.cleanupRules() == rules && downloadDays.first() == days) { "Review scope changed. Refresh to try again." }
            dao.publishCleanReview(review, published)
        }
        return review
    }

    suspend fun duplicatesIn(scope: String): List<CleanupFinding> = withContext(Dispatchers.Default) {
        val result = mutableListOf<CleanupFinding>()
        forEachDuplicate(setOf(scope.trimEnd('/')), dao.cleanupRules(), mutableSetOf(), {}) { result.add(it) }
        result
    }

    private suspend fun forEachDuplicate(
        roots: Set<String>, rules: List<CleanupRule>, missed: MutableSet<String>,
        advance: () -> Unit, found: (CleanupFinding) -> Unit
    ) {
        var after = 0L
        while (roots.isNotEmpty()) {
            val sizes = dao.duplicateSizes(after)
            if (sizes.isEmpty()) break
            after = sizes.last()
            var lastSize = 0L
            var lastPath = ""
            val group = mutableListOf<FolderIndexEntry>()
            while (true) {
                val page = dao.duplicateCandidates(sizes, lastSize, lastPath)
                if (page.isEmpty()) break
                for (entry in page) {
                    if (entry.size != lastSize && group.isNotEmpty()) {
                        verifyGroup(group, rules, missed, advance, found)
                        group.clear()
                    }
                    lastSize = entry.size
                    lastPath = entry.path
                    if (roots.any { root -> entry.path.startsWith("$root/") }) group.add(entry)
                }
            }
            verifyGroup(group, rules, missed, advance, found)
        }
    }

    private suspend fun verifyGroup(
        group: List<FolderIndexEntry>, rules: List<CleanupRule>, missed: MutableSet<String>,
        advance: () -> Unit, found: (CleanupFinding) -> Unit
    ) {
        if (group.size < 2) return
        val digests = linkedMapOf<String, MutableList<CleanupFinding>>()
        for (entry in group) {
            currentCoroutineContext().ensureActive()
            advance()
            val file = inspectOrNull(entry.path)
            if (file == null) {
                missed.add(entry.path)
                continue
            }
            if (file.identity.file.isDirectory || file.identity.file.size != entry.size ||
                file.identity.file.lastModified != entry.lastModified) {
                missed.add(entry.path)
                continue
            }
            val stamp = file.identity.stamp
            val hash = dao.cleanupFingerprint(file.volume, entry.path, stamp)?.sha256
                ?: attempt { storage.digest(entry.path, stamp) }.onFailure { missed.add(entry.path) }.getOrNull()?.also {
                    dao.saveCleanupFingerprint(CleanupFingerprint(file.volume, entry.path, stamp, it))
                } ?: continue
            val protection = matchingRule(rules, entry.path, file.volume, file.app)
            digests.getOrPut(hash) { mutableListOf() }
                .add(CleanupFinding(entry, CleanupReason.Duplicate, file.app, file, protection, sha256 = hash))
        }
        for (matches in digests.values) {
            val keeper = matches.firstOrNull { it.protection != null } ?: matches.first()
            val original = requireNotNull(keeper.reviewed)
            for (match in matches) {
                if (match.reviewed?.identity?.objectKey != original.identity.objectKey) {
                    found(match.copy(keeper = keeper.file.path, keeperStamp = original.identity.stamp,
                        keeperVolume = original.volume))
                }
            }
        }
    }

    private fun reviewReason(entry: FolderIndexEntry, now: Long, days: Int, roots: List<String>): CleanupReason? {
        val extension = entry.name.substringAfterLast('.', "").lowercase()
        val media = extension in mediaExtensions
        return when {
            entry.size == 0L -> CleanupReason.EmptyFile
            extension == "apk" -> CleanupReason.Apk
            entry.lastModified > 0 && entry.lastModified <= now - days * DayMillis && roots.any { root ->
                entry.path.startsWith("$root/Download/", ignoreCase = true) ||
                    entry.path.startsWith("$root/Downloads/", ignoreCase = true)
            } -> CleanupReason.OlderDownload
            media && entry.path.split('/').any { it.lowercase() in adFolderNames } -> CleanupReason.PossibleAds
            media && entry.size >= LargeBytes -> CleanupReason.LargeMedia
            entry.lastModified > 0 && entry.lastModified < now - 90 * DayMillis &&
                entry.path.contains("/Android/media/", ignoreCase = true) -> CleanupReason.Stale
            else -> null
        }
    }

    internal suspend fun recycleFile(expected: FileIdentity): CleanupBatchResult = coordinator.exclusive {
        check(privacy?.filesProtected() != true)
        val file = expected.file
        val source = requireNotNull(storage.inspect(file.path))
        check(!file.isDirectory && !source.identity.file.isDirectory &&
            source.identity.objectKey == expected.objectKey && source.identity.stamp == expected.stamp)
        val entry = FolderIndexEntry(file.path, file.name, false, file.size, file.lastModified, false)
        val app = storage.contextFor(file.path) ?: source.app
        check(matchingRule(dao.cleanupRules(), file.path, source.volume, app) == null)
        stageLocked(listOf(CleanupFinding(entry, CleanupReason.Manual, app, source)))
    }

    suspend fun stage(findings: List<CleanupFinding>): CleanupBatchResult = coordinator.exclusive {
        require(findings.none { it.reason == CleanupReason.Manual })
        stageLocked(findings)
    }

    private suspend fun stageLocked(findings: List<CleanupFinding>): CleanupBatchResult {
        check(privacy?.filesProtected() != true) { "File protection active" }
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
                RecycleState.Preparing.name, finding.reason.name, null, source.identity.stamp,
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
        return CleanupBatchResult(succeeded, issues)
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
        val verified = entry.copy(state = RecycleState.PayloadVerified.name, payloadSha256 = payload.sha256)
        dao.saveRecycleEntry(verified)
        revalidate(finding, selected)
        requirePayload(verified)
        storage.removeOriginal(source)
        dao.finishRecycle(verified.copy(state = RecycleState.Trashed.name), item.copy(state = RecycleState.Trashed.name))
    }

    private suspend fun revalidate(finding: CleanupFinding, selected: Set<String>): CleanupFile {
        finding.generation?.let { check(dao.cleanReview()?.generation == it) { "Review has changed" } }
        val old = finding.reviewed ?: error("Review this item again")
        check(finding.reason == CleanupReason.Manual || finding.eligible) { finding.protection ?: "Review-only finding" }
        val file = storage.inspect(finding.file.path) ?: error("Source is unavailable")
        check(file.volume == old.volume && file.identity.stamp == old.identity.stamp) { "Source changed" }
        val protected = matchingRule(dao.cleanupRules(), finding.file.path, file.volume, file.app)
        check(protected == null) { requireNotNull(protected) }
        val path = finding.file.path
        when (finding.reason) {
            CleanupReason.Manual -> check(!file.identity.file.isDirectory)
            CleanupReason.Empty -> check(!file.managedDirectory && storage.emptyDirectory(path, file.identity.stamp)) {
                "Folder changed or is managed by the system or an app"
            }
            CleanupReason.Temporary -> check(file.ownedCache && file.identity.file.lastModified < clock.nowMillis() - 7 * DayMillis) {
                "File is no longer eligible cache"
            }
            CleanupReason.Duplicate -> {
                check(reviewReason(finding.file, clock.nowMillis(), downloadDays.first(), storage.roots()) == null) { "Review-only finding" }
                val keeperPath = requireNotNull(finding.keeper)
                check(keeperPath !in selected) { "Keep one verified copy" }
                val keeper = storage.inspect(keeperPath) ?: error("The keeper is unavailable")
                check(keeper.identity.stamp == finding.keeperStamp && keeper.volume == finding.keeperVolume &&
                    file.identity.objectKey != keeper.identity.objectKey &&
                    storage.digest(path, file.identity.stamp) == finding.sha256 &&
                    storage.digest(keeperPath, keeper.identity.stamp) == finding.sha256) { "The duplicate or keeper changed" }
            }
            else -> error("Review-only finding")
        }
        return file
    }

    suspend fun restore(binIds: Set<String>): CleanupBatchResult = coordinator.exclusive {
        check(privacy?.filesProtected() != true) { "File protection active" }
        changeBin(binIds, purge = false)
    }

    suspend fun purge(binIds: Set<String>): CleanupBatchResult = coordinator.exclusive {
        check(privacy?.filesProtected() != true) { "File protection active" }
        changeBin(binIds, purge = true)
    }

    private suspend fun changeBin(binIds: Set<String>, purge: Boolean): CleanupBatchResult {
        val issues = linkedMapOf<String, String>()
        var succeeded = 0
        val operation = FileOperation(id(), if (purge) "Cleanup purge" else "Cleanup restore", clock.nowMillis())
        if (binIds.isNotEmpty()) dao.saveOperation(operation)
        for (entryId in binIds) {
            val entry = dao.recycleEntry(entryId) ?: continue
            if (entry.state != RecycleState.Trashed.name && entry.state != RecycleState.NeedsReview.name) continue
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
                val running = entry.copy(state = if (purge) RecycleState.Purging.name else RecycleState.Restoring.name, issue = null, journalItemId = item.id)
                dao.beginRecycleItem(running, item)
                if (purge) {
                    storage.purgeBin(entry.volume, entry.id, expected)
                    dao.finishRecycle(running.copy(state = RecycleState.Purged.name), item.copy(state = RecycleState.Purged.name))
                } else {
                    val restored = storage.restoreFromBin(entry.volume, entry.id, entry.path, expected)
                    val verified = running.copy(state = RecycleState.RestoreVerified.name, restoreStamp = restored.stamp)
                    dao.saveRecycleEntry(verified)
                    val current = storage.inspect(entry.path)
                    check(current?.volume == entry.volume && current.identity.stamp == restored.stamp) { "Restored file changed" }
                    storage.purgeBin(entry.volume, entry.id, expected)
                    dao.finishRecycle(verified.copy(state = RecycleState.Restored.name), item.copy(state = RecycleState.Restored.name),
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
                when (RecycleState.decode(entry.state)) {
                    RecycleState.PayloadVerified -> {
                        requirePayload(entry)
                        check(storage.volumeAt(entry.path) == entry.volume)
                        check(storage.inspect(entry.path) == null)
                        dao.finishRecycle(entry.copy(state = RecycleState.Trashed.name), item.copy(state = RecycleState.Trashed.name))
                    }
                    RecycleState.RestoreVerified -> {
                        check(storage.binPayload(entry.volume, entry.id) == null)
                        val restored = requireNotNull(storage.inspect(entry.path))
                        check(restored.volume == entry.volume && restored.identity.stamp == entry.restoreStamp)
                        dao.finishRecycle(entry.copy(state = RecycleState.Restored.name), item.copy(state = RecycleState.Restored.name),
                            FileMetadata.fromDomain(restored.identity.file))
                    }
                    RecycleState.Purging -> {
                        check(storage.binPayload(entry.volume, entry.id) == null)
                        dao.finishRecycle(entry.copy(state = RecycleState.Purged.name), item.copy(state = RecycleState.Purged.name))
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
        dao.finishRecycle(current.copy(state = RecycleState.NeedsReview.name, issue = issue), item.copy(state = RecycleState.NeedsReview.name, issue = issue))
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
