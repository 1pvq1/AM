package com.example.androidmaiden.domain.character

import com.example.androidmaiden.domain.model.AvatarArtStyle
import com.example.androidmaiden.domain.model.CharacterAction
import com.example.androidmaiden.domain.model.FrameTimeline
import com.example.androidmaiden.domain.model.PixelArtClips
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json

@Serializable
enum class ActionCategory {
    @SerialName("Idle") IDLE,
    @SerialName("Idle_Activity") IDLE_ACTIVITY,
    @SerialName("Etiquette") ETIQUETTE,
    @SerialName("Reaction") REACTION,
    @SerialName("Locomotion") LOCOMOTION,
    @SerialName("Expressions") EXPRESSIONS;

    val path: String get() = when (this) {
        IDLE -> "Idle"
        IDLE_ACTIVITY -> "Idle_Activity"
        ETIQUETTE -> "Etiquette"
        REACTION -> "Reaction"
        LOCOMOTION -> "Locomotion"
        EXPRESSIONS -> "Expressions"
    }
}

@Serializable
data class ActionId(val category: ActionCategory, val action: String, val variant: String) {
    init {
        require(action.matches(identifier) && variant.matches(identifier)) { "Invalid action ID" }
    }

    override fun toString(): String = "${category.path}.$action.$variant"

    companion object {
        private val identifier = Regex("[A-Za-z][A-Za-z0-9_]{0,63}")
        val Idle = ActionId(ActionCategory.IDLE, "Breathe", "Neutral")
        val Wave = ActionId(ActionCategory.ETIQUETTE, "Wave", "Standard")
        val ShyTap = ActionId(ActionCategory.REACTION, "Tap", "Shy")
    }
}

@Serializable
data class PoseId(val name: String) {
    init {
        require(name.matches(Regex("[a-z][a-z0-9_]{0,63}"))) { "Invalid pose ID" }
    }
}

@Serializable
enum class ActionTag { AMBIENT, GREETING, WAVE, BOW, REACTION }

@Serializable
enum class EmotionTag {
    @SerialName("neutral") NEUTRAL,
    @SerialName("warm") WARM,
    @SerialName("shy") SHY
}

enum class MotionStage { ENTER, LOOP, EXIT }

@Serializable
data class MotionTiming(val enterMs: Int, val loopMs: Int, val exitMs: Int) {
    init {
        require(enterMs in 0..60_000 && loopMs in 1..60_000 && exitMs in 0..60_000)
    }

    val durationMs: Int get() = enterMs + loopMs + exitMs

    fun stageAt(positionMs: Double): MotionStage = when {
        positionMs < enterMs -> MotionStage.ENTER
        positionMs < enterMs + loopMs || exitMs == 0 -> MotionStage.LOOP
        else -> MotionStage.EXIT
    }

    fun stageProgress(positionMs: Double, stage: MotionStage): Float {
        val fraction = when (stage) {
            MotionStage.ENTER -> positionMs / enterMs
            MotionStage.LOOP -> (positionMs - enterMs) / loopMs
            MotionStage.EXIT -> (positionMs - enterMs - loopMs) / exitMs
        }
        return fraction.coerceIn(0.0, 1.0).toFloat()
    }
}

@Serializable
enum class CharacterBackend { PIXEL_ATLAS, ILLUSTRATION_FRAMES, LAYERED, RIVE, CUBISM }

@Serializable
enum class LayeredPose {
    NEUTRAL, WAVE, SHY, WAVE_RIGHT, WAVE_BOTH,
    SMILE, CURIOUS, SLEEPY, POUT, SPARKLE, SURPRISE, DAYDREAM, HEAD_PAT, INSPECT_TEA;

    val isWave: Boolean get() = this == WAVE || this == WAVE_RIGHT || this == WAVE_BOTH
}

@Serializable
data class RiveInputs(
    val numbers: Map<String, String> = emptyMap(),
    val booleans: Map<String, String> = emptyMap(),
    val triggers: List<String> = emptyList()
)

@Serializable
data class CubismParameter(val id: String, val minimum: Float, val maximum: Float) {
    init {
        require(id.isNotBlank() && minimum.isFinite() && maximum.isFinite() && minimum < maximum)
    }
}

@Serializable
data class MotionParts(val enter: String, val loop: String, val exit: String)

@Serializable
sealed interface RendererBinding {
    val timing: MotionTiming
    val entryPose: PoseId
    val exitPose: PoseId
    val backend: CharacterBackend

    @Serializable
    @SerialName("pixel_atlas")
    data class PixelAtlas(
        val atlas: CharacterAction,
        override val timing: MotionTiming,
        override val entryPose: PoseId,
        override val exitPose: PoseId
    ) : RendererBinding {
        override val backend get() = CharacterBackend.PIXEL_ATLAS
    }

    @Serializable
    @SerialName("illustration_frames")
    data class IllustrationFrames(
        val directory: String,
        val frameDurationsMs: List<Int>,
        override val timing: MotionTiming,
        override val entryPose: PoseId,
        override val exitPose: PoseId
    ) : RendererBinding {
        override val backend get() = CharacterBackend.ILLUSTRATION_FRAMES

        @Transient
        val timeline = FrameTimeline(frameDurationsMs)

        fun framePath(index: Int): String = "$directory/$index.png"
    }

    @Serializable
    @SerialName("layered")
    data class Layered(
        val pose: LayeredPose,
        override val timing: MotionTiming,
        override val entryPose: PoseId,
        override val exitPose: PoseId,
        val previewOnly: Boolean = false
    ) : RendererBinding {
        override val backend get() = CharacterBackend.LAYERED
    }

    @Serializable
    @SerialName("rive")
    data class Rive(
        val asset: String,
        val artboard: String,
        val stateMachine: String,
        val stages: MotionParts,
        val inputs: RiveInputs = RiveInputs(),
        override val timing: MotionTiming,
        override val entryPose: PoseId,
        override val exitPose: PoseId
    ) : RendererBinding {
        override val backend get() = CharacterBackend.RIVE
    }

    @Serializable
    @SerialName("cubism")
    data class Cubism(
        val model: String,
        val motions: MotionParts,
        val parameters: Map<String, CubismParameter> = emptyMap(),
        override val timing: MotionTiming,
        override val entryPose: PoseId,
        override val exitPose: PoseId
    ) : RendererBinding {
        override val backend get() = CharacterBackend.CUBISM
    }
}

@Serializable
enum class LayeredBoundary {
    FROZEN,
    @SerialName("Deferred_2D_Transition") DEFERRED_2D_TRANSITION
}

@Serializable
data class ActionVariant(
    val id: ActionId,
    val label: String,
    val description: String,
    val bindings: List<RendererBinding>,
    val tags: Set<ActionTag> = emptySet(),
    val expression: EmotionTag = EmotionTag.NEUTRAL,
    val weight: Int = 1,
    val cooldownMs: Int = 0,
    val interruptible: Boolean = true,
    val labelResource: String? = null,
    val plannedFor: Set<CharacterBackend> = emptySet(),
    val layeredBoundary: LayeredBoundary? = null
)

@Serializable
data class ActionManifest(
    val version: Int,
    val neutralPose: PoseId,
    val actions: List<ActionVariant>
)

fun interface CharacterActionCatalog {
    suspend fun load(): ActionRegistry?
}

data class BoundAction(val variant: ActionVariant, val binding: RendererBinding) {
    val id get() = variant.id
}

/** Validates the catalog and exposes only authored bindings to playback callers. */
class ActionRegistry(private val manifest: ActionManifest, private val preview: Boolean = false) {
    fun forPreview(): ActionRegistry = if (preview) this else ActionRegistry(manifest, preview = true)

    private val byBackend: Map<CharacterBackend, Map<ActionId, BoundAction>>
    private val planned = manifest.actions.filter { it.plannedFor.isNotEmpty() }

    init {
        require(manifest.version == 2) { "Unsupported character manifest version ${manifest.version}" }
        require(manifest.actions.map { it.id }.distinct().size == manifest.actions.size) { "Duplicate action IDs" }

        val actions = manifest.actions.flatMap { variant ->
            require(variant.label.isNotBlank() && variant.description.isNotBlank())
            require(variant.weight in 1..1_000 && variant.cooldownMs in 0..600_000)
            if (variant.layeredBoundary != null) {
                require(CharacterBackend.LAYERED !in variant.plannedFor &&
                    variant.bindings.none { it is RendererBinding.Layered }) {
                    "Excluded layered action cannot be scheduled or planned: ${variant.id}"
                }
            }
            require(variant.bindings.isNotEmpty() || variant.plannedFor.isNotEmpty() || variant.layeredBoundary != null) {
                "Missing playable or planned renderer for ${variant.id}"
            }
            require(variant.bindings.distinctBy { it.backend }.size == variant.bindings.size) {
                "Duplicate renderer bindings for ${variant.id}"
            }
            variant.bindings.map { binding ->
                require(binding.backend !in variant.plannedFor) {
                    "${variant.id} is both playable and planned for ${binding.backend}"
                }
                require(binding.entryPose == manifest.neutralPose && binding.exitPose == manifest.neutralPose) {
                    "${variant.id} must enter and exit through the registered neutral pose"
                }
                if (variant.id != ActionId.Idle) {
                    require(binding.timing.enterMs > 0 && binding.timing.exitMs > 0) {
                        "${variant.id} requires entry and exit segments"
                    }
                }
                validateBinding(binding)
                BoundAction(variant, binding)
            }
        }
        byBackend = actions.filter { preview || (it.binding as? RendererBinding.Layered)?.previewOnly != true }
            .groupBy { it.binding.backend }.mapValues { (_, bindings) -> bindings.associateBy { it.id } }
        byBackend.forEach { (backend, bindings) ->
            val neutral = requireNotNull(bindings[ActionId.Idle]?.binding) { "Missing neutral action for $backend" }
            when (neutral) {
                is RendererBinding.PixelAtlas -> require(neutral.atlas == CharacterAction.IDLE)
                is RendererBinding.Layered -> require(neutral.pose == LayeredPose.NEUTRAL)
                else -> Unit
            }
        }
    }

    fun actions(backend: CharacterBackend): List<BoundAction> = byBackend[backend]?.values.orEmpty().toList()

    fun plannedActions(backend: CharacterBackend): List<ActionVariant> = planned.filter { backend in it.plannedFor }

    operator fun get(backend: CharacterBackend, id: ActionId): BoundAction? = byBackend[backend]?.get(id)

    private fun validateBinding(binding: RendererBinding) {
        when (binding) {
            is RendererBinding.PixelAtlas -> {
                val clip = PixelArtClips[binding.atlas]
                require(binding.timing.durationMs == clip.durationMs) { "${binding.atlas} has a duration mismatch" }
                require(clip.isFrameBoundary(binding.timing.enterMs) &&
                    clip.isFrameBoundary(binding.timing.enterMs + binding.timing.loopMs)) {
                    "${binding.atlas} stages must align to sprite cell boundaries"
                }
            }
            is RendererBinding.IllustrationFrames -> {
                requireResource(binding.framePath(0), ".png")
                require(binding.timing.durationMs == binding.timeline.durationMs) { "Illustration duration mismatch" }
                require(binding.timeline.isFrameBoundary(binding.timing.enterMs) &&
                    binding.timeline.isFrameBoundary(binding.timing.enterMs + binding.timing.loopMs)) {
                    "Illustration stages must align to frame boundaries"
                }
            }
            is RendererBinding.Layered -> Unit
            is RendererBinding.Rive -> {
                requireResource(binding.asset, ".riv")
                require(listOf(
                    binding.artboard, binding.stateMachine, binding.stages.enter,
                    binding.stages.loop, binding.stages.exit
                ).none(String::isBlank))
                require((binding.inputs.numbers.values + binding.inputs.booleans.values + binding.inputs.triggers)
                    .none(String::isBlank))
            }
            is RendererBinding.Cubism -> {
                requireResource(binding.model, ".model3.json")
                listOf(binding.motions.enter, binding.motions.loop, binding.motions.exit).forEach {
                    requireResource(it, ".motion3.json")
                }
            }
        }
    }

    private fun requireResource(path: String, extension: String) {
        require(path.endsWith(extension) && path.split('/').all { it.isNotBlank() && it != "." && it != ".." } &&
            ':' !in path && '\\' !in path) { "Invalid character resource reference" }
    }

    companion object {
        fun decode(json: String): ActionRegistry = ActionRegistry(Json.decodeFromString<ActionManifest>(json))
    }
}

val AvatarArtStyle.characterBackend: CharacterBackend
    get() = when (this) {
        AvatarArtStyle.PIXEL_ART -> CharacterBackend.PIXEL_ATLAS
        AvatarArtStyle.ILLUSTRATION -> CharacterBackend.ILLUSTRATION_FRAMES
        AvatarArtStyle.DETAILED_25D, AvatarArtStyle.DETAILED_SVG -> CharacterBackend.LAYERED
    }
