package com.example.androidmaiden.platform.usbtransfer

import com.example.androidmaiden.domain.usbtransfer.*
import java.io.*
import java.nio.file.*
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.*
import kotlinx.coroutines.sync.*
import kotlinx.serialization.json.*

/** Owns the helper process and serializes commands over its newline-delimited JSON protocol. */
internal class MtpHelperClient(
    private val executable: Path = Path.of(
        System.getProperty("compose.application.resources.dir", "."), "usb-transfer", "bin", "maiden-mtp"
    )
) {
    private data class Connection(
        val process: Process,
        val input: BufferedWriter,
        val frames: ReceiveChannel<JsonObject>
    )

    private val lock = Mutex()
    private val readerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var connection: Connection? = null
    private var sequence = 0L

    /** Sends one request and allows native cancellation to complete before releasing its stream. */
    suspend fun execute(
        command: String,
        arguments: Map<String, JsonElement> = emptyMap(),
        onProgress: (Long, Long?) -> Unit = { _, _ -> }
    ): JsonElement = withContext(Dispatchers.IO) {
        lock.withLock {
            val session = connection ?: start().also { connection = it }
            val request = ++sequence
            val fields = arguments + mapOf("id" to JsonPrimitive(request), "command" to JsonPrimitive(command))
            try {
                session.send(JsonObject(fields))
                val frame = withTimeoutOrNull(90_000) {
                    // Progress restarts the idle timeout so large connected transfers can finish.
                    session.nextFrame(request)
                }
                val result = session.finish(request, frame, onProgress)
                response(result)
            } catch (cancelled: CancellationException) {
                if (cancelled is UsbCopyCancelled) throw cancelled
                withContext(NonCancellable) {
                    val terminal = runCatching {
                        session.send(buildJsonObject {
                            put("id", request)
                            put("command", "cancel")
                        })
                        withTimeoutOrNull(5_000) {
                            var frame = session.nextFrame(request)
                            while (frame.string("event") == "progress") frame = session.nextFrame(request)
                            frame
                        }
                    }.getOrNull()
                    if (terminal == null || terminal.string("code") == "DISCONNECTED") stop()
                    val warning = terminal?.string("message")?.takeIf { it.contains("partial copy") }
                        ?: if (terminal == null) partialWarning(command, arguments) else ""
                    if (warning.isNotEmpty()) throw UsbCopyCancelled(warning)
                }
                throw cancelled
            } catch (lost: UsbSessionLost) {
                stop()
                if (lost.message.orEmpty().contains("partial copy")) throw lost
                throw UsbSessionLost(lost.message.orEmpty() + if (lost is HelperUnavailable) {
                    partialWarning(command, arguments)
                } else "")
            } catch (_: IOException) {
                stop()
                throw UsbSessionLost("The USB helper stopped responding. Refresh to reconnect." +
                    partialWarning(command, arguments))
            }
        }
    }

    /** Shuts down the process after the active command's cleanup has finished. */
    suspend fun disconnect() = withContext(Dispatchers.IO) {
        lock.withLock { stop() }
    }

    /** Starts the helper from the current app's resources and drains its protocol off the UI thread. */
    private fun start(): Connection {
        check(Files.isExecutable(executable)) {
            "The USB transfer helper is missing. Open a complete AndroidMaiden app bundle."
        }
        val process = ProcessBuilder(executable.toAbsolutePath().toString())
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
        val frames = Channel<JsonObject>(Channel.BUFFERED)
        readerScope.launch {
            try {
                process.inputStream.bufferedReader().use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        frames.send(Json.parseToJsonElement(line).jsonObject)
                    }
                }
            } catch (error: Exception) {
                frames.close(error)
            } finally {
                frames.close()
            }
        }
        return Connection(process, process.outputStream.bufferedWriter(), frames)
    }

    /** Delivers one command as a complete UTF-8 line. */
    private fun Connection.send(fields: JsonObject) {
        input.write(fields.toString())
        input.newLine()
        input.flush()
    }

    /** Accepts frames only from the command that owns the session. */
    private suspend fun Connection.nextFrame(request: Long): JsonObject {
        val frame = frames.receiveCatching().getOrNull()
            ?: throw HelperUnavailable("The USB helper closed. Refresh to reconnect.")
        if (frame["id"]?.jsonPrimitive?.longOrNull != request) {
            throw HelperUnavailable("The USB helper returned an unexpected response. Refresh to reconnect.")
        }
        return frame
    }

    /** Delivers progress until the helper reports completion or the connection goes idle. */
    private suspend fun Connection.finish(
        request: Long,
        first: JsonObject?,
        onProgress: (Long, Long?) -> Unit
    ): JsonObject {
        var frame = first
        while (frame?.string("event") == "progress") {
            onProgress(frame["bytes"]?.jsonPrimitive?.longOrNull ?: 0L,
                frame["total"]?.jsonPrimitive?.longOrNull)
            frame = withTimeoutOrNull(90_000) { nextFrame(request) }
        }
        return frame ?: throw HelperUnavailable("The USB operation timed out. Refresh to reconnect.")
    }

    /** Converts native errors to the domain outcomes that determine recovery. */
    private fun response(frame: JsonObject): JsonElement {
        if (frame.string("event") == "result") return frame["value"] ?: JsonNull
        val message = frame.string("message") ?: "The USB operation failed."
        throw when (frame.string("code")) {
            "CONFLICT" -> UsbDestinationChanged()
            "DISCONNECTED" -> UsbSessionLost(message)
            "CANCELLED" -> UsbCopyCancelled(message)
            else -> IOExceptionFromHelper(message)
        }
    }

    /** Conservatively names an upload that may still exist after the helper becomes unreachable. */
    private fun partialWarning(command: String, arguments: Map<String, JsonElement>): String =
        if (command == "upload") " A partial copy named “${arguments["name"]?.jsonPrimitive?.content}” may remain on the phone."
        else ""

    /** Closes the request stream and terminates a helper that fails to exit on its own. */
    private fun stop() {
        val current = connection ?: return
        connection = null
        runCatching { current.input.close() }
        if (!current.process.waitFor(1, TimeUnit.SECONDS)) {
            current.process.destroyForcibly()
            current.process.waitFor(1, TimeUnit.SECONDS)
        }
        current.frames.cancel()
    }

    private class HelperUnavailable(message: String) : UsbSessionLost(message)
    private class IOExceptionFromHelper(message: String) : Exception(message)
}

/** Reads a string field without converting JSON null into a literal string. */
internal fun JsonObject.string(key: String): String? = get(key)?.jsonPrimitive?.contentOrNull
