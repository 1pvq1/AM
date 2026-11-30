package com.example.androidmaiden.platform.usbtransfer

import java.io.*
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.*

/** ADB command output, with diagnostics kept separate from device data. */
internal data class AdbResult(val code: Int, val diagnostics: String, val output: ByteArray)

/** Process interface used by the ADB adapter and its transport tests. */
internal interface AdbCommandRunner {
    /** Runs one command, optionally streaming input and output through caller-owned handlers. */
    suspend fun run(
        executable: Path,
        arguments: List<String>,
        firstFrame: Boolean = false,
        input: suspend (OutputStream) -> Unit = {},
        output: (suspend (InputStream) -> Unit)? = null
    ): AdbResult
}

/** Starts local ADB without a host shell and drains both streams off the UI thread. */
internal class ProcessAdbCommandRunner : AdbCommandRunner {
    /** Runs a command with an idle timeout and terminates only the app-owned client process. */
    override suspend fun run(
        executable: Path,
        arguments: List<String>,
        firstFrame: Boolean,
        input: suspend (OutputStream) -> Unit,
        output: (suspend (InputStream) -> Unit)?
    ): AdbResult = withContext(Dispatchers.IO) {
        val process = ProcessBuilder(listOf(executable.toString()) + arguments).apply {
            environment().keys.removeAll(setOf("ADB_SERVER_SOCKET", "ANDROID_ADB_SERVER_ADDRESS",
                "ANDROID_ADB_SERVER_PORT", "ANDROID_SERIAL", "ADB_TRACE"))
            environment()["LC_ALL"] = "C"
        }.start()
        val lastActivity = AtomicLong(System.nanoTime())
        val idleNanos = TimeUnit.SECONDS.toNanos(if (arguments.firstOrNull() == "-t") 60 else 15)
        coroutineScope {
            val stderr = async { process.errorStream.use { it.readBounded(16_384) } }
            val writer = async {
                // The device can reject a request before consuming stdin. Its exit status decides the outcome.
                try {
                    process.outputStream.use { stream ->
                        input(object : FilterOutputStream(stream) {
                            override fun write(bytes: ByteArray, offset: Int, count: Int) {
                                out.write(bytes, offset, count)
                                lastActivity.set(System.nanoTime())
                            }
                        })
                    }
                    null
                } catch (error: IOException) {
                    error
                }
            }
            val reader = async {
                process.inputStream.use { stream ->
                    val active = object : FilterInputStream(stream) {
                        override fun read(bytes: ByteArray, offset: Int, count: Int): Int =
                            super.read(bytes, offset, count).also {
                                if (it > 0) lastActivity.set(System.nanoTime())
                            }
                    }
                    when {
                        firstFrame -> active.readAdbFrame()
                        output == null -> active.readBounded(MAX_LISTING_BYTES, rejectOverflow = true)
                        else -> {
                            output(active)
                            ByteArray(0)
                        }
                    }
                }
            }
            val timeout = launch {
                while (isActive) {
                    delay(250)
                    if (System.nanoTime() - lastActivity.get() > idleNanos) {
                        throw IOException("ADB stopped responding. Refresh the USB connection and try again.")
                    }
                }
            }
            try {
                val bytes = reader.await()
                if (firstFrame) process.destroy()
                val code = runInterruptible { process.waitFor() }
                val writeError = writer.await()
                if (!firstFrame && code == 0 && writeError != null) throw writeError
                AdbResult(if (firstFrame) 0 else code, stderr.await().decodeToString(), bytes)
            } finally {
                timeout.cancel()
                if (process.isAlive) process.destroyForcibly()
                // Closing the process before structured children join releases blocking pipe reads and writes.
            }
        }
    }
}

private const val MAX_LISTING_BYTES = 8 * 1024 * 1024

/** Reads exactly the first framed device tracker snapshot. */
private fun InputStream.readAdbFrame(): ByteArray {
    val length = readNBytes(4).decodeToString().takeIf { it.length == 4 }?.toIntOrNull(16)
        ?: throw EOFException("ADB device tracker did not return a supported snapshot.")
    return readNBytes(length).also { if (it.size != length) throw EOFException("Incomplete ADB device snapshot.") }
}

/** Caps captured output while continuing to drain diagnostics. */
private fun InputStream.readBounded(limit: Int, rejectOverflow: Boolean = false): ByteArray {
    val result = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count < 0) return result.toByteArray()
        val available = limit - result.size()
        if (rejectOverflow && count > available) throw IOException("The ADB response is too large to display.")
        result.write(buffer, 0, minOf(count, available))
    }
}
