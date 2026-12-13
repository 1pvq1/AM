package com.example.androidmaiden.platform

import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.File

internal class DesktopSttEngine(
    private val helper: File? = sequenceOf(
        System.getProperty("maiden.speech.helper")?.let(::File),
        System.getProperty("compose.application.resources.dir")?.let { File(it, "speech-input/maiden-speech-input") }
    ).filterNotNull().firstOrNull(File::canExecute)
) : SttEngine {
    override val canRecord get() = supports(SttAudioSource.MicrophoneStream)
    override fun supports(source: SttAudioSource) =
        System.getProperty("os.name").startsWith("Mac") && helper?.canExecute() == true

    override fun recognize(source: SttAudioSource, options: SttOptions, finish: Deferred<Unit>): Flow<SttEvent> =
        callbackFlow {
            if (!supports(source)) {
                send(SttEvent.Failed(SttProblem.UNAVAILABLE))
                close()
                return@callbackFlow
            }
            val args = buildList {
                add(requireNotNull(helper).absolutePath)
                add(if (source is SttAudioSource.AudioFileStream) "file" else if (options.recording) "record" else "mic")
                add(options.languageTag ?: "-")
                add(if (options.allowPermissionPrompt) "prompt" else "authorized-only")
                if (source is SttAudioSource.AudioFileStream) add(source.path)
            }
            val child = ProcessBuilder(args).redirectError(ProcessBuilder.Redirect.DISCARD).start()
            val receive = launch {
                val pcm = MicFrames(options.recording)
                val problem = try {
                    child.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                        while (true) {
                            val line = reader.readEventLine() ?: break
                            val event = decodeDesktopSpeechEvent(line, pcm) ?: continue
                            send(event)
                            if (event == SttEvent.Ready && source is SttAudioSource.AudioFileStream) {
                                launch {
                                    // File recognition can finish before all frames are consumed.
                                    // The report runner separately measures the entire source.
                                    runCatching {
                                        readPcmFile(File(source.path)) { frame, _ ->
                                            send(SttEvent.Audio(frame))
                                            delay(32)
                                        }
                                    }.onFailure { if (it is CancellationException) throw it }
                                }
                            }
                            if (event is SttEvent.Failed || event is SttEvent.Final || event is SttEvent.Recorded) {
                                close()
                                return@launch
                            }
                        }
                    }
                    SttProblem.RECOGNITION
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    SttProblem.RECOGNITION
                }
                send(SttEvent.Failed(problem))
                close()
            }
            val finalize = launch {
                finish.await()
                runCatching {
                    child.outputStream.write("finish\n".toByteArray())
                    child.outputStream.flush()
                }
                delay(10_000)
                send(SttEvent.Failed(SttProblem.TIMEOUT))
                close()
            }
            try {
                awaitClose { child.destroyForcibly() }
            } finally {
                receive.cancel()
                finalize.cancel()
                withContext(NonCancellable) { child.waitFor() }
            }
        }.flowOn(Dispatchers.IO)
}

private fun BufferedReader.readEventLine(): String? {
    val line = StringBuilder()
    while (true) {
        when (val next = read()) {
            -1 -> return null
            10 -> return line.toString()
            else -> {
                check(line.length < 262_144) { "Speech event exceeds the wire size limit." }
                line.append(next.toChar())
            }
        }
    }
}

@Serializable
private data class DesktopSpeechEvent(
    val version: Int,
    val type: String,
    val elapsedMillis: Long = 0,
    val level: Float? = null,
    val pcm: String? = null,
    val text: String? = null,
    val languageTag: String? = null,
    val confidence: Float? = null,
    val problem: SttProblem? = null
)

internal class MicFrames(recording: Boolean) {
    private val spectrum = SpeechSpectrum()
    private val samples = ShortArray(spectrum.sampleCount)
    private var used = 0
    private val saved = if (recording) java.io.ByteArrayOutputStream() else null

    fun accept(encoded: String, elapsed: Long): SttEvent? {
        val bytes = java.util.Base64.getDecoder().decode(encoded)
        require(bytes.size % 2 == 0)
        if (saved != null && saved.size() + bytes.size > 100 * 1024 * 1024 - 44) return SttEvent.Failed(SttProblem.INPUT)
        saved?.write(bytes)
        var frame: WaveformFrame? = null
        for (offset in bytes.indices step 2) {
            samples[used++] = ((bytes[offset].toInt() and 255) or (bytes[offset + 1].toInt() shl 8)).toShort()
            if (used == samples.size) {
                frame = spectrum.analyze(samples, elapsed)
                used = 0
            }
        }
        return frame?.let { SttEvent.Audio(it) }
    }

    fun recording(): SttEvent {
        val bytes = requireNotNull(saved).toByteArray()
        if (bytes.isEmpty()) return SttEvent.Failed(SttProblem.NO_SPEECH)
        val data = wave(bytes, bytes.size)
        return SttEvent.Recorded(AttachmentInput("Voice-${System.currentTimeMillis()}.wav", AttachmentSource.RECORDING) {
            okio.Buffer().write(data)
        })
    }
}

internal fun decodeDesktopSpeechEvent(line: String, frames: MicFrames = MicFrames(false)): SttEvent? {
    val value = Json.decodeFromString<DesktopSpeechEvent>(line)
    require(value.version == 1 && value.elapsedMillis >= 0)
    return when (value.type) {
        "pcm" -> frames.accept(requireNotNull(value.pcm), value.elapsedMillis)
        "recorded" -> frames.recording()
        "ready" -> SttEvent.Ready
        "finalizing" -> SttEvent.Finalizing
        "level" -> SttEvent.Audio(WaveformFrame(requireNotNull(value.level).coerceIn(0f, 1f), elapsedMillis = value.elapsedMillis))
        "partial", "final" -> {
            val transcript = Transcript(
                requireNotNull(value.text), value.elapsedMillis, value.languageTag?.replace('_', '-'),
                value.confidence?.takeIf { it in 0f..1f }
            )
            if (value.type == "final") SttEvent.Final(transcript) else SttEvent.Partial(transcript)
        }
        "error" -> SttEvent.Failed(requireNotNull(value.problem))
        else -> error("Unknown speech event type.")
    }
}
