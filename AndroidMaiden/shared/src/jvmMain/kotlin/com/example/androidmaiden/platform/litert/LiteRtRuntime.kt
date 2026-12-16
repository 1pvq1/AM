package com.example.androidmaiden.platform.litert

import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.service.ChatContentPart
import com.example.androidmaiden.domain.service.ChatAttachmentKind
import com.google.ai.edge.litertlm.*
import java.nio.file.*
import java.security.*
import kotlin.io.path.*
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

    /** Reads native metrics after the stream completes. */
    fun benchmark(configuration: LiteRtConfiguration, loadSeconds: Double?): LocalBenchmarkResult
}

/** Opens native engines and isolates the LiteRT-LM-specific API from lifecycle policy. */
@OptIn(ExperimentalApi::class)
internal class LiteRtRuntimeFactory(private val cacheRoot: Path) {
    /** Creates the selected engine with the requested executors and an application-owned cache. */
    fun open(configuration: LiteRtConfiguration): LiteRtRuntime {
        val baseKey = "${configuration.fingerprint}:${configuration.backend}:${configuration.speculativeDecoding}"
        val cacheKey = if (configuration.contextTokens == 4096 && configuration.cpuThreads == null) baseKey
            else "$baseKey:${configuration.contextTokens}:${configuration.cpuThreads}"
        val key = if (configuration.media.isEmpty()) cacheKey else cacheKey + configuration.media.sortedBy { it.name }
        val cache = cacheRoot.resolve("0.16.1").resolve(key.sha256()).createDirectories()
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
                cacheDir = cache.toString()
            )
        )
        ExperimentalFlags.enableBenchmark = true
        ExperimentalFlags.enableSpeculativeDecoding = configuration.speculativeDecoding
        try {
            engine.initialize()
        } catch (error: Exception) {
            if (engine.isInitialized()) engine.close()
            throw error
        } finally {
            ExperimentalFlags.enableBenchmark = false
            ExperimentalFlags.enableSpeculativeDecoding = null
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
    /** Uses the model's prompt template and supplies prior turns with their original roles. */
    override fun conversation(history: List<ChatMessage>, benchmark: Boolean, profile: LocalRequestProfile): LiteRtTurn {
        val messages = history.mapNotNull {
            when (it.sender) {
                Sender.CONTEXT_BOUNDARY -> null
                Sender.USER -> Message.user(contents(it.message, it.parts))
                Sender.CHARACTER -> Message.model(it.message)
            }
        }
        val sampling = profile.profile.sampling
        val config = ConversationConfig(
            systemInstruction = if (benchmark) null else profile.instruction?.let { Contents.of(it) },
            initialMessages = messages,
            samplerConfig = if (benchmark) SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0)
                else sampling?.let { SamplerConfig(it.topK, it.topP, it.temperature) },
            automaticToolCalling = false,
            maxOutputToken = if (benchmark) 128 else profile.profile.replyTokens,
            thinkingConfig = ThinkingConfig(enableThinking = false)
        )
        return NativeLiteRtTurn(engine.createConversation(config))
    }

    /** Releases engine resources after all conversations have closed. */
    override fun close() = engine.close()
}

/** Bridges the callback API so a cancelled collector also cancels native work. */
@OptIn(ExperimentalApi::class)
private class NativeLiteRtTurn(private val conversation: Conversation) : LiteRtTurn {
    /** Buffers up to one bounded model reply and preserves whitespace in text deltas. */
    override fun stream(prompt: String) = stream(prompt, emptyList())

    override fun stream(prompt: String, parts: List<ChatContentPart>): Flow<String> = callbackFlow {
        val finished = CompletableDeferred<Unit>()
        conversation.sendMessageAsync(contents(prompt, parts), object : MessageCallback {
            /** Forwards visible text and skips non-text channels. */
            override fun onMessage(message: Message) {
                message.contents.contents.filterIsInstance<Content.Text>().forEach { trySend(it.text) }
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
        })
        try {
            awaitClose {}
        } finally {
            if (!finished.isCompleted) {
                withContext(NonCancellable) {
                    conversation.cancelProcess()
                    finished.await()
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
    override fun close() = conversation.close()
}
