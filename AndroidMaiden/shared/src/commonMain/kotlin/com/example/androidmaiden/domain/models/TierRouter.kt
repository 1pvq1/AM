package com.example.androidmaiden.domain.models

import androidx.datastore.core.*
import androidx.datastore.preferences.core.*
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

enum class DispatchMode { Auto, Fast, Quality, Selected }
enum class Residency { Unloaded, Warming, Loading, Switching, Ready, FallbackActive, Error }
data class Tiers(val fast: String? = null, val quality: String? = null, val mode: DispatchMode = DispatchMode.Auto)
data class ModelSnapshot(val state: Residency = Residency.Unloaded, val model: String? = null,
    val tier: DispatchMode? = null, val notice: String? = null) {
    val stateLabel get() = if (state == Residency.FallbackActive) "Fallback active" else state.name
}
data class Route(val primary: LocalAiModel, val fallback: LocalAiModel? = null, val reason: String? = null)
sealed interface ModelAction {
    data object OpenLibrary : ModelAction
    data class Compose(val draft: String) : ModelAction
}

/** Widget hosts can observe compact status and delegate actions without owning native handles. */
interface ModelActions {
    val snapshot: StateFlow<ModelSnapshot>
    /** Forwards an action to the app host. */
    fun submit(action: ModelAction)
}

/** Selects installed models and manages chat visibility independently of the inference backend. */
class TierRouter(
    private val scope: CoroutineScope, private val prefs: DataStore<Preferences>,
    val library: ModelLibrary, private val idleMillis: Long,
    private val available: () -> Long, private val runtime: () -> LocalInferenceControls
) : ModelActions {
    private val fast = stringPreferencesKey("tier.fast")
    private val quality = stringPreferencesKey("tier.quality")
    private val mode = stringPreferencesKey("tier.mode")
    private val settings = prefs.data.map { values ->
        Tiers(values[fast], values[quality], DispatchMode.entries.find { it.name == values[mode] } ?: DispatchMode.Auto)
    }
    val tiers = settings.stateIn(scope, SharingStarted.Eagerly, Tiers())
    private val status = MutableStateFlow(ModelSnapshot())
    override val snapshot = status.asStateFlow()
    private val events = MutableSharedFlow<ModelAction>(extraBufferCapacity = 8)
    val actions = events.asSharedFlow()
    private var lifecycle: Job? = null

    /** Delegates activation without exposing native handles to the screen. */
    fun confirm(job: ModelManifest, choice: SwitchChoice, stop: Boolean) =
        library.confirm(job, choice, runtime() as ReplacementRuntime, stop)

    fun rollback(job: ModelManifest, roles: Set<String>) =
        library.rollback(job, roles, runtime() as ReplacementRuntime)

    /** Releases private storage while preserving the shared file. */
    fun reclaim(model: LocalAiModel, job: ModelManifest?) = library.reclaim(model, job, runtime())

    /** Sends only a navigation or draft event, never an inference request. */
    override fun submit(action: ModelAction) { events.tryEmit(action) }

    /** Updates assignments together so one model cannot occupy both tiers. */
    fun assign(tier: DispatchMode, id: String?) = scope.launch {
        prefs.edit {
            val key = if (tier == DispatchMode.Fast) fast else quality
            val other = if (key == fast) quality else fast
            if (id == null) it.remove(key) else {
                if (it[other] == id) it.remove(other)
                it[key] = id
            }
            it[mode] = DispatchMode.Auto.name
        }
    }

    /** Persists the manual override independently of the direct model selection. */
    fun select(value: DispatchMode) = scope.launch { prefs.edit { it[mode] = value.name } }

    /** Returns assigned candidates in priority order without silently filling an empty tier. */
    suspend fun candidates(selected: LocalAiModel, snapshot: Tiers? = null): List<LocalAiModel> {
        val t = snapshot ?: settings.first()
        if (t.mode == DispatchMode.Selected || t.fast == null && t.quality == null) return listOf(selected)
        val models = library.repository.availableModels.first().filter { it.isAvailable }
        return listOfNotNull(
            models.find { it.id == t.fast && t.mode != DispatchMode.Quality },
            models.find { it.id == t.quality && t.mode != DispatchMode.Fast }
        )
    }

    /** Chooses Quality for richer input or reasoning when headroom permits. */
    suspend fun route(selected: LocalAiModel, complex: Boolean, accepts: suspend (LocalAiModel) -> Boolean): Route {
        val t = settings.first()
        val choices = candidates(selected, t).filter { accepts(it) }
        check(choices.isNotEmpty()) { "Choose a compatible model or open Downloads. Check input types and context capacity." }
        val small = choices.find { it.id == t.fast }
        val large = choices.find { it.id == t.quality }
        if (t.mode != DispatchMode.Auto || large == null) return Route(choices.first())
        if (small != null && !complex) return Route(small)
        if (small != null && runtimeReadyId() != large.id && !roomFor(large)) return Route(small, reason = "Limited memory. Using Fast.")
        return Route(large, small)
    }

    /** A loaded Quality model already accounts for its memory. */
    private fun runtimeReadyId() = snapshot.value.takeIf { it.state == Residency.Ready && it.tier == DispatchMode.Quality }
        ?.let { tiers.value.quality }

    /** Holds a conservative native workspace reserve in addition to the model file. */
    fun roomFor(model: LocalAiModel) = available() > model.sizeBytes + (1024L shl 20)

    /** Publishes the actual resident tier, including manual loads and fallback. */
    fun report(state: Residency, model: LocalAiModel? = null, notice: String? = null) {
        val tier = when (model?.id) {
            null -> null
            tiers.value.fast -> DispatchMode.Fast
            tiers.value.quality -> DispatchMode.Quality
            else -> DispatchMode.Selected
        }
        status.value = ModelSnapshot(state, model?.name, tier, notice)
    }

    /** Warms Fast only for local chat and shortens retention under memory pressure. */
    fun visible(open: Boolean) {
        lifecycle?.cancel()
        lifecycle = scope.launch(Dispatchers.IO) {
            if (open) {
                val id = settings.first().fast ?: return@launch
                val model = library.repository.discoverLocalModels().find { it.id == id } ?: return@launch
                if (available() in 1..(512L shl 20)) return@launch
                report(Residency.Warming, model)
                runtime().initialize(model).onFailure { report(Residency.Error, model, it.message) }
            } else {
                var remaining = idleMillis
                while (remaining > 0 && available() > (512L shl 20)) {
                    delay(5000)
                    remaining -= 5000
                }
                runtime().unload()
            }
        }
    }
}
