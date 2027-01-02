package com.example.androidmaiden.domain.models

import androidx.datastore.core.*
import androidx.datastore.preferences.core.*
import com.example.androidmaiden.domain.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.*
import kotlinx.serialization.*
import kotlinx.serialization.json.*
import kotlin.time.*

enum class AtomicSwapState { PendingUserConfirmation, WaitingForIdle, Validating, Committing, Active, RolledBack, Restored }
data class SwitchChoice(val active: Boolean, val fast: Boolean, val quality: Boolean, val remove: Boolean = false)
data class SwitchStatus(val phase: AtomicSwapState, val message: String = "")
@Serializable
data class RemoteVersion(val at: Long, val builds: List<ModelManifest>)

/** Single durable commit point for the active path, role pins, profile and registration. */
internal object ModelBindings {
    val destination = stringPreferencesKey("model.destination")
    val downloadTree = stringPreferencesKey("model.downloadTree")
    val paths = stringSetPreferencesKey("desktop_model_files")
    val selected = stringPreferencesKey("desktop_model_id")
    val fast = stringPreferencesKey("tier.fast")
    val quality = stringPreferencesKey("tier.quality")
    val config = stringPreferencesKey("local_model_configuration")

    /** A receipt lets Room finish publication after a crash following the DataStore commit. */
    fun receipt(id: String) = booleanPreferencesKey("published.$id")

    fun moved(id: String) = stringSetPreferencesKey("model.moved.$id")

    /** Never undo a role assigned independently after activation, or replace the old profile. */
    fun rollback(p: MutablePreferences, job: ModelManifest, previous: String, expected: Set<String>) {
        val moved = p[moved(job.id)].orEmpty()
        val roles = listOf(selected, fast, quality).filter { it.name in moved && p[it] == job.installedAt }
        check(roles.isNotEmpty() && roles.map { it.name }.toSet() == expected) {
            "Assignments changed. Review rollback again."
        }
        for (key in roles) {
            if (key != selected) {
                val other = if (key == fast) quality else fast
                check(p[other] != previous) { "The previous model now has another role. Review assignments first." }
            }
            p[key] = previous
        }
        p.remove(ModelBindings.moved(job.id))
    }

    /** Keeps all unrelated assignments and the manual override intact. */
    fun commit(p: MutablePreferences, job: ModelManifest, path: String, active: String?, choice: SwitchChoice) {
        val old = job.replaces
        val current = p[selected] ?: active
        val roles = listOf(selected to choice.active, fast to choice.fast, quality to choice.quality)
        if (old != null) {
            for ((key, move) in roles) {
                val existing = if (key == selected) current else p[key]
                if (move) {
                    check(existing == old) { "Selection changed. Review the replacement again." }
                    p[key] = path
                } else check(!choice.remove || existing != old) { "A selection still needs the previous version." }
            }
            if (!choice.remove) {
                p[moved(job.id)] = roles.filter { it.second }.map { it.first.name }.toSet()
            }
            p[config]?.let { encoded ->
                val settings = Json.decodeFromString<LocalModelConfiguration>(encoded)
                settings.profiles[old]?.let { profile ->
                    p[config] = Json.encodeToString(settings.copy(profiles = settings.profiles + (path to profile)))
                }
            }
        }
        if (p[selected] == null && current != null) p[selected] = current
        val registered = p[paths].orEmpty() + path
        p[paths] = if (choice.remove && old != null) registered - old else registered
        p[receipt(job.id)] = true
    }
}

/** Caches only immutable Hub metadata. Matching a source never grants local trust. */
@OptIn(ExperimentalTime::class)
class ModelVersions internal constructor(
    private val prefs: DataStore<Preferences>, private val files: ModelFiles, private val scope: CoroutineScope
) {
    private val guard = Mutex()
    private val json = Json { ignoreUnknownKeys = true }
    private val linksKey = stringPreferencesKey("model.sources")
    private val baselinesKey = stringPreferencesKey("model.sourceDigests")
    val sourceDigests = prefs.data.map { decode(it[baselinesKey]) }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())
    private val destinationKey = ModelBindings.destination
    val root = prefs.data.map { it[destinationKey] ?: files.suggestedRoot }
        .stateIn(scope, SharingStarted.Eagerly, files.suggestedRoot)
    val rootLabel = root.map { files.locationLabel(it) }.flowOn(Dispatchers.IO)
        .stateIn(scope, SharingStarted.WhileSubscribed(), "")
    val links = prefs.data.map { decode(it[linksKey]) }.stateIn(scope, SharingStarted.Eagerly, emptyMap())
    private val remote = MutableStateFlow<Map<String, RemoteVersion>>(emptyMap())
    val releases = remote.asStateFlow()
    private val errors = MutableStateFlow<Map<String, String>>(emptyMap())
    val issues = errors.asStateFlow()
    private val checking = MutableStateFlow(false)
    val busy = checking.asStateFlow()

    /** Returns the configured root even on first startup. */
    suspend fun destination() = prefs.data.first()[destinationKey] ?: files.suggestedRoot

    /** Saves only roots that passed a platform write probe. */
    suspend fun choose(value: String) {
        val root = files.resolveRoot(value)
        check(files.destination(root).writable) { "Select a writable model folder." }
        // The writable destination can be a path even when scanning requires a document grant.
        prefs.edit {
            it[destinationKey] = root
            if (value.startsWith("content://")) it[ModelBindings.downloadTree] = value
            else it.remove(ModelBindings.downloadTree)
        }
    }

    /** Restores verified and manually chosen source associations. */
    private fun decode(value: String?): Map<String, String> =
        value?.let { json.decodeFromString<Map<String, String>>(it) }.orEmpty()

    /** Associates a specific installation with a repository and artifact path. */
    suspend fun link(id: String, artifact: ModelManifest, automatic: Boolean = false) {
        artifact.validate()
        prefs.edit {
            val existing = decode(it[linksKey])
            if (!automatic || id !in existing || existing[id] == artifact.modelId) {
                it[linksKey] = json.encodeToString(existing + (id to artifact.modelId))
                it[baselinesKey] = json.encodeToString(decode(it[baselinesKey]) + (id to artifact.hash))
            }
        }
    }

    /** Checks only known upstreams and retains previous metadata on transient failure. */
    suspend fun refresh(installed: List<ModelManifest>, force: Boolean) = guard.withLock {
        checking.value = true
        try {
            val sources = decode(prefs.data.first()[linksKey]).values.map { it.split('/').take(2).joinToString("/") }
            for (repo in (sources + installed.map { it.repo }).distinct()) {
                val key = stringPreferencesKey("model.metadata.$repo")
                val cached = prefs.data.first()[key]?.let { runCatching { json.decodeFromString<RemoteVersion>(it) }.getOrNull() }
                if (cached != null) remote.update { it + (repo to cached) }
                val now = Clock.System.now().toEpochMilliseconds()
                if (!force && cached != null && now - cached.at in 0L until 86400000L) continue
                try {
                    val result = RemoteVersion(now, files.inspect(repo))
                    check(result.builds.isNotEmpty()) { "No compatible builds." }
                    prefs.edit { it[key] = json.encodeToString(result) }
                    remote.update { it + (repo to result) }
                    errors.update { it - repo }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    errors.update { it + (repo to "Cannot check $repo. Check network and access, then retry.") }
                }
            }
        } finally {
            checking.value = false
        }
    }
}

/** Compares artifacts within a variant. A metadata-only commit needs no download. */
fun ModelManifest.differsFrom(previous: ModelManifest): Boolean =
    files.associate { it.relativePath to (it.sha256 to it.size) } !=
        previous.files.associate { it.relativePath to (it.sha256 to it.size) }
