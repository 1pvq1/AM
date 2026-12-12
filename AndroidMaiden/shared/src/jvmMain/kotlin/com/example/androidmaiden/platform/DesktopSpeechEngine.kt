package com.example.androidmaiden.platform

import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.flow
import java.nio.file.Files
import java.nio.file.Path
import kotlin.coroutines.resume

internal class DesktopSpeechEngine : SpeechEngine {
    override fun engines() = if (System.getProperty("os.name").startsWith("Mac") && Files.isExecutable(Path.of("/usr/bin/say"))) {
        listOf(SpeechEngineOption(SYSTEM_SPEECH_ENGINE))
    } else emptyList()

    override suspend fun open(id: String): SpeechSession {
        check(engines().any { it.id == id })
        return object : SpeechSession {
            override fun speak(text: String) = flow {
                var process: Process? = null
                try {
                    withContext(Dispatchers.IO) {
                        process = ProcessBuilder("/usr/bin/say", "-f", "-")
                            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                            .redirectError(ProcessBuilder.Redirect.DISCARD)
                            .start()
                        requireNotNull(process).outputStream.bufferedWriter(Charsets.UTF_8).use {
                            // Prevent Speech Synthesis Manager control sequences embedded in reply text.
                            it.write(text.replace("[[", "[ ["))
                        }
                    }
                    val child = requireNotNull(process)
                    emit(Unit)
                    val exit = suspendCancellableCoroutine { continuation ->
                        child.onExit().thenAccept { continuation.resume(it.exitValue()) }
                    }
                    check(exit == 0)
                } finally {
                    process?.let { child ->
                        if (child.isAlive) child.destroyForcibly()
                        withContext(NonCancellable + Dispatchers.IO) { child.waitFor() }
                    }
                }
            }

            override fun close() = Unit
        }
    }
}
