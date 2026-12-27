package com.example.androidmaiden.domain.character

import com.example.androidmaiden.domain.model.AvatarChatState
import com.example.androidmaiden.domain.model.AvatarGaze
import com.example.androidmaiden.domain.model.AvatarPhase
import com.example.androidmaiden.domain.model.CharacterPlayback
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random
import kotlin.time.TimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select

enum class ActionSource { AMBIENT, AGENT, MANUAL, PREVIEW }

data class BaseLayer(
    val breathing: Float = 0f,
    val microSway: Float = 0f,
    val hairSwing: Float = 0f,
    val ribbonSwing: Float = 0f,
    val skirtSwing: Float = 0f
)

data class BodyTrack(
    val action: ActionId = ActionId.Idle,
    val instance: Long = 0,
    val source: ActionSource? = null,
    val stage: MotionStage = MotionStage.LOOP,
    val stageProgress: Float = 0f,
    val positionMs: Double = 0.0,
    val durationMs: Int = 2440,
    val intensity: Float = 1f,
    val poseWeight: Float = 1f,
    val headRollDegrees: Float = 0f,
    val replyNod: Float = 0f
) {
    val progress: Float get() = (positionMs / durationMs).toFloat()
}

data class FaceTrack(
    val gaze: AvatarGaze = AvatarGaze.Center,
    val blinksPerMinute: Float = 60_000f / BLINK_INTERVAL_MS,
    val blink: Float = 0f,
    val expression: EmotionTag = EmotionTag.NEUTRAL,
    val expressionWeight: Float = 0f,
    val mouthOpenness: Float = 0f
)

data class CharacterRenderState(
    val phase: AvatarPhase = AvatarPhase.Idle,
    val base: BaseLayer = BaseLayer(),
    val body: BodyTrack = BodyTrack(),
    val face: FaceTrack = FaceTrack()
)

/** All positions use the same units. Positive gaze points right and down. */
data class CharacterPointer(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val originX: Float = width / 2f,
    val originY: Float = height / 2f
) {
    fun normalized(): AvatarGaze {
        if (width <= 0f || height <= 0f) return AvatarGaze.Center
        val horizontal = (x - originX) / (width / 2f)
        val vertical = (y - originY) / (height / 2f)
        if (!horizontal.isFinite() || !vertical.isFinite()) return AvatarGaze.Center
        return AvatarGaze(horizontal.coerceIn(-1f, 1f), vertical.coerceIn(-1f, 1f))
    }
}

enum class CharacterInputResult { ACCEPTED, UNSUPPORTED, BUSY, INACTIVE, INVALID }

sealed interface CharacterInput {
    data class SetRegistry(val registry: ActionRegistry?) : CharacterInput
    data class UseBackend(val backend: CharacterBackend) : CharacterInput
    data class Visibility(val visible: Boolean) : CharacterInput
    data class Playing(val playing: Boolean) : CharacterInput
    data class Speed(val scale: Float) : CharacterInput
    data class Chat(val state: AvatarChatState) : CharacterInput
    data class Phase(val phase: AvatarPhase) : CharacterInput
    data class Select(val action: ActionId, val loop: Boolean = false) : CharacterInput
    data class Agent(
        val backend: CharacterBackend,
        val tag: ActionTag,
        val emotion: EmotionTag,
        val intensity: Float
    ) : CharacterInput
    data object Tap : CharacterInput
    data object StopAction : CharacterInput
    data object StopReply : CharacterInput
    data object Reset : CharacterInput
}

interface CharacterCanvasController {
    val state: StateFlow<CharacterRenderState>
    suspend fun submit(input: CharacterInput): CharacterInputResult
    fun updatePointer(pointer: CharacterPointer?)
}

fun interface AnimationClock {
    fun nowNanos(): Long
}

private const val BLINK_INTERVAL_MS = 4200f
private const val NOD_MS = 320.0
private const val INTERRUPT_EXIT_MS = 140.0

/** The host provides frame ticks. This reducer owns all mutable motion state. */
class AnimationDirector(
    scope: CoroutineScope,
    private val preview: Boolean = false,
    private val random: Random = Random.Default,
    private val clock: AnimationClock = TimeSource.Monotonic.markNow().let { start ->
        AnimationClock { start.elapsedNow().inWholeNanoseconds }
    }
) : CharacterCanvasController {
    private data class Request(val input: CharacterInput?, val frameNanos: Long?, val result: CompletableDeferred<CharacterInputResult>)
    private data class Selection(
        val action: BoundAction,
        val source: ActionSource,
        val intensity: Float = 1f,
        val loop: Boolean = false,
        val expression: EmotionTag = action.variant.expression
    )
    private class Playback(val selection: Selection, val instance: Long) {
        val timing get() = selection.action.binding.timing
        val playhead = CharacterPlayback(timing.durationMs, selection.loop)
        var exitMs: Double? = null
        val recoveryMs = when ((selection.action.binding as? RendererBinding.Layered)?.pose) {
            LayeredPose.INSPECT_TEA -> timing.exitMs.toDouble()
            null -> INTERRUPT_EXIT_MS
            else -> if (selection.source == ActionSource.PREVIEW) timing.exitMs.coerceIn(140, 360).toDouble()
                else INTERRUPT_EXIT_MS
        }
    }

    private val requests = Channel<Request>(Channel.BUFFERED)
    private val pointer = MutableStateFlow<CharacterPointer?>(null)
    private val mutableState = MutableStateFlow(CharacterRenderState())
    override val state: StateFlow<CharacterRenderState> = mutableState.asStateFlow()
    private val mutableRegistry = MutableStateFlow<ActionRegistry?>(null)
    val registry: StateFlow<ActionRegistry?> = mutableRegistry.asStateFlow()

    private var backend = CharacterBackend.PIXEL_ATLAS
    private var active: Playback? = null
    private var previewSelection: Selection? = null
    private var pending: Selection? = null
    private var nextInstance = 0L
    private var playing = true
    private var visible = false
    private var speed = 1f
    private var lastFrameNanos: Long? = null
    private var elapsedMs = 0.0
    private var idleMotionMs = 0.0
    private var idleElapsedMs = 0.0
    private var nextIdleMs = idleDelay()
    private val cooldowns = mutableMapOf<ActionId, Double>()
    private var lastAutomatic: ActionId? = null
    private var lastLayeredWave: ActionId? = null
    private var chat = AvatarChatState()
    private var pendingNod = false
    private var nodMs = NOD_MS
    private var roll = 0f
    private val gazeX = GazeSpring()
    private val gazeY = GazeSpring()

    private val worker = scope.launch {
        for (request in requests) {
            if (!request.result.isActive) continue
            val result = if (request.input != null) {
                reduce(request.input)
            } else {
                advance(checkNotNull(request.frameNanos))
                CharacterInputResult.ACCEPTED
            }
            publish()
            request.result.complete(result)
        }
    }.also { job -> job.invokeOnCompletion { requests.close() } }

    override suspend fun submit(input: CharacterInput): CharacterInputResult = send(input, null)

    suspend fun frame(nowNanos: Long = clock.nowNanos()) {
        send(null, nowNanos)
    }

    override fun updatePointer(pointer: CharacterPointer?) {
        this.pointer.value = pointer
    }

    private suspend fun send(input: CharacterInput?, frameNanos: Long?): CharacterInputResult {
        val result = CompletableDeferred<CharacterInputResult>(currentCoroutineContext().job)
        try {
            val request = Request(input, frameNanos, result)
            if (!requests.trySend(request).isSuccess) {
                try {
                    requests.send(request)
                } catch (closed: kotlinx.coroutines.channels.ClosedSendChannelException) {
                    return CharacterInputResult.INACTIVE
                }
            }
            return select {
                result.onAwait { it }
                worker.onJoin { CharacterInputResult.INACTIVE }
            }
        } finally {
            result.cancel()
        }
    }

    private fun reduce(input: CharacterInput): CharacterInputResult {
        when (input) {
            is CharacterInput.SetRegistry -> {
                mutableRegistry.value = if (preview) input.registry?.forPreview() else input.registry
                lastLayeredWave = null
                previewSelection = null
                active = null
                pending = null
                restartIdleTimer()
            }
            is CharacterInput.UseBackend -> {
                if (backend == input.backend) return CharacterInputResult.ACCEPTED
                val previous = previewSelection
                backend = input.backend
                active = null
                pending = null
                restartIdleTimer()
                previewSelection = previous?.let { selection ->
                    find(selection.action.id)?.let { selection.copy(action = it) }
                }
                previewSelection?.let(::start)
            }
            is CharacterInput.Visibility -> {
                visible = input.visible
                lastFrameNanos = null
                if (!visible) {
                    pointer.value = null
                    if (pending?.source == ActionSource.AGENT) pending = null
                }
            }
            is CharacterInput.Playing -> {
                playing = input.playing
                lastFrameNanos = null
            }
            is CharacterInput.Speed -> {
                if (!input.scale.isFinite() || input.scale !in 0.1f..4f) return CharacterInputResult.INVALID
                speed = input.scale
            }
            is CharacterInput.Chat -> {
                if (chat.phase != input.state.phase) restartIdleTimer()
                if (chat.replyId != input.state.replyId) {
                    pendingNod = input.state.replyId != null
                    nodMs = NOD_MS
                }
                chat = input.state
            }
            is CharacterInput.Phase -> {
                if (chat.phase != input.phase) restartIdleTimer()
                chat = chat.copy(phase = input.phase)
            }
            is CharacterInput.Select -> {
                if (input.action == ActionId.Idle) {
                    if (preview && input.loop) {
                        previewSelection = null
                        pending = null
                        if (recoverLayeredPreview()) beginExit() else active = null
                    } else stopAction()
                } else {
                    val action = find(input.action) ?: return CharacterInputResult.UNSUPPORTED
                    if (input.loop && preview) {
                        pending = null
                        val selection = Selection(action, ActionSource.PREVIEW, loop = true)
                        previewSelection = selection
                        if (recoverLayeredPreview()) beginExit() else start(selection)
                    } else {
                        return request(Selection(action, ActionSource.MANUAL))
                    }
                }
            }
            is CharacterInput.Agent -> {
                if (!visible || preview || input.backend != backend) return CharacterInputResult.INACTIVE
                if (!input.intensity.isFinite() || input.intensity !in 0f..1f) return CharacterInputResult.INVALID
                if (input.intensity == 0f) return CharacterInputResult.UNSUPPORTED
                if (active?.selection?.source?.let { it >= ActionSource.AGENT } == true ||
                    pending?.source?.let { it >= ActionSource.AGENT } == true) return CharacterInputResult.BUSY
                val compatible = available().filter { input.tag in it.variant.tags }
                if (compatible.isEmpty()) return CharacterInputResult.UNSUPPORTED
                val chosen = weighted(compatible, input.emotion) ?: return CharacterInputResult.BUSY
                val expression = input.emotion.takeUnless { it == EmotionTag.NEUTRAL } ?: chosen.variant.expression
                return request(Selection(chosen, ActionSource.AGENT, input.intensity, expression = expression))
            }
            CharacterInput.Tap -> {
                val current = active
                val reaction = if (current != null && current.exitMs == null &&
                    current.timing.stageAt(current.playhead.positionMs) == MotionStage.LOOP) {
                    find(ActionId.ShyTap)
                } else null
                val action = reaction ?: tapWave() ?: return CharacterInputResult.UNSUPPORTED
                return request(Selection(action, ActionSource.MANUAL))
            }
            CharacterInput.StopAction -> stopAction()
            CharacterInput.StopReply -> {
                pendingNod = false
                nodMs = NOD_MS
                if (pending?.source == ActionSource.AGENT) pending = null
                if (active?.selection?.source == ActionSource.AGENT) beginExit()
            }
            CharacterInput.Reset -> {
                previewSelection = null
                active = null
                pending = null
                pendingNod = false
                nodMs = NOD_MS
                pointer.value = null
                gazeX.reset()
                gazeY.reset()
                roll = 0f
                cooldowns.clear()
                lastAutomatic = null
                lastLayeredWave = null
                restartIdleTimer()
            }
        }
        return CharacterInputResult.ACCEPTED
    }

    private fun request(selection: Selection): CharacterInputResult {
        val current = active?.selection
        if (current == null) {
            start(selection)
        } else {
            val replacingPreview = current.source == ActionSource.PREVIEW && selection.source == ActionSource.MANUAL
            if (!current.action.variant.interruptible || (!replacingPreview && selection.source < current.source) ||
                pending?.source?.let { selection.source < it } == true) {
                return CharacterInputResult.BUSY
            }
            pending = selection
            beginExit()
        }
        return CharacterInputResult.ACCEPTED
    }

    private fun start(selection: Selection) {
        active = Playback(selection, ++nextInstance)
        if (activeLayeredWave()) lastLayeredWave = selection.action.id
        restartIdleTimer()
        if (selection.source == ActionSource.AMBIENT || selection.source == ActionSource.AGENT) {
            lastAutomatic = selection.action.id
            cooldowns[selection.action.id] = elapsedMs + selection.action.variant.cooldownMs
        }
    }

    // A selection made while paused queues the recovery. The clock resumes from the visible pose.
    private fun recoverLayeredPreview(): Boolean = active?.selection?.action?.binding is RendererBinding.Layered

    private fun stopAction() {
        previewSelection = null
        pending = null
        if (preview && !playing && !recoverLayeredPreview()) active = null else beginExit()
    }

    private fun beginExit() {
        active?.let { if (it.exitMs == null) it.exitMs = 0.0 }
    }

    private fun advance(now: Long) {
        if (!visible || !playing || mutableRegistry.value == null) return
        val before = lastFrameNanos
        lastFrameNanos = now
        val delta = if (before == null || now <= before) 0.0 else (now - before) / 1_000_000.0
        elapsedMs += delta
        idleMotionMs += delta * speed
        val target = pointer.value?.normalized() ?: AvatarGaze.Center
        gazeX.advance(target.x, delta)
        gazeY.advance(target.y, delta)
        val current = active
        if (current != null) {
            advanceAction(current, delta * speed)
        } else if (!preview && chat.phase == AvatarPhase.Idle) {
            idleElapsedMs += delta
            if (idleElapsedMs >= nextIdleMs) {
                val action = weighted(available().filter { ActionTag.AMBIENT in it.variant.tags })
                if (action == null) restartIdleTimer() else start(Selection(action, ActionSource.AMBIENT))
            }
        }

        val gesture = active?.selection?.source?.let { it != ActionSource.PREVIEW } == true
        if (!gesture && pendingNod) {
            pendingNod = false
            nodMs = 0.0
        } else if (!gesture) {
            nodMs = (nodMs + delta).coerceAtMost(NOD_MS)
        } else {
            nodMs = NOD_MS
        }
        val targetRoll = if (chat.phase == AvatarPhase.Thinking && !gesture) -2.5f else 0f
        roll += (targetRoll - roll) * (1 - exp(-delta / 125)).toFloat()
    }

    private fun advanceAction(current: Playback, delta: Double) {
        val exiting = current.exitMs
        if (exiting == null) {
            current.playhead.advance(delta)
            if (current.playhead.isComplete) finishAction()
        } else {
            current.exitMs = exiting + delta
            if (exiting + delta >= current.recoveryMs) {
                finishAction()
                active?.playhead?.advance(exiting + delta - current.recoveryMs)
            }
        }
    }

    private fun finishAction() {
        active = null
        val next = pending ?: previewSelection
        pending = null
        if (next != null) start(next) else restartIdleTimer()
    }

    private fun publish() {
        val current = active
        val timing = current?.timing ?: find(ActionId.Idle)?.binding?.timing
        val duration = timing?.durationMs ?: 2440
        val position = current?.playhead?.positionMs ?: idleMotionMs % duration
        val stage = timing?.stageAt(position) ?: MotionStage.LOOP
        val stageProgress = timing?.stageProgress(position, stage) ?: (position / duration).toFloat()
        val exitFraction = current?.exitMs?.let { (it / current.recoveryMs).toFloat().coerceIn(0f, 1f) }
        val poseWeight = if (exitFraction == null) 1f else 1f - smoothStep(exitFraction)
        val intensity = current?.selection?.intensity ?: 1f
        val gesture = current?.selection?.source?.let { it != ActionSource.PREVIEW } == true
        val motionTime = if (preview) idleMotionMs else elapsedMs
        // A short closure and slower release. Vary gaps deterministically without consuming action RNG.
        val cycle = (motionTime % (3 * BLINK_INTERVAL_MS)).toFloat()
        val blinkPhase = when {
            cycle >= 7_650f -> cycle - 7_650f
            cycle >= BLINK_INTERVAL_MS -> cycle - BLINK_INTERVAL_MS
            else -> cycle
        }
        val blink = smoothStep((blinkPhase - 30f) / 100f) * (1f - smoothStep((blinkPhase - 158f) / 135f))
        val breathingPhase = motionTime / 2440.0 * 2 * PI
        val swayPhase = motionTime / 5200.0 * 2 * PI
        val expressionEnvelope = when (stage) {
            MotionStage.ENTER -> smoothStep(stageProgress)
            MotionStage.LOOP -> 1f
            MotionStage.EXIT -> 1f - smoothStep(stageProgress)
        }
        mutableState.value = CharacterRenderState(
            phase = chat.phase,
            base = BaseLayer(
                breathing = ((1 - cos(breathingPhase)) * 0.5).toFloat(),
                microSway = sin(swayPhase).toFloat(),
                hairSwing = (0.8 * sin(swayPhase - 0.52) + 0.2 * sin(breathingPhase - 0.32)).toFloat(),
                ribbonSwing = (0.6 * sin(swayPhase - 0.34) + 0.4 * sin(breathingPhase - 0.65)).toFloat(),
                skirtSwing = sin(swayPhase - 0.71).toFloat()
            ),
            body = BodyTrack(
                action = current?.selection?.action?.id ?: ActionId.Idle,
                instance = current?.instance ?: 0,
                source = current?.selection?.source,
                stage = if (exitFraction == null) stage else MotionStage.EXIT,
                stageProgress = exitFraction ?: stageProgress,
                positionMs = position,
                durationMs = duration,
                intensity = intensity,
                poseWeight = poseWeight,
                headRollDegrees = roll,
                replyNod = if (gesture || nodMs >= NOD_MS) 0f else sin(PI * nodMs / NOD_MS).toFloat()
            ),
            face = FaceTrack(
                gaze = AvatarGaze(gazeX.value, gazeY.value),
                blink = blink,
                expression = current?.selection?.expression ?: EmotionTag.NEUTRAL,
                expressionWeight = if (current == null) 0f else expressionEnvelope * poseWeight * intensity
            )
        )
    }

    private fun available() = mutableRegistry.value?.actions(backend).orEmpty()
    private fun find(id: ActionId) = mutableRegistry.value?.get(backend, id)

    private fun activeLayeredWave(): Boolean =
        (active?.selection?.action?.binding as? RendererBinding.Layered)?.pose?.isWave == true

    private fun tapWave(): BoundAction? {
        if (backend != CharacterBackend.LAYERED) return find(ActionId.Wave)
        val waves = available().filter {
            (it.binding as? RendererBinding.Layered)?.pose?.isWave == true && ActionTag.WAVE in it.variant.tags
        }
        val alternatives = waves.filter { it.id != lastLayeredWave }
        return alternatives.ifEmpty { waves }.randomOrNull(random) ?: find(ActionId.Wave)
    }

    private fun weighted(actions: List<BoundAction>, emotion: EmotionTag? = null): BoundAction? {
        cooldowns.entries.removeAll { (_, until) -> elapsedMs >= until }
        val ready = actions.filter { it.id !in cooldowns }
        val alternatives = ready.filter { it.id != lastAutomatic }
        val pool = if (emotion != null && actions.size == 1) ready else alternatives
        if (pool.isEmpty()) return null
        val weights = pool.map { it.variant.weight * if (it.variant.expression == emotion) 2 else 1 }
        var ticket = random.nextInt(weights.sum())
        for (index in pool.indices) {
            ticket -= weights[index]
            if (ticket < 0) return pool[index]
        }
        return null
    }

    private fun idleDelay() = random.nextInt(7_000, 12_001).toDouble()

    private fun restartIdleTimer() {
        idleElapsedMs = 0.0
        nextIdleMs = idleDelay()
    }
}

fun smoothStep(fraction: Float): Float {
    val t = fraction.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** Exact critically damped spring step. Large frames cannot destabilize the integrator. */
private class GazeSpring {
    var value = 0f
        private set
    private var velocity = 0.0

    fun advance(target: Float, deltaMs: Double) {
        val seconds = deltaMs / 1000.0
        val displacement = value - target.toDouble()
        val damping = 16.0
        val decay = exp(-damping * seconds)
        val offset = (velocity + damping * displacement) * seconds
        val next = target + (displacement + offset) * decay
        velocity = if (next in -1.0..1.0) (velocity - damping * offset) * decay else 0.0
        value = next.coerceIn(-1.0, 1.0).toFloat()
    }

    fun reset() {
        value = 0f
        velocity = 0.0
    }
}
