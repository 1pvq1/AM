package com.example.androidmaiden.platform.litert

import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.service.ChatContentPart
import com.example.androidmaiden.domain.service.ChatAttachmentKind
import com.google.ai.edge.litertlm.*
import com.example.androidmaiden.domain.service.LlmUsage
import com.example.androidmaiden.domain.service.LlmTurnEvent
import com.example.androidmaiden.domain.service.InferencePhase
import java.io.*
import java.security.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.*
import kotlinx.coroutines.flow.*

/** Settings that require a new native engine when changed. */
internal data class LiteRtConfiguration(
    val model: LocalAiModel,
    val fingerprint: String,
    val backend: LocalBackend,
    val speculativeDecoding: Boolean,
    val contextTokens: Int = 4096,
    val cpuThreads: Int? = null,
    val media: Set<ChatAttachmentKind> = emptySet()
)

/** The native operations owned by one loaded engine. */
internal interface LiteRtRuntime : AutoCloseable {
    /** Opens a separate native conversation using the supplied history. */
    fun conversation(history: List<ChatMessage>, benchmark: Boolean, profile: LocalRequestProfile): LiteRtTurn
}

/** Owns one native conversation, including native stream cancellation and metrics. */
internal interface LiteRtTurn : AutoCloseable {
    /** Streams ordered text deltas. */
    fun stream(prompt: String): Flow<String>
    fun stream(prompt: String, parts: List<ChatContentPart>): Flow<String> {
        require(parts.isEmpty())
        return stream(prompt)
    }

    fun events(prompt: String, parts: List<ChatContentPart>): Flow<LlmTurnEvent> =
        stream(prompt, parts).map { LlmTurnEvent.TextDelta(it) }

    /** Reads native metrics after the stream completes. */
    fun usage(): LlmUsage? = null
    fun benchmark(configuration: LiteRtConfiguration, loadSeconds: Double?): LocalBenchmarkResult
}

/** Opens native engines and isolates the LiteRT-LM-specific API from lifecycle policy. */
@OptIn(ExperimentalApi::class)
internal class LiteRtRuntimeFactory(private val cacheRoot: File) {
    /** Creates the selected engine with the requested executors and an application-owned cache. */
    fun open(configuration: LiteRtConfiguration): LiteRtRuntime {
        val baseKey = "${configuration.fingerprint}:${configuration.backend}:${configuration.speculativeDecoding}"
        val cacheKey = if (configuration.contextTokens == 4096 && configuration.cpuThreads == null) baseKey
            else "$baseKey:${configuration.contextTokens}:${configuration.cpuThreads}"
        val key = if (configuration.media.isEmpty()) cacheKey else cacheKey + configuration.media.sortedBy { it.name }
        val cache = cacheRoot.resolve("0.19.1").resolve(key.sha256()).apply { mkdirs() }
        // The native weight writer can abort the process on ENOSPC.
        val bytes = File(configuration.model.path).length()
        val free = cache.usableSpace
        val alreadyCached = cache.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
        check(free > (bytes - alreadyCached).coerceAtLeast(0) + 512L * 1024 * 1024) {
            "Insufficient free space for the local model cache. Free space or select a smaller model and retry."
        }
        val backend = when (configuration.backend) {
            LocalBackend.CPU -> Backend.CPU(threadCount = configuration.cpuThreads)
            LocalBackend.GPU -> Backend.GPU()
            LocalBackend.AUTO -> error("Auto must resolve to a native backend before loading.")
        }
        val engine = Engine(
            EngineConfig(
                modelPath = configuration.model.path,
                backend = backend,
                visionBackend = if (ChatAttachmentKind.IMAGE in configuration.media) Backend.GPU() else null,
                audioBackend = if (ChatAttachmentKind.AUDIO in configuration.media) Backend.CPU() else null,
                maxNumTokens = configuration.contextTokens,
                cacheDir = cache.toString(),
                speculativeDecodingConfig = SpeculativeDecodingConfig(
                    if (configuration.speculativeDecoding) SpeculativeDecodingMode.ON else SpeculativeDecodingMode.OFF
                )
            )
        )
        ExperimentalFlags.enableBenchmark = true
        try {
            engine.initialize()
        } catch (error: Exception) {
            if (engine.isInitialized()) engine.close()
            throw error
        } finally {
            ExperimentalFlags.enableBenchmark = false
        }
        return NativeLiteRtRuntime(engine)
    }
}

/** Hashes the file identity and cache configuration into a safe directory name. */
private fun String.sha256(): String =
    MessageDigest.getInstance("SHA-256").digest(encodeToByteArray()).toHexString()

/** Adapts a loaded native engine to the text chat and benchmark operations. */
private fun contents(prompt: String, parts: List<ChatContentPart>): Contents {
    val items = parts.map {
        when (it) {
            is ChatContentPart.Audio -> Content.AudioBytes(it.wave)
            is ChatContentPart.Image -> Content.ImageBytes(it.value.bytes)
            is ChatContentPart.Text -> Content.Text(it.value)
        }
    }
    val content = if (items.isNotEmpty() && prompt.isBlank()) items else items + Content.Text(prompt)
    return Contents.of(*content.toTypedArray())
}

private class NativeLiteRtRuntime(private val engine: Engine) : LiteRtRuntime {
    // A timed-out native callback still owns its conversation and engine.
    private var active: CompletableDeferred<Unit>? = null

    /** Uses the model's prompt template and supplies prior turns with their original roles. */
    override fun conversation(history: List<ChatMessage>, benchmark: Boolean, profile: LocalRequestProfile): LiteRtTurn {
        check(active?.isCompleted != false) { "Previous request is still stopping. Retry or unload the model." }
        val messages = history.mapNotNull {
            when (it.sender) {
                Sender.CONTEXT_BOUNDARY -> null
                Sender.USER -> Message.user(contents(it.message, it.parts))
                Sender.CHARACTER -> Message.model(it.message)
            }
        }
        val sampling = profile.profile.sampling
        val budget = if (benchmark) 0 else profile.profile.thinking.tokens(profile.profile.replyTokens)
        val config = ConversationConfig(
            systemInstruction = if (benchmark) null else profile.instruction?.let { Contents.of(it) },
            initialMessages = messages,
            samplerConfig = if (benchmark) SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0)
                else sampling?.let {
                    if (it.seed == null) SamplerConfig(it.topK, it.topP, it.temperature)
                    else SamplerConfig(it.topK, it.topP, it.temperature, it.seed)
                },
            automaticToolCalling = false,
            maxOutputToken = if (benchmark) 128 else profile.profile.replyTokens,
            thinkingConfig = ThinkingConfig(enableThinking = budget > 0, thinkingTokenBudget = if (budget > 0) budget else -1)
        )
        val conversation = engine.createConversation(config)
        val released = CompletableDeferred<Unit>()
        active = released
        return NativeLiteRtTurn(conversation, released, sampling?.takeUnless { benchmark }?.let {
            if (it.repetitionPenalty == null && it.presencePenalty == null && it.frequencyPenalty == null) null
            else RepetitionPenaltyConfig(it.repetitionPenalty, it.presencePenalty, it.frequencyPenalty)
        })
    }

    /** Releases engine resources after all conversations have closed. */
    override fun close() {
        val last = active
        if (last == null || last.isCompleted) engine.close()
        else last.invokeOnCompletion { engine.close() }
    }
}

/** Bridges the callback API so a cancelled collector also cancels native work. */
@OptIn(ExperimentalApi::class)
private class NativeLiteRtTurn(
    private val conversation: Conversation,
    private val released: CompletableDeferred<Unit>,
    private val penalties: RepetitionPenaltyConfig?
) : LiteRtTurn {
    private var pending: CompletableDeferred<Unit>? = null

    override fun usage(): LlmUsage {
        val info = runCatching { conversation.getBenchmarkInfo() }.getOrNull()
        return LlmUsage(
            promptTokens = info?.lastPrefillTokenCount?.takeIf { it > 0 },
            completionTokens = info?.lastDecodeTokenCount?.takeIf { it > 0 },
            tokensPerSecond = info?.lastDecodeTokensPerSecond?.takeIf { it.isFinite() && it > 0 },
            contextUsed = runCatching { conversation.getTokenCount() }.getOrNull()?.takeIf { it > 0 },
            capacity = info?.maxNumTokens?.takeIf { it > 0 }
        )
    }

    /** Buffers up to one bounded model reply and preserves whitespace in text deltas. */
    override fun stream(prompt: String) = stream(prompt, emptyList())

    override fun stream(prompt: String, parts: List<ChatContentPart>): Flow<String> =
        events(prompt, parts).filterIsInstance<LlmTurnEvent.TextDelta>().map { it.text }

    override fun events(prompt: String, parts: List<ChatContentPart>): Flow<LlmTurnEvent> = callbackFlow {
        var reportedThinking = false
        val finished = CompletableDeferred<Unit>()
        conversation.sendMessageAsync(contents(prompt, parts), object : MessageCallback {
            /** Forwards visible text and skips non-text channels. */
            override fun onMessage(message: Message) {
                if (!reportedThinking && message.channels.any { (name, value) ->
                        name in setOf("thought", "thinking", "reasoning") && value.isNotBlank()
                    }) {
                    reportedThinking = true
                    trySend(LlmTurnEvent.Progress(InferencePhase.THINKING))
                }
                message.contents.contents.filterIsInstance<Content.Text>().forEach {
                    trySend(LlmTurnEvent.TextDelta(it.text))
                }
            }

            /** Signals successful native completion. */
            override fun onDone() {
                finished.complete(Unit)
                channel.close()
            }

            /** Signals native completion with an error. */
            override fun onError(throwable: Throwable) {
                finished.complete(Unit)
                channel.close(throwable)
            }
        }, repetitionPenaltyConfig = penalties)
        try {
            awaitClose {}
        } finally {
            if (!finished.isCompleted) {
                withContext(NonCancellable) {
                    pending = finished
                    conversation.cancelProcess()
                    withTimeoutOrNull(5_000) { finished.await() }
                }
            }
        }
    }.buffer(Channel.UNLIMITED)

    /** Maps LiteRT-LM's counters and timings into the shared benchmark result. */
    override fun benchmark(
        configuration: LiteRtConfiguration,
        loadSeconds: Double?
    ): LocalBenchmarkResult = conversation.getBenchmarkInfo().let { info ->
        LocalBenchmarkResult(
            configuration.backend,
            configuration.speculativeDecoding,
            loadSeconds,
            info.timeToFirstTokenInSecond,
            info.lastPrefillTokenCount,
            info.lastDecodeTokenCount,
            info.lastPrefillTokensPerSecond,
            info.lastDecodeTokensPerSecond
        )
    }

    /** Releases the native conversation after stream cleanup. */
    override fun close() {
        fun release() {
            try { conversation.close() } finally { released.complete(Unit) }
        }
        val callback = pending
        if (callback == null || callback.isCompleted) release()
        else callback.invokeOnCompletion {
            // Never close from inside the JNI callback itself.
            Dispatchers.IO.dispatch(kotlin.coroutines.EmptyCoroutineContext, Runnable { release() })
        }
    }
}
