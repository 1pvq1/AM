package com.example.androidmaiden.domain.models

import androidx.datastore.core.*
import androidx.datastore.preferences.core.*
import com.example.androidmaiden.data.local.*
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.repository.*
import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.*
import kotlinx.serialization.*
import kotlinx.serialization.json.*
import kotlin.time.*

enum class SourceIssue { Access, Missing, Empty, Unavailable }
class CatalogException(val issue: SourceIssue) : IllegalStateException(when (issue) {
    SourceIssue.Access -> "Request access and save a read token."
    SourceIssue.Missing -> "Repository missing or private."
    SourceIssue.Empty -> "No verifiable LiteRT-LM files."
    SourceIssue.Unavailable -> "Check your connection and retry."
})

data class Catalog(
    val repos: List<String> = listOf("litert-community/gemma-4-E2B-it-litert-lm", "litert-community/gemma-4-E4B-it-litert-lm"),
    val bundles: List<ModelManifest> = emptyList(), val fit: DeviceFit? = null,
    val busy: Boolean = false, val notice: String? = null, val loading: Set<String> = emptySet(),
    val issues: Map<String, SourceIssue> = emptyMap()
)

data class Review(val model: LocalAiModel, val digest: String, val changed: Boolean, val previous: String? = null)

/** Coordinates discovery, explicit trust and a single persistent transfer queue across screens. */
class ModelLibrary(
    private val scope: CoroutineScope, private val dao: ModelDao, val files: ModelFiles,
    private val prefs: DataStore<Preferences>, val repository: LocalModelRepository,
    private val schedule: (() -> Unit)? = null
) {
    val versions = ModelVersions(prefs, files, scope)
    val selectedId = prefs.data.map { it[ModelBindings.selected] }
        .stateIn(scope, SharingStarted.WhileSubscribed(), null)
    private val imports = MutableStateFlow<ImportSource?>(null)
    val importPrompt = imports.asStateFlow()
    private val permission = MutableStateFlow<ModelManifest?>(null)
    val runtimeCopy = permission.asStateFlow()
    private val switching = MutableStateFlow<Map<String, SwitchStatus>>(emptyMap())
    val swaps = switching.asStateFlow()
    private val fingerprints = MutableStateFlow<Map<String, String>>(emptyMap())
    val hashes = fingerprints.asStateFlow()
    private val json = Json { encodeDefaults = true }
    private val ledger = MutableStateFlow<List<ModelManifest>>(emptyList())
    val jobs = ledger.asStateFlow()
    private val screen = MutableStateFlow(Catalog())
    val catalog = screen.asStateFlow()
    private val pending = MutableStateFlow<Review?>(null)
    val review = pending.asStateFlow()
    private val checks = MutableStateFlow<Map<String, ModelIntegrity>>(emptyMap())
    val integrity = checks.asStateFlow()
    private val fingerprintLock = Mutex()
    private fun mark(id: String, state: ModelIntegrity) {
        checks.update { it + (id to state) }
    }
    private val serial = Mutex()
    private val commands = Mutex()
    private var active: Pair<String, Job>? = null
    private val restoredPaths = MutableStateFlow<Map<String, String>>(emptyMap())
    private val restored = scope.async(Dispatchers.IO) {
        val snapshot = prefs.data.first()
        for (row in dao.records()) {
            var job = runCatching {
                json.decodeFromString<ModelManifest>(row.manifest).also { it.validate() }
            }.getOrNull() ?: continue
            if (job.phase == Transfer.StagedReady && snapshot[ModelBindings.receipt(job.id)] == true &&
                job.installedAt in snapshot[ModelBindings.paths].orEmpty()) {
                job = job.copy(phase = Transfer.Ready)
                dao.save(ModelRecord(job.id, json.encodeToString(job)))
            }
            if (job.phase == Transfer.Ready) {
                runCatching { files.installedPath(job) }.getOrNull()?.let { path ->
                    restoredPaths.update { it + (job.id to path) }
                    job = job.copy(installedAt = path)
                }
            }
            ledger.update { it + when (job.phase) {
                Transfer.Downloading, Transfer.Verifying -> job.copy(phase = Transfer.Queued)
                else -> job
            } }
        }
    }

    init {
        scope.launch(Dispatchers.IO) {
            restored.await()
            if (jobs.value.any { it.phase == Transfer.Queued }) wake()
        }
    }

    /** Uses WorkManager on Android and application scope on desktop. */
    private fun wake() {
        schedule?.invoke() ?: scope.launch(Dispatchers.IO) { drain() }
    }

    /** Keeps catalog and credential errors separate from ongoing downloads. */
    private fun request(action: suspend () -> Unit) {
        if (screen.value.busy) return
        screen.update { it.copy(busy = true, notice = null) }
        scope.launch(Dispatchers.IO) {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                screen.update { it.copy(notice = e.message ?: "Check connection and retry.") }
            } finally {
                screen.update { it.copy(busy = false) }
            }
        }
    }

    /** Checks versions on management entry, independently of the search selection. */
    fun checkUpdates(force: Boolean = false) = scope.launch(Dispatchers.IO) {
        try {
            restored.await()
            versions.refresh(jobs.value.filter { it.phase == Transfer.Ready }, force)
            matchSources()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            screen.update { it.copy(notice = "Update check unavailable. Check storage and try again.") }
        }
    }

    /** Checks the destination before persisting it. */
    fun chooseRoot(value: String) = request {
        restored.await()
        versions.choose(value)
        refreshFit()
        if (value.startsWith("content://")) {
            repository.discoverLocalModels()
            val destination = versions.destination()
            val registered = prefs.data.first()[ModelBindings.paths].orEmpty()
            for (job in jobs.value) {
                // Provider-backed restores may need a private copy. Leave those to explicit review.
                if (job.rootId == destination && !job.rootId.startsWith("content:") &&
                    job.phase == Transfer.Ready && !job.copyRemoved && !job.corrupt && job.installedAt !in registered) {
                    change(job, Transfer.Queued, verify = true).join()
                }
            }
        }
    }

    /** Manual matching records a source without trusting or changing installed bytes. */
    fun link(model: LocalAiModel, bundle: ModelManifest) = request {
        versions.link(model.id, bundle)
        checkUpdates()
    }

    /** Rechecks current device headroom. */
    fun refreshFit() = scope.launch(Dispatchers.IO) {
        try {
            val fit = files.destination(versions.destination())
            screen.update { it.copy(fit = fit) }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            screen.update { it.copy(fit = null, notice = "Reconnect the download folder or choose another writable location.") }
        }
    }

    /** Empty search is the explicit Browse curated action. */
    fun search(query: String) = request {
        val results = when {
            query.isBlank() -> Catalog().repos
            '/' in query -> listOf(query)
            else -> files.search(query)
        }
        screen.update { Catalog(results, fit = it.fit, busy = true,
            notice = if (results.isEmpty()) "No repositories found. Try another name." else null) }
        if (query.isBlank()) inspectSources(results)
    }

    fun inspect(repo: String) = request { inspectSources(listOf(repo)) }

    /** Publish each result independently, retaining successful siblings during retries. */
    private suspend fun inspectSources(repos: List<String>) = coroutineScope {
        screen.update { it.copy(loading = repos.toSet(), issues = it.issues - repos.toSet()) }
        refreshFit()
        repos.map { repo -> launch {
            try {
                val results = files.inspect(repo)
                if (results.isEmpty()) throw CatalogException(SourceIssue.Empty)
                screen.update { state ->
                    state.copy(bundles = state.bundles.filterNot { it.repo == repo } + results)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val issue = (e as? CatalogException)?.issue ?: SourceIssue.Unavailable
                screen.update { it.copy(issues = it.issues + (repo to issue)) }
            } finally {
                screen.update { it.copy(loading = it.loading - repo) }
            }
        } }.joinAll()
        matchSources()
    }

    /** Resolves only intact, published versions to their registered locations. */
    fun installed(job: ModelManifest, models: List<LocalAiModel>): LocalAiModel? {
        if (job.phase != Transfer.Ready || job.integrity != ModelIntegrity.Verified) return null
        val path = restoredPaths.value[job.id]
        return models.firstOrNull { it.isAvailable && it.path == path }
    }

    /** Replaces or clears the secret without publishing its value to state. */
    fun credential(value: String?) = request {
        files.token(value)
        screen.update { it.copy(notice = if (value == null) "Token removed" else "Token saved") }
    }

    /** Persists progress before exposing transitions. */
    private suspend fun save(job: ModelManifest) {
        dao.save(ModelRecord(job.id, json.encodeToString(job)))
        ledger.update { rows -> if (rows.none { it.id == job.id }) rows + job else rows.map { if (it.id == job.id) job else it } }
    }

    /** Prevents implicit multi-gigabyte copies when selecting a document. */
    fun importSource(uri: String) = request {
        val source = files.source(uri)
        if (source.needsCopy) imports.value = source
        else repository.registerModelUri(source.path).getOrThrow()
    }

    /** A declined import leaves the current selection unchanged. */
    fun allowImport(accept: Boolean) {
        val source = imports.value ?: return
        imports.value = null
        if (accept) request {
            val imported = repository.registerModelUri(source.path).getOrThrow()
            authorize(imported)
        }
    }

    /** Only inactive, unassigned private copies can be reclaimed. */
    fun reclaim(model: LocalAiModel, job: ModelManifest?, runtime: LocalInferenceControls) = request {
        commands.withLock {
            val p = prefs.data.first()
            check(repository.activeModel.first()?.id != model.id && model.id !in
                listOf(p[ModelBindings.selected], p[ModelBindings.fast], p[ModelBindings.quality])) { "Switch models and unassign this copy first." }
            check(runtime.status.value.backend == null) { "Unload the runtime first." }
            if (job == null) check(files.removeImport(model.path)) { "Cannot remove this import." }
            else {
                check(job in jobs.value && job.phase == Transfer.Ready && job.rootId.startsWith("content:") && files.installedPath(job) == model.path)
                check(files.remove(job)) { "Cannot remove the private copy." }
                save(job.copy(copyRemoved = true))
            }
            repository.unregisterModel(model.id)
        }
    }

    /** Requests consent before writing a separate private cache for a shared download. */
    fun download(job: ModelManifest, replace: String? = null) {
        if (files.sharedStorage && versions.root.value.isEmpty()) {
            screen.update { it.copy(notice = "Choose a writable shared download folder first.") }
        } else if (versions.root.value.startsWith("content:")) {
            permission.value = job.copy(rootId = versions.root.value, replaces = replace)
        } else change(job, Transfer.Queued, replace = replace)
    }

    /** Uses the root displayed at confirmation, rejecting stale prompts. */
    fun allowCopy(accept: Boolean) {
        val candidate = permission.value ?: return
        permission.value = null
        if (accept && candidate.rootId == versions.root.value)
            change(candidate, Transfer.Queued, reset = candidate.phase == Transfer.Ready, replace = candidate.replaces)
    }

    /** Joins a cancelled writer before discarding partial data or starting a retry. */
    fun change(job: ModelManifest, phase: Transfer, verify: Boolean = false, reset: Boolean = false,
               replace: String? = null) =
        scope.launch(Dispatchers.IO) {
            try {
                enqueue(job, phase, verify, reset, replace)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                screen.update { it.copy(notice = e.message ?: "Cannot update the transfer. Check storage and retry.") }
            }
        }

    private suspend fun enqueue(job: ModelManifest, phase: Transfer, verify: Boolean, reset: Boolean, replace: String?) {
        restored.await()
        commands.withLock {
            val prior = ledger.value.find { it.id == job.id }
            if (prior?.phase == Transfer.StagedReady) return@withLock
            val matching = jobs.value.filter { it.phase == Transfer.Ready && it.modelId == job.modelId && !it.copyRemoved }
            val selected = repository.activeModel.first()?.id
            val old = matching.find { it.installedAt == selected } ?: matching.lastOrNull()
            val source = replace ?: old?.installedAt
                ?: versions.links.value.entries.firstOrNull { it.value == job.modelId }?.key
            if (reset && prior?.phase == Transfer.Ready) {
                if (jobs.value.any { it.replaces == prior.installedAt && it.phase !in
                        setOf(Transfer.Ready, Transfer.Cancelled) }) {
                    screen.update { it.copy(notice = "A replacement already exists. Resume or cancel it in Downloads.") }
                    return@withLock
                }
                val targetRoot = versions.destination()
                if (targetRoot.startsWith("content:") && job.rootId != targetRoot) {
                    permission.value = prior.copy(rootId = targetRoot)
                    return@withLock
                }
                val repair = prior.copy(instance = kotlin.random.Random.nextLong().toString(),
                    rootId = targetRoot.ifBlank { prior.rootId }, installedAt = null, copyRemoved = false,
                    replaces = prior.installedAt ?: files.installedPath(prior), verificationInterrupted = false, phase = Transfer.Queued, verifyOnly = false,
                    corrupt = false, issue = null, files = prior.files.map { it.copy(bytes = 0, verified = false, validator = null) })
                save(repair)
                wake()
                return@withLock
            }
            if (prior?.phase == Transfer.Ready && !verify && !reset) return@withLock
            if (phase == Transfer.Queued && prior?.phase in listOf(Transfer.Downloading, Transfer.Verifying, Transfer.Queued)) return@withLock
            active?.takeIf { it.first == job.id }?.second?.cancelAndJoin()
            val current = ledger.value.find { it.id == job.id } ?: job
            // Completion can win a race with Pause or Cancel while the writer is joining.
            if (current.phase == Transfer.StagedReady ||
                current.phase == Transfer.Ready && phase != Transfer.Queued) return@withLock
            if (phase == Transfer.Cancelled && current.verifyOnly) {
                save(current.copy(phase = Transfer.Ready, verifyOnly = false, verificationInterrupted = true, issue = "Verification cancelled. Check again before use."))
                return@withLock
            }
            if (current.verifyOnly && reset) {
                screen.update { it.copy(notice = "Cancel verification before downloading a separate repair.") }
                return@withLock
            }
            val clear = reset || phase == Transfer.Cancelled
            if (clear) files.discard(current)
            val fresh = prior == null || prior.phase == Transfer.Cancelled
            val target = if (fresh) versions.destination() else current.rootId
            if (fresh && phase == Transfer.Queued) {
                val blocker = runCatching { files.destination(target).blocker(job.total) }
                    .getOrElse { "Reconnect or choose a writable download folder." }
                if (blocker != null) {
                    screen.update { it.copy(notice = blocker) }
                    return@withLock
                }
            }
            if (fresh && files.sharedStorage && (target.isEmpty() || target.startsWith("content:") && target != job.rootId))
                return@withLock
            if (fresh && phase == Transfer.Queued) prefs.edit { it.remove(ModelBindings.receipt(current.id)) }
            save(current.copy(phase = phase, verificationInterrupted = false, issue = null, corrupt = !clear && current.corrupt,
                rootId = target,
                replaces = if (fresh) source else current.replaces, verifyOnly = !clear && (verify || current.verifyOnly),
                files = if (!clear) current.files else current.files.map { it.copy(bytes = 0, verified = false, validator = null) }))
            if (phase == Transfer.Queued) wake()
        }
    }

    /** Drains one queue even when multiple platform wakeups overlap. */
    suspend fun drain() = withContext(Dispatchers.IO) {
        restored.await()
        serial.withLock {
            while (isActive) {
                val task = commands.withLock {
                    val row = jobs.value.firstOrNull { it.phase == Transfer.Queued } ?: return@withContext
                    launch(start = CoroutineStart.LAZY) {
                        try {
                            val clock = TimeSource.Monotonic.markNow()
                            var baseline: Long? = null
                            val path = files.install(row) { checkpoint ->
                                val ms = clock.elapsedNow().inWholeMilliseconds
                                if (baseline == null) baseline = checkpoint.received
                                val delta = (checkpoint.received - checkNotNull(baseline)).coerceAtLeast(0)
                                save(checkpoint.copy(bytesPerSecond = if (ms > 0) delta * 1000 / ms else 0,
                                    elapsedSeconds = ms / 1000))
                            }
                            val staged = jobs.value.first { it.id == row.id }.copy(phase = Transfer.StagedReady,
                                verifyOnly = false, corrupt = false, copyRemoved = false, installedAt = path, issue = null)
                            if (row.verifyOnly && (row.copyRemoved ||
                                    files.sharedStorage && path !in prefs.data.first()[ModelBindings.paths].orEmpty())) {
                                publish(staged.copy(replaces = null), path, SwitchChoice(false, false, false))
                            } else if (row.verifyOnly) {
                                restoredPaths.update { it + (row.id to path) }
                                save(staged.copy(phase = Transfer.Ready))
                            } else if (row.replaces != null) {
                                save(staged)
                            } else {
                                publish(staged, path, SwitchChoice(false, false, false))
                            }
                        } catch (e: CancellationException) {
                            withContext(NonCancellable) {
                                val latest = jobs.value.first { it.id == row.id }
                                if (latest.phase != Transfer.Ready) save(latest.copy(phase = Transfer.Queued))
                            }
                            throw e
                        } catch (e: Exception) {
                            val latest = jobs.value.first { it.id == row.id }
                            val mismatch = e is IntegrityFailure
                            save(latest.copy(phase = if (row.verifyOnly) Transfer.Ready else Transfer.Failed,
                                verifyOnly = false, corrupt = mismatch || row.corrupt, issue = e.message ?: "Download interrupted. Retry to resume."))
                        }
                    }.also { active = row.id to it }
                }
                task.join()
            }
        }
    }

    /** An import must still match its approved digest. A managed file must match its entire manifest. */
    suspend fun authorize(model: LocalAiModel) = fingerprintLock.withLock {
        restored.await()
        val managed = jobs.value.find { it.installedAt == model.path && it.phase != Transfer.Cancelled }
        if (managed != null) check(managed.phase == Transfer.Ready && managed.integrity == ModelIntegrity.Verified) {
            "Re-verify or repair this managed version in Downloads."
        }
        mark(model.id, ModelIntegrity.Checking)
        fingerprints.update { it - model.id }
        pending.update { it?.takeUnless { review -> review.model.id == model.id } }
        try {
            val digest = files.fingerprint(model.path, jobs.value)
            if (managed != null) {
                check(digest == null) { "Managed source unavailable. Reconnect storage and verify again." }
                fingerprints.update { it + (model.id to managed.hash) }
            } else {
                checkNotNull(digest) { "Source unavailable. Rescan and retry." }
                fingerprints.update { it + (model.id to digest) }
                val prior = prefs.data.first()[stringPreferencesKey("trusted." + model.id)]
                if (digest != prior) {
                    pending.value = Review(model, digest, prior != null, prior)
                    mark(model.id, if (prior == null) ModelIntegrity.AwaitingTrust else ModelIntegrity.Changed)
                    error("Review the SHA-256 fingerprint in model settings before loading.")
                }
            }
            mark(model.id, ModelIntegrity.Verified)
        } catch (e: CancellationException) {
            mark(model.id, ModelIntegrity.Interrupted)
            throw e
        } catch (e: Exception) {
            if (checks.value[model.id] == ModelIntegrity.Checking) {
                val mismatch = e is IntegrityFailure
                mark(model.id, if (mismatch) ModelIntegrity.Corrupted else ModelIntegrity.Unavailable)
                if (managed != null && jobs.value.contains(managed)) {
                    save(managed.copy(corrupt = mismatch, issue = e.message ?: "Verification unavailable. Try again."))
                }
            }
            throw e
        }
    }

    /** Matches known fingerprints in either discovery order without sending local paths to the Hub. */
    private suspend fun matchSources() {
        val known = catalog.value.bundles + versions.releases.value.values.flatMap { it.builds }
        for ((id, digest) in fingerprints.value) {
            val exact = known.filter { it.hash == digest }.distinctBy { it.modelId }.singleOrNull() ?: continue
            if (id !in restoredPaths.value.values && versions.sourceDigests.value[id] != digest) {
                versions.link(id, exact, automatic = true)
            }
        }
    }

    /** Recheck all managed sidecars through the resumable queue. */
    fun review(model: LocalAiModel) = request {
        restored.await()
        val managed = jobs.value.find { it.installedAt == model.path && it.phase == Transfer.Ready }
        if (managed != null) {
            change(managed, Transfer.Queued, verify = true).join()
        } else {
            try {
                authorize(model)
                screen.update { it.copy(notice = "Fingerprint verified for " + model.name) }
            } finally {
                matchSources()
            }
        }
    }

    /** Re-read the file immediately before saving trust. A stale review can never approve new bytes. */
    fun trust(item: Review) = request {
        fingerprintLock.withLock {
            check(item == pending.value) { "Review the current fingerprint first." }
            val id = item.model.id
            mark(id, ModelIntegrity.Checking)
            try {
                val digest = files.fingerprint(item.model.path, jobs.value)
                check(digest == item.digest) { "File changed during review. Check the new fingerprint." }
                prefs.edit { it[stringPreferencesKey("trusted." + id)] = item.digest }
                mark(id, ModelIntegrity.Verified)
                screen.update { it.copy(notice = "Fingerprint saved. Retry the request.") }
            } catch (e: Exception) {
                fingerprints.update { it - id }
                mark(id, when (e) {
                    is CancellationException -> ModelIntegrity.Interrupted
                    is IntegrityFailure -> ModelIntegrity.Corrupted
                    else -> ModelIntegrity.Unavailable
                })
                throw e
            } finally {
                pending.value = null
            }
        }
    }

    /** Writes bindings before exposing the model, so current selection never flickers. */
    private suspend fun publish(job: ModelManifest, path: String, choice: SwitchChoice) {
        val activeId = repository.activeModel.first()?.id
        val old = jobs.value.find { it.phase == Transfer.Ready && it.installedAt == job.replaces }
        require(!choice.remove || old != null && old.rootId.isNotEmpty() && !old.rootId.startsWith("content:"))
        prefs.edit { ModelBindings.commit(it, job, path, activeId, choice) }
        restoredPaths.update { it + (job.id to path) }
        // DataStore is authoritative after this point. The receipt repairs a stale journal on restart.
        try {
            save(job.copy(phase = Transfer.Ready, issue = null))
            repository.discoverLocalModels()
            if (choice.remove && old != null) {
                if (files.remove(old)) save(old.copy(phase = Transfer.Cancelled))
                else screen.update { it.copy(notice = "Update active. Could not remove the previous files.") }
            }
        } catch (e: Exception) {
            screen.update { it.copy(notice = "Version committed. Restart to refresh registrations.") }
        }
    }

    /** Serializes user confirmation with engine use and rechecks the exact candidate. */
    fun confirm(job: ModelManifest, choice: SwitchChoice, runtime: ReplacementRuntime, stop: Boolean) =
        scope.launch(Dispatchers.IO) {
            commands.withLock {
                if (job.corrupt || jobs.value.none { it == job && it.phase == Transfer.StagedReady }) return@withLock
                /** Exposes progress to all open views. */
                fun status(phase: AtomicSwapState, note: String = "") {
                    switching.update { it + (job.id to SwitchStatus(phase, note)) }
                }
                status(AtomicSwapState.WaitingForIdle)
                try {
                    val old = checkNotNull(repository.availableModels.first().find { it.id == job.replaces }
                        ?: jobs.value.find { it.phase == Transfer.Ready && it.installedAt == job.replaces }
                            ?.let { LocalAiModel(checkNotNull(job.replaces), it.entry, job.replaces, isAvailable = false) }) {
                        "Reconnect the original model and rescan."
                    }
                    val path = checkNotNull(files.installedPath(job))
                    check(path == job.installedAt) { "Destination changed. Reconnect the original folder." }
                    val candidate = LocalAiModel(path, job.entry.removeSuffix(".litertlm"), path,
                        format = ModelFileFormat.LITERT_LM, sizeBytes = job.total, sourceTag = "Managed")
                    if (stop) runtime.stopCurrent()
                    runtime.replace(old, candidate, {
                        status(AtomicSwapState.Validating)
                        try {
                            check(files.fingerprint(path, listOf(job.copy(phase = Transfer.Ready))) == null) {
                                "Cannot verify the managed replacement."
                            }
                        } catch (e: IntegrityFailure) {
                            save(job.copy(corrupt = true, issue = e.message))
                            throw e
                        }
                    }) {
                        status(AtomicSwapState.Committing)
                        withContext(NonCancellable) { publish(job, path, choice) }
                    }
                    status(AtomicSwapState.Active)
                } catch (e: CancellationException) {
                    status(AtomicSwapState.RolledBack, "Activation cancelled.")
                    throw e
                } catch (e: Exception) {
                    status(AtomicSwapState.RolledBack, e.message ?: "Activation failed. Retry.")
                }
            }
        }

    /** Only offer the bindings actually moved by this activation and still pointing to it. */
    val rollbackRoles = combine(prefs.data, jobs) { values, rows ->
        rows.filter { it.phase == Transfer.Ready && it.replaces != null }.associate { row ->
            val moved = values[ModelBindings.moved(row.id)].orEmpty()
            val keys = listOf(ModelBindings.selected, ModelBindings.fast, ModelBindings.quality)
            row.id to keys.filter { it.name in moved && values[it] == row.installedAt }.map { it.name }.toSet()
        }
    }.stateIn(scope, SharingStarted.WhileSubscribed(), emptyMap())

    /** Run the same native trial as an update, preserving both versions and their independent profiles. */
    fun rollback(job: ModelManifest, roles: Set<String>, runtime: ReplacementRuntime) = scope.launch(Dispatchers.IO) {
        commands.withLock {
            fun status(phase: AtomicSwapState, message: String = "") {
                switching.update { it + (job.id to SwitchStatus(phase, message)) }
            }
            status(AtomicSwapState.WaitingForIdle)
            var committed = false
            try {
                check(job in jobs.value && job.phase == Transfer.Ready && roles.isNotEmpty()) {
                    "Version changed. Review the rollback again."
                }
                val models = repository.availableModels.first()
                val previous = checkNotNull(models.find { it.id == job.replaces && it.isAvailable }) {
                    "Reconnect the previous file or restore its runtime copy, then rescan."
                }
                // Restore with the retained model's own profile, even if the new one was edited.
                runtime.replace(previous, previous, {
                    status(AtomicSwapState.Validating)
                    authorize(previous)
                }) {
                    status(AtomicSwapState.Committing)
                    withContext(NonCancellable) {
                        prefs.edit { ModelBindings.rollback(it, job, previous.id, roles) }
                        committed = true
                    }
                }
                repository.discoverLocalModels()
                status(AtomicSwapState.Restored, "Previous version restored. Both files retained.")
            } catch (e: Exception) {
                if (committed) status(AtomicSwapState.Restored, "Rollback saved. Rescan to refresh the model list.")
                else status(AtomicSwapState.RolledBack, "Rollback stopped. Assignments unchanged. " +
                    (e.message ?: "Check the previous model and retry."))
                if (e is CancellationException) throw e
            }
        }
    }

    /** Cancelling a pending choice removes only the unpublished candidate. */
    fun reject(job: ModelManifest) = scope.launch(Dispatchers.IO) {
        commands.withLock {
            if (jobs.value.any { it == job && it.phase == Transfer.StagedReady }) {
                if (files.remove(job)) {
                    save(job.copy(phase = Transfer.Cancelled))
                    switching.update { it - job.id }
                }
                else screen.update { it.copy(notice = "Cannot remove staged files. Reconnect storage.") }
            }
        }
    }
}
