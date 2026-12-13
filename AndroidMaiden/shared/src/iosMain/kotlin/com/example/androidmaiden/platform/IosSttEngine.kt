package com.example.androidmaiden.platform

import com.example.androidmaiden.domain.service.*
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.get
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import platform.AVFAudio.*
import platform.Foundation.NSLocale
import platform.Foundation.NSURL
import platform.Speech.*
import kotlin.math.sqrt
import kotlin.time.TimeSource

@OptIn(ExperimentalForeignApi::class)
internal class IosSttEngine : SttEngine {
    override fun supports(source: SttAudioSource) = true

    override fun recognize(source: SttAudioSource, options: SttOptions, finish: Deferred<Unit>): Flow<SttEvent> = callbackFlow {
        val speechPermission = CompletableDeferred<SFSpeechRecognizerAuthorizationStatus>()
        if (options.allowPermissionPrompt) SFSpeechRecognizer.requestAuthorization { speechPermission.complete(it) }
        else speechPermission.complete(SFSpeechRecognizer.authorizationStatus())
        if (speechPermission.await() != SFSpeechRecognizerAuthorizationStatus.SFSpeechRecognizerAuthorizationStatusAuthorized) {
            trySend(SttEvent.Failed(SttProblem.PERMISSION))
            close()
            return@callbackFlow
        }
        val recognizer = options.languageTag?.let { SFSpeechRecognizer(NSLocale(localeIdentifier = it)) }
            ?: SFSpeechRecognizer()
        if (!recognizer.supportsOnDeviceRecognition || !recognizer.available) {
            trySend(SttEvent.Failed(SttProblem.UNAVAILABLE))
            close()
            return@callbackFlow
        }
        val microphone = source is SttAudioSource.MicrophoneStream
        val audio = AVAudioSession.sharedInstance()
        val engine = if (microphone) AVAudioEngine() else null
        val bufferRequest = if (microphone) SFSpeechAudioBufferRecognitionRequest() else null
        val request = when (source) {
            SttAudioSource.MicrophoneStream -> requireNotNull(bufferRequest)
            is SttAudioSource.AudioFileStream -> SFSpeechURLRecognitionRequest(NSURL.fileURLWithPath(source.path))
        }
        request.shouldReportPartialResults = true
        request.requiresOnDeviceRecognition = true

        if (microphone) {
            val permission = CompletableDeferred<Boolean>()
            if (options.allowPermissionPrompt) audio.requestRecordPermission { permission.complete(it) }
            else permission.complete(audio.recordPermission == AVAudioSessionRecordPermissionGranted)
            if (!permission.await()) {
                trySend(SttEvent.Failed(SttProblem.PERMISSION))
                close()
                return@callbackFlow
            }
        }

        val clock = TimeSource.Monotonic.markNow()
        val previousCategory = audio.category
        val previousMode = audio.mode
        val previousOptions = audio.categoryOptions
        var tapped = false
        var audioConfigured = false
        var task: SFSpeechRecognitionTask? = null
        try {
            if (engine != null) {
                check(audio.setCategory(AVAudioSessionCategoryPlayAndRecord, error = null))
                audioConfigured = true
                check(audio.setActive(true, error = null))
                val input = engine.inputNode
                val format = input.outputFormatForBus(0u)
                check(format.channelCount > 0u && format.sampleRate > 0)
                var lastMeter = -50L
                input.installTapOnBus(0u, 1024u, format) { buffer, _ ->
                    if (buffer != null) {
                        bufferRequest?.appendAudioPCMBuffer(buffer)
                        val elapsed = clock.elapsedNow().inWholeMilliseconds
                        if (elapsed - lastMeter >= 50) {
                            lastMeter = elapsed
                            val channel = buffer.floatChannelData?.get(0)
                            val count = buffer.frameLength.toInt()
                            if (channel != null && count > 0) {
                                var sum = 0f
                                for (index in 0 until count) sum += channel[index] * channel[index]
                                trySend(SttEvent.Audio(WaveformFrame(sqrt(sum / count).coerceIn(0f, 1f), elapsedMillis = elapsed)))
                            }
                        }
                    }
                }
                tapped = true
                engine.prepare()
                check(engine.startAndReturnError(null))
            }
            trySend(SttEvent.Ready)
            task = recognizer.recognitionTaskWithRequest(request) { result, error ->
                if (result != null) {
                    val transcription = result.bestTranscription
                    val confidence = transcription.segments.mapNotNull {
                        (it as? SFTranscriptionSegment)?.confidence?.takeIf { value -> value in 0f..1f }
                    }.takeIf { it.isNotEmpty() }?.average()?.toFloat()
                    val transcript = Transcript(transcription.formattedString, clock.elapsedNow().inWholeMilliseconds,
                        options.languageTag, confidence)
                    trySend(if (result.final) SttEvent.Final(transcript) else SttEvent.Partial(transcript))
                    if (result.final) close()
                }
                if (error != null) {
                    trySend(SttEvent.Failed(SttProblem.RECOGNITION))
                    close()
                }
            }
            val stopJob = launch {
                finish.await()
                engine?.stop()
                bufferRequest?.endAudio()
                task?.finish()
                delay(8_000)
                trySend(SttEvent.Failed(SttProblem.TIMEOUT))
                close()
            }
            try {
                awaitClose()
            } finally {
                stopJob.cancel()
            }
        } finally {
            engine?.stop()
            if (tapped) engine?.inputNode?.removeTapOnBus(0u)
            bufferRequest?.endAudio()
            task?.cancel()
            if (audioConfigured) {
                audio.setActive(false, error = null)
                audio.setCategory(previousCategory, mode = previousMode, options = previousOptions, error = null)
            }
        }
    }.flowOn(Dispatchers.Main.immediate)
}
