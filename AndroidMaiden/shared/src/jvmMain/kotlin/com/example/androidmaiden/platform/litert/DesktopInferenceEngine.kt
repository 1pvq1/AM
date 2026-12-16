package com.example.androidmaiden.platform.litert

import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.platform.hardware.*
import java.io.*
import java.nio.file.*
import java.nio.file.attribute.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.*
import kotlin.time.*

/** Serializes engine ownership, chat generation, and benchmarks for the desktop window. */
class DesktopInferenceEngine internal constructor(
    private val profileFor: suspend (LocalAiModel) -> LocalRequestProfile,
    private val monitor: JvmResourceMonitor? = null,
    private val openRuntime: (LiteRtConfiguration) -> LiteRtRuntime
) : OnDeviceInferenceEngine, LocalInferenceControls {
    override val supportsTurnInstructions: Boolean get() = true

    private data class Loaded(
        val requestedBackend: LocalBackend,
        val configuration: LiteRtConfiguration,
        val runtime: LiteRtRuntime
    )

    private val lock = Mutex()
    private val state = MutableStateFlow(LocalInferenceStatus())
    override val status = state.asStateFlow()
    private val completedBenchmark = MutableStateFlow<CompletedLocalBenchmark?>(null)
    override val latestBenchmark = completedBenchmark.asStateFlow()

    private var loaded: Loaded? = null
    private val operation = MutableStateFlow<Job?>(null)
    private val shuttingDown = MutableStateFlow(false)

    /** Loads a model explicitly, preserving coroutine cancellation. */
    override suspend fun initialize(model: LocalAiModel): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching { useEngine { prepare(model, profileFor(model).profile) } }.map {}.onFailure {
            if (it is CancellationException) throw it
        }
    }

    /** Uses the already selected model when called through the legacy inference API. */
    override fun generateResponseStream(prompt: String, history: List<ChatMessage>): Flow<String> =
        generate(null, prompt, history)

    /** Loads and streams the requested model under one engine lock. */
    override fun generateResponseStream(
        model: LocalAiModel,
        prompt: String,
        history: List<ChatMessage>,
        turnInstruction: String?
    ): Flow<String> = generate(model, prompt, history, turnInstruction)

    override suspend fun audioEvidenceBudget(model: LocalAiModel, request: LlmTurnRequest): Int {
        val profile = profileFor(model)
        val text = request.history.sumOf { it.message.length } + request.prompt.length +
            request.parts.filterIsInstance<ChatContentPart.Text>().sumOf { it.value.length } +
            (profile.instruction?.length ?: 0)
        // Leave room for the output, prompt framing and multilingual input. This is an estimate.
        return ((profile.profile.contextTokens - profile.profile.replyTokens - 256 - text) / 2)
            .coerceIn(256, 2400)
    }

    override suspend fun inputs(model: LocalAiModel) = withContext(Dispatchers.IO) {
        if (!model.isAvailable || !model.name.equals("gemma-4-E4B-it", true)) return@withContext ModelInputCapabilities()
        val header = try {
            File(model.path).inputStream().use { it.readNBytes(16384).decodeToString() }
        } catch (_: IOException) {
            return@withContext ModelInputCapabilities()
        }
        val vision = "tf_lite_vision_encoder" in header && "tf_lite_vision_adapter" in header
        val sound = "tf_lite_audio_encoder" in header && "tf_lite_audio_adapter" in header
        ModelInputCapabilities(images = if (vision) 2 else 0, audio = if (sound) 1 else 0, mixed = vision && sound,
            segmentedAudio = sound, audioOnly = sound)
    }

    override fun streamEvents(model: LocalAiModel, request: LlmTurnRequest, instruction: String?) =
        generateEvents(model, request.prompt, request.history, instruction, request.parts)

    override fun streamContent(model: LocalAiModel, request: LlmTurnRequest, instruction: String?) =
        generate(model, request.prompt, request.history, instruction, request.parts)

    /** Checks whether a native engine is loaded. */
    override fun isReady(): Boolean = state.value.backend != null

    /** Runs a prompt in an independent conversation and reads native metrics before closing it. */
    override suspend fun benchmark(model: LocalAiModel): LocalBenchmarkResult = withContext(Dispatchers.IO) {
        useEngine {
            val profile = profileFor(model)
            val loadSeconds = prepare(model, profile.profile)
            val engine = checkNotNull(loaded)
            val result = measure(LocalInferenceActivity.BENCHMARKING, model) {
                engine.runtime.conversation(emptyList(), benchmark = true, profile = profile).use { turn ->
                    turn.stream(BENCHMARK_PROMPT).collect()
                    turn.benchmark(engine.configuration, loadSeconds)
                }
            }
            completedBenchmark.value = CompletedLocalBenchmark(
                model.id, model.name, engine.configuration.contextTokens, engine.configuration.cpuThreads, result
            )
            result
        }
    }

    /** Releases the currently loaded engine. */
    override suspend fun close() = unload()

    /** Unloads the engine once pending native work has released the lock. */
    override suspend fun unload() = withContext(Dispatchers.IO) { lock.withLock { release() } }

    /** Cancels in-flight work and prevents new operations during application shutdown. */
    suspend fun shutdown() {
        shuttingDown.value = true
        operation.value?.cancel()
        unload()
    }

    /** Emits only the requested turn and keeps its native handles inside the engine lock. */
    private fun generate(
        model: LocalAiModel?,
        prompt: String,
        history: List<ChatMessage>,
        turnInstruction: String? = null,
        parts: List<ChatContentPart> = emptyList()
    ): Flow<String> = generateEvents(model, prompt, history, turnInstruction, parts)
        .filterIsInstance<LlmTurnEvent.TextDelta>().map { it.text }

    private fun generateEvents(
        model: LocalAiModel?, prompt: String, history: List<ChatMessage>,
        turnInstruction: String?, parts: List<ChatContentPart>
    ): Flow<LlmTurnEvent> = flow {
        useEngine {
            val selected = model ?: checkNotNull(loaded) { "Select an on-device model first." }.configuration.model
            val profile = profileFor(selected)
            val requestProfile = turnInstruction?.let {
                val instruction = listOfNotNull(profile.instruction?.takeIf(String::isNotBlank), it).joinToString("\n\n")
                profile.copy(instruction = instruction)
            } ?: profile
            val content = history.flatMap { it.parts } + parts
            val fileBytes = content.filterIsInstance<ChatContentPart.Text>().sumOf { it.value.encodeToByteArray().size }
            if (fileBytes > 0) {
                val reserve = profile.profile.replyTokens + 128
                val historyBytes = history.sumOf { it.message.encodeToByteArray().size.toLong() }
                val instructionBytes = requestProfile.instruction?.encodeToByteArray()?.size ?: 0
                require(historyBytes + instructionBytes + fileBytes + prompt.encodeToByteArray().size + reserve <= profile.profile.contextTokens) {
                    "Text attachment exceeds the safe context budget. Select a smaller excerpt or increase the model context."
                }
            }
            val kinds = content.map {
                when (it) {
                    is ChatContentPart.Audio -> ChatAttachmentKind.AUDIO
                    is ChatContentPart.Image -> ChatAttachmentKind.IMAGE
                    is ChatContentPart.Text -> ChatAttachmentKind.TEXT
                }
            }
            if (kinds.isNotEmpty()) {
                val limits = inputs(selected)
                require(limits.accepts(kinds) && content.all { limits.accepts(it) }) {
                    "Media exceeds the active model limit. Start a new context or remove attachments."
                }
            }
            prepare(selected, profile.profile, kinds.filter { it != ChatAttachmentKind.TEXT }.toSet()) {
                emit(LlmTurnEvent.Progress(InferencePhase.LOADING))
            }
            emit(LlmTurnEvent.Progress(InferencePhase.PROCESSING))
            val engine = checkNotNull(loaded)
            measure(LocalInferenceActivity.GENERATING, selected) {
                engine.runtime.conversation(history, benchmark = false, profile = requestProfile).use { turn ->
                    turn.stream(prompt, parts).collect { emit(LlmTurnEvent.TextDelta(it)) }
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    /** Tracks the active job and restores the idle state once native work has cleaned up. */
    private suspend fun <T> useEngine(block: suspend () -> T): T = lock.withLock {
        operation.value = currentCoroutineContext().job
        try {
            check(!shuttingDown.value) { "The local runtime is shutting down." }
            block()
        } finally {
            operation.value = null
            state.update { it.copy(activity = LocalInferenceActivity.IDLE) }
        }
    }

    /** Reuses matching engines, or opens the selected backend with Auto fallback. */
    private suspend fun prepare(model: LocalAiModel, requested: LocalModelProfile, media: Set<ChatAttachmentKind> = emptySet(),
        loading: suspend () -> Unit = {}): Double? {
        val path = Paths.get(model.path)
        val attributes = try {
            Files.readAttributes(path, BasicFileAttributes::class.java)
        } catch (error: IOException) {
            throw IllegalStateException("Model is unavailable. Check its location and rescan.", error)
        }
        require(attributes.isRegularFile && Files.isReadable(path)) {
            "Model is unreadable. Check its location and rescan."
        }
        val fingerprint = "${model.path}:${attributes.size()}:${attributes.lastModifiedTime()}:${attributes.fileKey()}"
        val previous = loaded
        if (previous != null && previous.requestedBackend == requested.backend &&
            previous.configuration.fingerprint == fingerprint && previous.configuration.media.containsAll(media) &&
            previous.configuration.contextTokens == requested.contextTokens &&
            previous.configuration.speculativeDecoding == requested.usesSpeculativeDecoding(model, previous.configuration.backend) &&
            previous.configuration.cpuThreads == requested.threadsFor(previous.configuration.backend)
        ) return null

        loading()
        release()
        state.value = LocalInferenceStatus(activity = LocalInferenceActivity.LOADING, modelId = model.id, modelName = model.name, encoders = media)
        return measure(LocalInferenceActivity.LOADING, model) { load(model, fingerprint, requested, media) }
    }

    /** Opens the requested native backend and records the effective configuration. */
    private suspend fun load(model: LocalAiModel, fingerprint: String, requested: LocalModelProfile, media: Set<ChatAttachmentKind>): Double {
        val started = TimeSource.Monotonic.markNow()
        val selected = if (requested.backend == LocalBackend.AUTO) LocalBackend.GPU else requested.backend
        var configuration = LiteRtConfiguration(
            model, fingerprint, selected, requested.usesSpeculativeDecoding(model, selected),
            requested.contextTokens, requested.threadsFor(selected), media
        )
        var notice: String? = null
        val runtime = try {
            openRuntime(configuration)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (requested.backend != LocalBackend.AUTO) throw error
            currentCoroutineContext().ensureActive()
            configuration = configuration.copy(backend = LocalBackend.CPU, speculativeDecoding = false, cpuThreads = requested.cpuThreads)
            notice = "GPU initialization failed. Using CPU."
            try {
                openRuntime(configuration)
            } catch (cpuError: Exception) {
                cpuError.addSuppressed(error)
                throw cpuError
            }
        } catch (error: LinkageError) {
            throw IllegalStateException("LiteRT-LM could not start on this desktop.", error)
        }
        loaded = Loaded(requested.backend, configuration, runtime)
        state.value = LocalInferenceStatus(LocalInferenceActivity.LOADING, configuration.backend, model.id, notice, model.name, media)
        currentCoroutineContext().ensureActive()
        return started.elapsedNow().toDouble(DurationUnit.SECONDS)
    }

    /** Publishes the phase and measures its activity without changing the operation's control flow. */
    private suspend fun <T> measure(
        activity: LocalInferenceActivity,
        model: LocalAiModel,
        block: suspend () -> T
    ): T {
        state.update { it.copy(activity = activity) }
        return if (monitor == null) block() else monitor.measure(activity, model, block)
    }

    /** Applies the requested drafter only to models and backends that support it. */
    private fun LocalModelProfile.usesSpeculativeDecoding(model: LocalAiModel, backend: LocalBackend): Boolean =
        model.supportsSpeculativeDecoding && speculativeDecoding && backend == LocalBackend.GPU

    /** Applies thread tuning only to the actual CPU backend. */
    private fun LocalModelProfile.threadsFor(backend: LocalBackend): Int? =
        cpuThreads.takeIf { backend == LocalBackend.CPU }

    /** Clears the active handle before closing it. Call while holding the engine lock. */
    private fun release() {
        val engine = loaded
        loaded = null
        state.value = LocalInferenceStatus()
        engine?.runtime?.close()
    }

    private companion object {
        const val BENCHMARK_PROMPT =
            "Explain how a bicycle works for a curious beginner. Describe the pedals, chain, gears, steering, and brakes in a few short paragraphs."
    }
}
