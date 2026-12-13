package com.example.androidmaiden.platform

import com.google.ai.edge.litertlm.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.io.File
import kotlin.time.TimeSource

private const val AUDIO_WINDOW_SECONDS = 20

/** An opt-in comparison for file QA. The chat and microphone engines share no native state with it. */
@OptIn(ExperimentalApi::class)
internal suspend fun transcribeWithGemma(
    model: File,
    audio: File,
    cache: File,
    locale: String?,
    translationLocale: String?,
    startSeconds: Int,
    maxSeconds: Int?,
    onChunk: (JsonObject) -> Unit
) = withContext(Dispatchers.IO) {
    require(model.isFile && model.canRead())
    requireLocale(locale)
    requireLocale(translationLocale)
    cache.mkdirs()
    val basePrompt = """
        Transcribe only the intelligible words actually heard from the audio, including singing.
        Return an empty text if there are no intelligible words. Use [inaudible] for unclear sections.
        Do not infer lyrics, identify the song, describe sounds, or repeat this instruction.
    """.trimIndent()
    val prompt = buildString {
        appendLine(basePrompt)
        if (locale != null) appendLine("The source language hint is $locale. Preserve the source language.")
        if (translationLocale != null) appendLine("Translate the recognized words into $translationLocale.")
        append("Return one JSON object with text, languageTag (BCP 47 or null), and translation (null if not requested).")
    }
    val config = EngineConfig(
        modelPath = model.absolutePath,
        backend = Backend.CPU(),
        audioBackend = Backend.CPU(),
        maxNumTokens = 2_048,
        cacheDir = cache.absolutePath
    )
    Engine(config).use { engine ->
        engine.initialize()
        var startMillis = startSeconds * 1_000L
        decodePcmFile(audio, VOICE_PCM_RATE * AUDIO_WINDOW_SECONDS, startSeconds, maxSeconds) { bytes, count ->
            val durationMillis = count * 1_000L / (VOICE_PCM_RATE * Short.SIZE_BYTES)
            val clock = TimeSource.Monotonic.markNow()
            val raw = engine.createConversation(
                ConversationConfig(
                    automaticToolCalling = false,
                    samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0),
                    maxOutputToken = 256,
                    thinkingConfig = ThinkingConfig(enableThinking = false)
                )
            ).use { conversation ->
                conversation.sendMessage(Contents.of(Content.AudioBytes(wave(bytes, count)), Content.Text(prompt)))
                    .contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
            }
            val stripped = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val transcript = runCatching { Json.parseToJsonElement(stripped) as JsonObject }.getOrNull()
            onChunk(buildJsonObject {
                put("type", "modelFinal")
                put("startMillis", startMillis)
                put("endMillis", startMillis + durationMillis)
                put("processingMillis", clock.elapsedNow().inWholeMilliseconds)
                put("text", transcript.string("text"))
                put("languageTag", transcript.string("languageTag"))
                put("translation", transcript.string("translation")?.takeIf { translationLocale != null })
                put("parsed", transcript != null)
                put("rawModelOutput", raw)
            })
            startMillis += durationMillis
        }
    }
}

private fun JsonObject?.string(key: String): String? =
    (this?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun requireLocale(locale: String?) {
    require(locale == null || locale.matches(Regex("[A-Za-z0-9]+(-[A-Za-z0-9]+)*"))) { "Supply a BCP 47 language tag." }
}
