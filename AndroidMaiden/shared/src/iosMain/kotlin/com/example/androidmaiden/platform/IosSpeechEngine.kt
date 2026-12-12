package com.example.androidmaiden.platform

import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.CompletableDeferred
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import platform.AVFAudio.AVSpeechBoundary
import platform.AVFAudio.AVSpeechSynthesizer
import platform.AVFAudio.AVSpeechSynthesizerDelegateProtocol
import platform.AVFAudio.AVSpeechUtterance
import platform.darwin.NSObject

@OptIn(ExperimentalForeignApi::class)
internal class IosSpeechEngine : SpeechEngine {
    override fun engines() = listOf(SpeechEngineOption(SYSTEM_SPEECH_ENGINE))

    override suspend fun open(id: String): SpeechSession {
        check(id == SYSTEM_SPEECH_ENGINE)
        return Session()
    }

    private class Session : SpeechSession {
        private val synthesizer = AVSpeechSynthesizer()
        private var active: AVSpeechUtterance? = null
        private val delegate = object : NSObject(), AVSpeechSynthesizerDelegateProtocol {
            var started = CompletableDeferred<Unit>()
            var finished = CompletableDeferred<Unit>()

            @ObjCSignatureOverride
            override fun speechSynthesizer(synthesizer: AVSpeechSynthesizer, didStartSpeechUtterance: AVSpeechUtterance) {
                if (didStartSpeechUtterance == active) started.complete(Unit)
            }

            @ObjCSignatureOverride
            override fun speechSynthesizer(synthesizer: AVSpeechSynthesizer, didFinishSpeechUtterance: AVSpeechUtterance) {
                if (didFinishSpeechUtterance == active) {
                    started.complete(Unit)
                    finished.complete(Unit)
                }
            }

            @ObjCSignatureOverride
            override fun speechSynthesizer(synthesizer: AVSpeechSynthesizer, didCancelSpeechUtterance: AVSpeechUtterance) {
                if (didCancelSpeechUtterance == active) {
                    val error = IllegalStateException("Speech interrupted")
                    started.completeExceptionally(error)
                    finished.completeExceptionally(error)
                }
            }
        }

        init {
            synthesizer.delegate = delegate
        }

        override fun speak(text: String) = flow {
            delegate.started = CompletableDeferred()
            delegate.finished = CompletableDeferred()
            val utterance = AVSpeechUtterance(string = text)
            active = utterance
            synthesizer.speakUtterance(utterance)
            delegate.started.await()
            emit(Unit)
            delegate.finished.await()
            active = null
        }

        override fun pause() = synthesizer.pauseSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
        override fun resume() = synthesizer.continueSpeaking()

        override fun close() {
            active = null
            synthesizer.delegate = null
            synthesizer.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
        }
    }
}
