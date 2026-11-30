package com.example.androidmaiden.platform.usbtransfer

import com.example.androidmaiden.domain.usbtransfer.*
import java.io.*
import java.nio.file.*
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.*

/** Browses and copies files on the selected USB ADB transport within Android shared storage. */
internal class AdbTransferTransport(
    private val executable: AdbExecutable,
    private val runner: AdbCommandRunner
) : AndroidTransferTransport {
    private data class Session(val adb: Path, val id: String, val root: String)

    private var discoveredWith: Path? = null
    private var session: Session? = null

    /** Finds cable-connected phones using the installed Platform-Tools executable. */
    override suspend fun devices(): List<UsbDevice> {
        val adb = executable.resolve()
        return adbUsbDevices(runner, adb).also {
            if (discoveredWith != adb) session = null
            discoveredWith = adb
        }
    }

    /** Validates and saves a replacement executable selected from the ADB screen. */
    suspend fun locate(): Boolean = executable.locate()

    /** Opens only a ready USB transport and resolves the phone's primary shared-storage directory. */
    override suspend fun connect(device: UsbDevice): List<UsbItem> {
        session = null
        val adb = discoveredWith ?: throw UsbSessionLost("Refresh to find the connected USB phone.")
        if (adbUsbDevices(runner, adb).none { it.id == device.id && it.state == UsbDeviceState.READY }) {
            throw UsbSessionLost("This phone is no longer ready. Unlock it and refresh the USB connection.")
        }
        val candidate = Session(adb, device.id, "")
        val root = checked(candidate, command(candidate, AdbFileCommands.ROOT)).output.decodeToString().trimEnd('\n', '\r')
        check(root.matches(Regex("/storage/emulated/[0-9]+"))) {
            "The phone's primary shared storage is unavailable. Unlock the phone and refresh."
        }
        session = candidate.copy(root = root)
        return listOf(UsbItem(root, "Internal storage", true))
    }

    /** Releases app session state while leaving the shared ADB server running. */
    override suspend fun disconnect() {
        session = null
    }

    /** Lists exact filenames without interpreting whitespace, quotes, or line breaks. */
    override suspend fun children(folder: UsbItem): List<UsbItem> {
        val connection = requireSession()
        val result = checked(connection, command(connection, AdbFileCommands.LIST, parent(connection, folder.id)))
        return parseAdbEntries(folder.id, result.output)
    }

    /** Creates a new phone folder and reopens conflict review when the name already exists. */
    override suspend fun createFolder(folder: UsbItem, name: String): UsbItem {
        val connection = requireSession()
        val directory = parent(connection, folder.id)
        require(isValidUsbName(name))
        checked(connection, command(connection, AdbFileCommands.MKDIR, directory, name))
        return UsbItem("$directory/$name", name, true)
    }

    /** Streams a file to an exclusively created destination and cleans up known incomplete output. */
    override suspend fun upload(path: Path, folder: UsbItem, name: String, progress: (Long, Long?) -> Unit) {
        val connection = requireSession()
        val directory = parent(connection, folder.id)
        require(isValidUsbName(name))
        val total = withContext(Dispatchers.IO) { Files.size(path) }
        val identity = AtomicReference<String>()
        try {
            val result = command(connection, AdbFileCommands.UPLOAD, directory, name, total.toString(),
                input = { target ->
                    Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS).use { source ->
                        transferBytes(source, target, total, progress)
                    }
                },
                output = { stream ->
                    val acknowledgment = stream.bufferedReader(Charsets.UTF_8).use { it.readLine() }
                    acknowledgment?.removePrefix("OPEN ")?.takeIf { it.matches(Regex("[0-9]+:[0-9]+")) }
                        ?.let(identity::set)
                })
            checked(connection, result)
            check(identity.get() != null) { "The phone did not confirm creating the file." }
        } catch (conflict: UsbDestinationChanged) {
            throw conflict
        } catch (error: Exception) {
            val token = identity.get()
            val wasLost = error is UsbSessionLost
            val cancelled = error is CancellationException
            val removed = token != null && withContext(NonCancellable) {
                withTimeoutOrNull(5_000) {
                    try {
                        command(connection, AdbFileCommands.CLEANUP, directory, name, token).code == 0
                    } catch (_: IOException) {
                        false
                    }
                } == true
            }
            val uncertain = !removed && (token != null || cancelled || wasLost || error is IOException)
            if (!uncertain) throw error
            val detail = "A partial copy may remain on Android at $directory/$name."
            if (cancelled) throw UsbCopyCancelled(detail)
            if (wasLost) throw UsbSessionLost("${error.message} $detail")
            throw IOException("${error.message ?: "Could not copy the file."} $detail", error)
        }
    }

    /** Streams exact file bytes into the Mac caller's temporary file. */
    override suspend fun download(item: UsbItem, path: Path, progress: (Long, Long?) -> Unit) {
        val connection = requireSession()
        val directory = parent(connection, item.id.substringBeforeLast('/'))
        val name = item.id.substringAfterLast('/')
        require(isValidUsbName(name))
        val result = command(connection, AdbFileCommands.DOWNLOAD, directory, name, output = { stream ->
            Files.newOutputStream(path, LinkOption.NOFOLLOW_LINKS, StandardOpenOption.WRITE).use { target ->
                transferBytes(stream, target, item.bytes, progress)
            }
        })
        checked(connection, result)
    }

    /** Runs a fixed remote command against the selected transport ID. */
    private suspend fun command(
        current: Session,
        script: String,
        vararg args: String,
        input: (suspend (OutputStream) -> Unit)? = null,
        output: (suspend (InputStream) -> Unit)? = null
    ): AdbResult {
        val command = if (args.isEmpty()) script else AdbFileCommands.shell(script, current.root, *args)
        val flags = if (input == null) listOf("-T", "-n") else listOf("-T", "-e", "none")
        return runner.run(current.adb, listOf("-t", current.id, "shell") + flags + command,
            input = input ?: {}, output = output)
    }

    /** Classifies a remote collision or loss separately so the shared browser can recover. */
    private suspend fun checked(current: Session, result: AdbResult): AdbResult {
        if (result.code == 0) return result
        if (result.code == AdbFileCommands.CONFLICT) throw UsbDestinationChanged()
        val attached = try {
            adbUsbDevices(runner, current.adb).any { it.id == current.id && it.state == UsbDeviceState.READY }
        } catch (_: IOException) {
            false
        } catch (_: AdbSetupRequired) {
            false
        }
        if (!attached) {
            session = null
            throw UsbSessionLost("The ADB phone disconnected or went offline. Reconnect it and refresh.")
        }
        throw IOException("Could not access the selected Android file or folder. Check that shared storage is available.")
    }

    /** Rejects operations after the current phone has been released. */
    private fun requireSession(): Session =
        session ?: throw UsbSessionLost("Refresh to reconnect to the USB phone.")

    /** Ensures the Android shell only receives canonical descendants of the connected storage root. */
    private fun parent(connection: Session, path: String): String {
        require(path == connection.root || (path.startsWith("${connection.root}/") &&
            path.removePrefix("${connection.root}/").split('/').all(::isValidUsbName)))
        return path
    }
}

/** Decodes NUL-delimited directory records, preserving filename whitespace exactly. */
internal fun parseAdbEntries(parent: String, bytes: ByteArray): List<UsbItem> {
    if (bytes.isEmpty()) return emptyList()
    val fields = bytes.decodeToString(throwOnInvalidSequence = true).split('\u0000')
    check(fields.last().isEmpty() && fields.size % 3 == 1) { "ADB returned an incomplete folder listing." }
    return fields.dropLast(1).chunked(3).mapNotNull { (kind, size, name) ->
        check(kind == "d" || kind == "f") { "ADB returned an invalid folder listing." }
        if (!isValidUsbName(name)) null else UsbItem("$parent/$name", name, kind == "d", size.toLongOrNull())
    }
}

/** Copies binary data in bounded chunks and throttles progress updates. */
private suspend fun transferBytes(
    source: InputStream, destination: OutputStream, total: Long?, progress: (Long, Long?) -> Unit
) {
    val buffer = ByteArray(64 * 1024)
    var bytes = 0L
    var lastUpdate = System.nanoTime()
    while (true) {
        currentCoroutineContext().ensureActive()
        val count = source.read(buffer)
        if (count < 0) break
        destination.write(buffer, 0, count)
        bytes += count
        val now = System.nanoTime()
        if (now - lastUpdate >= 100_000_000) {
            progress(bytes, total)
            lastUpdate = now
        }
    }
    progress(bytes, total)
}
