package com.example.androidmaiden.platform

import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.*
import java.io.File
import kotlin.math.max
import kotlin.test.*

class AudioFileHarnessTest {
    private val reportJson = Json { prettyPrint = true }

    @Test
    fun versionedEventsPreserveLanguageTextAndTimestamps() {
        val final = decodeDesktopSpeechEvent(
            """{"version":1,"type":"final","text":"你好","languageTag":"zh_CN","elapsedMillis":315,"confidence":0.9}"""
        )
        assertEquals(SttEvent.Final(Transcript("你好", 315, "zh-CN", 0.9f)), final)
        assertEquals(SttEvent.Failed(SttProblem.PERMISSION),
            decodeDesktopSpeechEvent("""{"version":1,"type":"error","problem":"PERMISSION"}"""))
        assertFails { decodeDesktopSpeechEvent("""{"version":2,"type":"ready"}""") }
    }

    @Test
    fun optInAudioFileReport() = runBlocking {
        val file = System.getProperty("maiden.voice.file")?.let(::File) ?: return@runBlocking
        val locale = System.getProperty("maiden.voice.locale")?.takeIf(String::isNotBlank)
        val model = System.getProperty("maiden.voice.model")?.let(::File)
        val translated = System.getProperty("maiden.voiceTranslationLocale")
        val startSeconds = System.getProperty("maiden.voiceStartSeconds")?.toInt() ?: 0
        val maxSeconds = System.getProperty("maiden.voiceMaxSeconds")?.toInt()
        val reportDirectory = File("build/reports/voice").apply { mkdirs() }
        val baseName = file.nameWithoutExtension.replace(Regex("[^\\p{L}\\p{N}._-]+"), "-")
        val all = Metrics()
        val windows = mutableListOf<Metrics>()
        readPcmFile(file) { frame, clipped ->
            all.add(frame, clipped)
            val second = ((frame.elapsedMillis - 1).coerceAtLeast(0) / 1_000).toInt()
            while (windows.size <= second) windows.add(Metrics())
            windows[second].add(frame, clipped)
        }
        assertTrue(all.frames > 0)
        val events = mutableListOf<JsonObject>()
        val engine = DesktopSttEngine()
        val sttResult = if (model != null) {
            transcribeWithGemma(model, file, reportDirectory.resolve("model-cache"), locale, translated, startSeconds,
                maxSeconds, events::add)
            when (events.count { it["parsed"]?.jsonPrimitive?.boolean == true }) {
                0 -> "MODEL_UNPARSED"
                events.size -> "MODEL_FINAL"
                else -> "MODEL_PARTIAL"
            }
        } else withTimeoutOrNull(75_000) {
            var outcome = SttProblem.RECOGNITION.name
            engine.recognize(SttAudioSource.AudioFileStream(file.absolutePath), SttOptions(locale, false),
                CompletableDeferred()).collect { event ->
                when (event) {
                    is SttEvent.Partial -> events.add(event.transcript.json("partial"))
                    is SttEvent.Final -> {
                        events.add(event.transcript.json("final"))
                        outcome = "FINAL"
                    }
                    is SttEvent.Failed -> outcome = event.problem.name
                    else -> Unit
                }
            }
            outcome
        } ?: SttProblem.TIMEOUT.name
        val report = buildJsonObject {
            put("source", file.name)
            put("localeHint", locale)
            put("recognition", sttResult)
            put("engine", model?.name ?: "macOS system speech")
            put("translation", translated ?: if (model == null) "UNAVAILABLE" else "NOT_REQUESTED")
            if (model != null) {
                put("transcriptionStartSeconds", startSeconds)
                put("transcriptionMaxSeconds", maxSeconds)
            }
            put("audio", all.json())
            putJsonArray("audioSeconds") {
                windows.forEachIndexed { second, window ->
                    add(buildJsonObject {
                        put("startMillis", second * 1_000)
                        put("metrics", window.json())
                    })
                }
            }
            put("transcripts", JsonArray(events))
        }
        val suffix = when {
            model == null -> ""
            startSeconds == 0 && maxSeconds == null -> "-gemma-full"
            else -> "-gemma-${startSeconds}s"
        }
        val output = reportDirectory.resolve("$baseName$suffix.json")
        output.writeText(reportJson.encodeToString(JsonObject.serializer(), report))
        println("Local voice report: ${output.absolutePath} ($sttResult, ${all.elapsed} ms)")
    }

    private fun Transcript.json(type: String) = buildJsonObject {
        put("type", type)
        put("text", text)
        put("elapsedMillis", elapsedMillis)
        put("languageTag", languageTag)
        put("confidence", confidence)
    }

    private class Metrics {
        var elapsed = 0L
        var frames = 0
        private var quiet = 0
        private var clippedSamples = 0L
        private var peakRms = 0f
        private var rms = 0.0
        private val peaks = FloatArray(16)
        private val active = IntArray(16)

        fun add(frame: WaveformFrame, clipped: Int) {
            elapsed = frame.elapsedMillis
            frames++
            if (frame.level < 0.005f) quiet++
            clippedSamples += clipped
            peakRms = max(peakRms, frame.level)
            rms += frame.level
            frame.bands.forEachIndexed { index, amplitude ->
                peaks[index] = max(peaks[index], amplitude)
                if (amplitude >= 0.05f) active[index]++
            }
        }

        fun json() = buildJsonObject {
            put("endMillis", elapsed)
            put("frameCount", frames)
            put("quietFrameCount", quiet)
            put("fullScaleSampleCount", clippedSamples)
            put("meanFrameRms", if (frames == 0) 0.0 else rms / frames)
            put("peakFrameRms", peakRms)
            put("bandPeaks", JsonArray(peaks.map(::JsonPrimitive)))
            put("bandActiveFrames", JsonArray(active.map(::JsonPrimitive)))
        }
    }
}
