package com.example.androidmaiden.platform.audio

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import java.util.UUID

internal class AndroidSpeechEngine(private val context: Context) : SpeechEngine {
    override fun engines(): List<SpeechEngineOption> {
        val installed = context.packageManager
            .queryIntentServices(Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0)
            .distinctBy { it.serviceInfo.packageName }
            .map { SpeechEngineOption("android:${it.serviceInfo.packageName}", it.loadLabel(context.packageManager).toString()) }
            .sortedBy { it.name }
        return if (installed.isEmpty()) emptyList() else listOf(SpeechEngineOption(SYSTEM_SPEECH_ENGINE)) + installed
    }

    override suspend fun open(id: String): SpeechSession {
        check(engines().any { it.id == id })
        val ready = CompletableDeferred<Int>()
        val engine = TextToSpeech(context, { ready.complete(it) }, id.takeUnless { it == SYSTEM_SPEECH_ENGINE }?.removePrefix("android:"))
        try {
            check(ready.await() == TextToSpeech.SUCCESS)
            engine.setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build())
            return Session(engine)
        } catch (failure: Throwable) {
            engine.shutdown()
            throw failure
        }
    }

    private class Session(private val engine: TextToSpeech) : SpeechSession {
        override fun speak(text: String) = callbackFlow {
            val token = UUID.randomUUID().toString()
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String) {
                    if (utteranceId == token) trySend(Unit)
                }

                override fun onDone(utteranceId: String) {
                    if (utteranceId == token) channel.close()
                }

                @Deprecated("Android legacy callback")
                override fun onError(utteranceId: String) {
                    if (utteranceId == token) channel.close(IllegalStateException("Speech failed"))
                }

                override fun onStop(utteranceId: String, interrupted: Boolean) {
                    if (utteranceId == token) channel.close(IllegalStateException("Speech interrupted"))
                }
            })
            if (engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, token) != TextToSpeech.SUCCESS) {
                channel.close(IllegalStateException("Speech failed"))
            }
            awaitClose { engine.setOnUtteranceProgressListener(null) }
        }

        override fun close() {
            engine.stop()
            engine.shutdown()
        }
    }
}
