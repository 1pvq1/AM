package com.example.androidmaiden.platform.audio

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import kotlin.time.TimeSource

internal class AndroidSttEngine(private val context: Context) : SttEngine {
    override fun supports(source: SttAudioSource) = source == SttAudioSource.MicrophoneStream &&
        Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    /** Guards the on-device API before creating the recognizer. */
    override fun recognize(source: SttAudioSource, options: SttOptions, finish: Deferred<Unit>): Flow<SttEvent> = callbackFlow {
        if (Build.VERSION.SDK_INT < 31 || !supports(source)) {
            trySend(SttEvent.Failed(SttProblem.UNAVAILABLE))
            close()
            return@callbackFlow
        }
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            trySend(SttEvent.Failed(SttProblem.PERMISSION))
            close()
            return@callbackFlow
        }
        val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        var clock = TimeSource.Monotonic.markNow()
        var lastMeter = -50L

        fun result(bundle: Bundle?, final: Boolean) {
            val text = bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            val confidence = bundle?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)?.firstOrNull()?.takeIf { it in 0f..1f }
            if (!text.isNullOrBlank()) {
                val transcript = Transcript(text, clock.elapsedNow().inWholeMilliseconds, options.languageTag, confidence)
                trySend(if (final) SttEvent.Final(transcript) else SttEvent.Partial(transcript))
            } else if (final) trySend(SttEvent.Failed(SttProblem.NO_SPEECH))
            if (final) close()
        }

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                clock = TimeSource.Monotonic.markNow()
                lastMeter = -50L
                trySend(SttEvent.Ready)
            }
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) {
                if (!rmsdB.isFinite()) return
                val elapsed = clock.elapsedNow().inWholeMilliseconds
                if (elapsed - lastMeter < 50) return
                lastMeter = elapsed
                trySend(SttEvent.Audio(WaveformFrame(((rmsdB + 2f) / 14f).coerceIn(0f, 1f), elapsedMillis = elapsed)))
            }
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() { trySend(SttEvent.Finalizing) }
            override fun onError(error: Int) {
                val problem = when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SttProblem.PERMISSION
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> SttProblem.NO_SPEECH
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> SttProblem.UNAVAILABLE
                    else -> SttProblem.RECOGNITION
                }
                trySend(SttEvent.Failed(problem))
                close()
            }
            override fun onResults(results: Bundle?) = result(results, final = true)
            override fun onPartialResults(partialResults: Bundle?) = result(partialResults, final = false)
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        options.languageTag?.let { intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, it) }
        val stopJob = launch {
            finish.await()
            recognizer.stopListening()
            delay(8_000)
            trySend(SttEvent.Failed(SttProblem.TIMEOUT))
            close()
        }
        try {
            recognizer.startListening(intent)
            awaitClose()
        } finally {
            stopJob.cancel()
            recognizer.cancel()
            recognizer.destroy()
        }
    }.flowOn(Dispatchers.Main.immediate)
}
