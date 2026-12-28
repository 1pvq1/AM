package com.example.androidmaiden.platform.litert

import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.domain.models.*
import java.io.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.*
import kotlin.time.*
import kotlin.time.Duration.Companion.seconds

/** Serializes engine ownership, chat generation, and benchmarks for the desktop window. */
class DesktopInferenceEngine internal constructor(
    private val profileFor: suspend (LocalAiModel) -> LocalRequestProfile,
    private val monitor: RuntimeMeter? = null,
    private val router: TierRouter? = null,
    private val openRuntime: (LiteRtConfiguration) -> LiteRtRuntime
) : OnDeviceInferenceEngine, LocalInferenceControls, ReplacementRuntime {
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

    private var standby: Loaded? = null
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

    /** Reserves prompt and response space for audio evidence. */
    override suspend fun audioEvidenceBudget(model: LocalAiModel, request: LlmTurnRequest): Int {
        val profile = profileFor(model)
        val text = request.history.sumOf { it.message.length } + request.prompt.length +
            request.parts.filterIsInstance<ChatContentPart.Text>().sumOf { it.value.length } +
            (profile.instruction?.length ?: 0)
        // Leave room for the output, prompt framing and multilingual input. This is an estimate.
        return ((profile.profile.contextTokens - profile.profile.replyTokens - 256 - text) / 2)
            .coerceIn(256, 2400)
    }

    /** Reports the richest actual eligible input set without inventing mixed support. */
    override suspend fun capabilities(model: LocalAiModel): LlmModelCapabilities {
        val profile = profileFor(model).profile
        val inputs = inputs(model)
        return LlmModelCapabilities(inputs.images > 0, profile.contextTokens, inputs, profile.replyTokens,
            profile.thinking.takeIf { model.supportsThinking })
    }

    override suspend fun inputs(model: LocalAiModel): ModelInputCapabilities =
        (router?.candidates(model) ?: listOf(model)).map { nativeInputs(it) }
            .maxByOrNull { it.images + it.audio } ?: ModelInputCapabilities()

    /** Checks the embedded encoders without loading any weights. */
    private suspend fun nativeInputs(model: LocalAiModel) = withContext(Dispatchers.IO) {
        if (!model.isAvailable || !model.supportsThinking) return@withContext ModelInputCapabilities()
        val header = try {
            LiteRtHeader.read(File(model.path))
        } catch (_: IOException) {
            return@withContext ModelInputCapabilities()
        }
        if (header.integrated && !model.name.equals("gemma-4-12B-it", true)) return@withContext ModelInputCapabilities()
        val vision = header.vision
        val sound = header.audio
        ModelInputCapabilities(images = if (vision) 2 else 0, audio = if (sound) 1 else 0, mixed = vision && sound,
            segmentedAudio = sound, audioOnly = sound)
    }

    override fun streamEvents(model: LocalAiModel, request: LlmTurnRequest, instruction: String?) =
        generateEvents(model, request.prompt, request.history, instruction, request.parts, request)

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

    /** Interrupts the current native stream only for an explicit immediate switch. */
    override fun stopCurrent() { operation.value?.cancel() }

    /** Drains old work, probes the exact revision without tier routing and restores on failure. */
    override suspend fun replace(profileSource: LocalAiModel, candidate: LocalAiModel,
                                 validate: suspend () -> Unit, commit: suspend () -> Unit) {
        withContext(Dispatchers.IO) {
            lock.withLock {
                check(!shuttingDown.value)
                val prior = loaded?.configuration
                val profile = profileFor(profileSource)
                profile.profile.validationError(Runtime.getRuntime().availableProcessors())?.let { error(it) }
                // Keep the resident engine until all candidate files have passed verification.
                validate()
                currentCoroutineContext().ensureActive()
                router?.report(Residency.Switching, candidate)
                release(false)
                try {
                    val path = File(candidate.path)
                    val key = "${path.canonicalPath}:${path.length()}:${path.lastModified()}"
                    state.value = LocalInferenceStatus(LocalInferenceActivity.LOADING, modelId = candidate.id, modelName = candidate.name)
                    load(candidate, key, profile.profile, emptySet())
                    val trial = profile.copy(profile = profile.profile.copy(replyTokens = 16), instruction = null)
                    val response = withTimeoutOrNull(60000L) {
                        checkNotNull(loaded).runtime.conversation(emptyList(), false, trial).use {
                            it.stream("Reply with the single word OK.").toList().joinToString("")
                        }
                    }
                    check(!response.isNullOrBlank()) { "The new version returned no text. Previous version retained." }
                    currentCoroutineContext().ensureActive()
                    commit()
                    router?.report(Residency.Ready, candidate)
                } catch (failure: Throwable) {
                    release()
                    if (prior != null && !shuttingDown.value) withContext(NonCancellable) {
                        runCatching { prepare(prior.model, profileFor(prior.model).profile, prior.media) }
                            .onFailure {
                                failure.addSuppressed(it)
                                router?.report(Residency.Error, prior.model, "Previous files retained. Check storage and reload.")
                            }
                    }
                    throw failure
                } finally {
                    state.update { it.copy(activity = LocalInferenceActivity.IDLE) }
                }
            }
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

    /** Checks capabilities and trust before the composer is cleared. */
    override suspend fun preflight(model: LocalAiModel, request: LlmTurnRequest) = withContext(Dispatchers.IO) {
        val target = if (router == null || request.confirmedModelId != null) model
            else resolve(model, request.prompt, request.history, request.parts).primary
        if (request.confirmedModelId != null) {
            check(target.id == request.confirmedModelId) { "The selected model changed. Review the attachment again." }
            val inputs = nativeInputs(target)
            require(request.parts.all { inputs.accepts(it) }) { "Choose a model that supports these attachments." }
        }
        val profile = profileFor(target).profile
        if (profile.backend == LocalBackend.CPU) {
            LiteRtHeader.read(File(target.path)).checkBackend(LocalBackend.CPU)
        }
        if (state.value.modelId != target.id || state.value.backend == null) router?.library?.authorize(target)
        profile
    }

    /** Estimates the context required by the entire turn, including text attachments. */
    private suspend fun resolve(model: LocalAiModel, prompt: String, history: List<ChatMessage>,
        parts: List<ChatContentPart>): Route {
        val content = history.flatMap { it.parts } + parts
        val kinds = content.map { when (it) {
            is ChatContentPart.Audio -> ChatAttachmentKind.AUDIO
            is ChatContentPart.Image -> ChatAttachmentKind.IMAGE
            is ChatContentPart.Text -> ChatAttachmentKind.TEXT
        } }
        val characters = history.sumOf { it.message.length } + prompt.length
        val estimate = (if (content.any { it is ChatContentPart.Text }) {
            history.sumOf { it.message.encodeToByteArray().size } + prompt.encodeToByteArray().size
        } else characters / 3) +
            content.filterIsInstance<ChatContentPart.Text>().sumOf { it.value.encodeToByteArray().size }
        val complex = content.isNotEmpty() || estimate > 384 ||
            Regex("explain|analy[sz]e|reason|compare|code|prove|详细|分析|推理", RegexOption.IGNORE_CASE).containsMatchIn(prompt)
        return checkNotNull(router).route(model, complex) {
            val caps = nativeInputs(it)
            val config = profileFor(it).profile
            caps.accepts(kinds) && content.all { part -> caps.accepts(part) } &&
                estimate + config.replyTokens + 128 <= config.contextTokens
        }
    }

    /** Routes before opening a conversation, preserving history on a Quality load failure. */
    private fun generateEvents(
        model: LocalAiModel?, prompt: String, history: List<ChatMessage>,
        turnInstruction: String?, parts: List<ChatContentPart>, request: LlmTurnRequest? = null
    ): Flow<LlmTurnEvent> = flow {
        if (router == null || model == null) {
            emitAll(runTurn(model, prompt, history, turnInstruction, parts, request))
            return@flow
        }
        if (request?.confirmedModelId != null) {
            check(model.id == request.confirmedModelId)
            emitAll(runTurn(model, prompt, history, turnInstruction, parts, request))
            return@flow
        }
        val route = resolve(model, prompt, history, parts)
        try {
            emitAll(runTurn(route.primary, prompt, history, turnInstruction, parts, request, route.reason))
        } catch (e: LoadFailure) {
            currentCoroutineContext().ensureActive()
            val fallback = route.fallback ?: throw e
            emitAll(runTurn(fallback, prompt, history, turnInstruction, parts, request, "Quality failed to load. Using Fast."))
        }
    }.flowOn(Dispatchers.IO)

    private class LoadFailure(cause: Throwable) : IllegalStateException(cause.message, cause)

    /** Runs a single selected engine and marks the precise boundary for safe fallback. */
    @OptIn(FlowPreview::class)
    private fun runTurn(
        model: LocalAiModel?, prompt: String, history: List<ChatMessage>,
        turnInstruction: String?, parts: List<ChatContentPart>, request: LlmTurnRequest?, reason: String? = null
    ): Flow<LlmTurnEvent> = flow {
        useEngine {
            val selected = model ?: checkNotNull(loaded) { "Select an on-device model first." }.configuration.model
            val saved = profileFor(selected)
            val thinking = if (selected.supportsThinking) request?.thinkingOverrides?.get(selected.id)
                ?: saved.profile.thinking else ThinkingPreference()
            val profile = saved.copy(profile = saved.profile.copy(thinking = thinking))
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
                val limits = nativeInputs(selected)
                require(limits.accepts(kinds) && content.all { limits.accepts(it) }) {
                    "Media exceeds the active model limit. Start a new context or remove attachments."
                }
            }
            prepare(selected, profile.profile, kinds.filter { it != ChatAttachmentKind.TEXT }.toSet()) {
                emit(LlmTurnEvent.Progress(InferencePhase.LOADING))
            }
            if (reason != null) {
                router?.report(Residency.FallbackActive, selected, reason)
                state.update { it.copy(notice = reason) }
            }
            emit(LlmTurnEvent.Progress(InferencePhase.PROCESSING, selected.name,
                profile.profile.contextTokens, profile.profile.replyTokens))
            val engine = checkNotNull(loaded)
            measure(LocalInferenceActivity.GENERATING, selected) {
                engine.runtime.conversation(history, benchmark = false, profile = requestProfile).use { turn ->
                    var outputChars = 0
                    turn.events(prompt, parts).timeout(profile.profile.stallSeconds.seconds)
                        .catch { failure ->
                            currentCoroutineContext().ensureActive()
                            if (failure is TimeoutCancellationException)
                                error("The model stopped responding. Retry or adjust the response timeout.")
                            throw failure
                        }.collect { event ->
                        if (event is LlmTurnEvent.TextDelta) outputChars += event.text.length
                        emit(event)
                    }
                    if (request?.reportUsage == true) {
                        val native = runCatching { turn.usage() }.getOrNull() ?: LlmUsage()
                        val inputChars = prompt.length + history.sumOf { it.message.length } +
                            (requestProfile.instruction?.length ?: 0) +
                            content.filterIsInstance<ChatContentPart.Text>().sumOf { it.value.length }
                        val estimateInput = native.promptTokens == null && kinds.all { it == ChatAttachmentKind.TEXT }
                        val estimateOutput = native.completionTokens == null && outputChars > 0
                        val usage = native.copy(
                            promptTokens = native.promptTokens ?: if (estimateInput) (inputChars + 2) / 3 else null,
                            completionTokens = native.completionTokens ?: if (estimateOutput) (outputChars + 2) / 3 else null,
                            capacity = native.capacity?.coerceAtMost(profile.profile.contextTokens),
                            estimatedPrompt = estimateInput, estimatedCompletion = estimateOutput
                        )
                        emit(LlmTurnEvent.Finished(usage, (native.completionTokens ?: 0) >= profile.profile.replyTokens))
                    }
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
        } catch (e: CancellationException) {
            router?.report(if (loaded == null) Residency.Unloaded else Residency.Ready, loaded?.configuration?.model)
            throw e
        } catch (e: Exception) {
            router?.report(Residency.Error, loaded?.configuration?.model, e.message)
            throw e
        } finally {
            operation.value = null
            state.update { it.copy(activity = LocalInferenceActivity.IDLE) }
        }
    }

    /** Reuses matching engines, or opens the selected backend with Auto fallback. */
    private suspend fun prepare(model: LocalAiModel, requested: LocalModelProfile, media: Set<ChatAttachmentKind> = emptySet(),
        loading: suspend () -> Unit = {}): Double? {
        val path = File(model.path)
        require(path.isFile && path.canRead()) { "Model is unreadable. Check its location and rescan." }
        val fingerprint = "${path.canonicalPath}:${path.length()}:${path.lastModified()}"
        val policy = router
        val registered = policy?.library?.jobs?.value?.find { it.installedAt == model.path }
        if (registered != null) check(registered.phase == Transfer.Ready && registered.integrity == ModelIntegrity.Verified) {
            "Model unavailable. Verify or restore the installed version first."
        }
        if (standby != null && policy?.roomFor(model) != true) {
            standby?.runtime?.close()
            standby = null
        }
        val previous = loaded
        val match = listOfNotNull(previous, standby).find {
            it.requestedBackend == requested.backend && it.configuration.fingerprint == fingerprint &&
                it.configuration.media.containsAll(media) && it.configuration.contextTokens == requested.contextTokens &&
                it.configuration.speculativeDecoding == requested.usesSpeculativeDecoding(model, it.configuration.backend) &&
                it.configuration.cpuThreads == requested.threadsFor(it.configuration.backend)
        }
        if (match != null) {
            if (match !== previous) {
                standby = previous
                loaded = match
            }
            state.value = LocalInferenceStatus(backend = match.configuration.backend, modelId = model.id,
                modelName = model.name, encoders = match.configuration.media)
            policy?.report(Residency.Ready, model)
            return null
        }

        loading()
        if (policy?.snapshot?.value?.state != Residency.Warming) {
            policy?.report(if (previous == null) Residency.Loading else Residency.Switching, model)
        }
        policy?.library?.authorize(model)
        val pair = policy?.tiers?.value
        val retain = previous != null && previous.configuration.model.id != model.id && pair != null &&
            setOf(pair.fast, pair.quality) == setOf(previous.configuration.model.id, model.id) && policy.roomFor(model)
        if (retain) {
            standby?.runtime?.close()
            standby = previous
            loaded = null
        } else release(false)
        state.value = LocalInferenceStatus(activity = LocalInferenceActivity.LOADING, modelId = model.id, modelName = model.name, encoders = media)
        return try {
            measure(LocalInferenceActivity.LOADING, model) { load(model, fingerprint, requested, media) }.also {
                policy?.report(Residency.Ready, model, state.value.notice)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            state.value = LocalInferenceStatus(notice = error.message)
            if (policy == null) throw error
            throw LoadFailure(error)
        }
    }

    /** Opens the requested native backend and records the effective configuration. */
    private suspend fun load(model: LocalAiModel, fingerprint: String, requested: LocalModelProfile, media: Set<ChatAttachmentKind>): Double {
        val started = TimeSource.Monotonic.markNow()
        val header = LiteRtHeader.read(File(model.path))
        header.checkBackend(requested.backend)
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
            currentCoroutineContext().ensureActive()
            if (header.gpuOnly) {
                throw IllegalStateException(
                    "GPU startup failed for this GPU-only model. Retry or choose the Standard version for CPU support.",
                    error
                )
            }
            if (requested.backend != LocalBackend.AUTO) throw error
            configuration = configuration.copy(backend = LocalBackend.CPU, speculativeDecoding = false, cpuThreads = requested.cpuThreads)
            notice = "GPU initialization failed. Using CPU."
            try {
                openRuntime(configuration)
            } catch (cpuError: Exception) {
                cpuError.addSuppressed(error)
                throw cpuError
            }
        } catch (error: LinkageError) {
            throw IllegalStateException("LiteRT-LM could not start on this device.", error)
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
    private fun release(report: Boolean = true) {
        if (report) router?.report(Residency.Unloaded)
        standby?.runtime?.close()
        standby = null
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
