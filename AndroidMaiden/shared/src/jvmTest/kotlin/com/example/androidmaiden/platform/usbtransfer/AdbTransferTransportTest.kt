package com.example.androidmaiden.platform.usbtransfer

import androidx.datastore.preferences.core.*
import com.example.androidmaiden.domain.usbtransfer.*
import java.io.*
import java.nio.file.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlin.io.path.*
import kotlin.test.*

class AdbTransferTransportTest {
    /** The typed tracker excludes non-USB devices even when their serial resembles a phone. */
    @Test
    fun trackerUsesTransportTypeAndReportsUsbStates() {
        val devices = parseAdbUsbDevices(snapshot)
        assertEquals(listOf("11", "12", "13", "14"), devices.map { it.id })
        assertEquals(listOf(UsbDeviceState.READY, UsbDeviceState.AUTHORIZE, UsbDeviceState.OFFLINE,
            UsbDeviceState.UNAVAILABLE), devices.map { it.state })
    }

    /** A manually verified executable takes precedence after a DataStore restart. */
    @Test
    fun executableResolutionAndPersistence() = runTest {
        val directory = createTempDirectory("adb-executable")
        val savedScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val restartedScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val preferences = directory.resolve("settings.preferences_pb").toFile()
        val home = directory.resolve("home")
        val selected = executableFile(directory.resolve("selected/adb"))
        val sdk = directory.resolve("sdk")
        val environmentAdb = executableFile(sdk.resolve("platform-tools/adb"))
        val homeAdb = executableFile(home.resolve("Library/Android/sdk/platform-tools/adb"))
        val runner = FakeRunner()
        try {
            val env = mapOf("ANDROID_HOME" to sdk.toString())
            val store = PreferenceDataStoreFactory.create(scope = savedScope) { preferences }
            val resolver = AdbExecutable(store, runner, env, home, directory)
            assertEquals(environmentAdb.toRealPath(), resolver.resolve())
            resolver.save(selected)
            savedScope.coroutineContext.job.cancelAndJoin()
            val restarted = PreferenceDataStoreFactory.create(scope = restartedScope) { preferences }
            val persisted = AdbExecutable(restarted, runner, env, home, directory)
            assertEquals(selected.toRealPath(), persisted.resolve())
            selected.deleteExisting()
            environmentAdb.deleteExisting()
            assertEquals(homeAdb.toRealPath(), persisted.resolve())
            homeAdb.deleteExisting()
            assertTrue(assertFailsWith<AdbSetupRequired> { persisted.resolve() }.missingExecutable)
        } finally {
            savedScope.cancel()
            restartedScope.coroutineContext.job.cancelAndJoin()
            directory.toFile().deleteRecursively()
        }
    }

    /** Android path arguments remain data and binary copies retain their exact contents. */
    @Test
    fun listsAndCopiesUnusualNamesBothWays() = withPhone { transport, root, runner, temporary ->
        val name = "猫 ' \$(echo sample)\n.txt"
        runner.listing = "d\u0000\u0000empty\u0000f\u00004\u0000$name\u0000"
        val items = transport.children(root)
        assertTrue(items.first().isFolder)
        assertEquals(name, items.last().name)
        assertEquals(4L, items.last().bytes)
        assertEquals("Empty folder", transport.createFolder(root, "Empty folder").name)
        val local = temporary.resolve("source").apply { writeBytes(binary) }
        var progress = 0L
        transport.upload(local, root, name) { count, _ -> progress = count }
        assertEquals(4L, progress)
        assertContentEquals(binary, runner.received)
        assertTrue(runner.commands.any {
            it.last() == AdbFileCommands.shell(AdbFileCommands.UPLOAD, root.id, root.id, name, "4")
        })
        val stage = temporary.resolve("stage").apply { createFile() }
        transport.download(items.last(), stage) { _, _ -> }
        assertContentEquals(binary, stage.readBytes())
        assertTrue(runner.commands.filter { it.firstOrNull() == "-t" }.all { it[1] == "11" })
    }

    /** A conflict is returned to the batch without deleting the other writer's file. */
    @Test
    fun lateConflictLeavesDestinationUntouched() = withPhone { transport, root, runner, temporary ->
        val source = temporary.resolve("source").apply { writeBytes(binary) }
        runner.uploadCode = AdbFileCommands.CONFLICT
        assertFailsWith<UsbDestinationChanged> { transport.upload(source, root, "same", { _, _ -> }) }
        assertFalse(runner.cleaned)
        runner.uploadCode = 0
        transport.upload(source, root, "same (2)") { _, _ -> }
        assertContentEquals(binary, runner.received)
    }

    /** Cancellation cleans up the acknowledged file, then the session permits a new copy. */
    @Test
    fun cancellationCleansUpAndAllowsRetry() = withPhone { transport, root, runner, temporary ->
        val source = temporary.resolve("source").apply { writeBytes(binary) }
        runner.blockUpload = true
        coroutineScope {
            val task = launch { transport.upload(source, root, "first") { _, _ -> } }
            runner.started.await()
            task.cancelAndJoin()
        }
        assertTrue(runner.cleaned)
        runner.blockUpload = false
        transport.upload(source, root, "retry") { _, _ -> }
        assertContentEquals(binary, runner.received)
    }

    /** A lost connection preserves the path of an incomplete file that could not be removed. */
    @Test
    fun disconnectReportsPartialAndAllowsReconnect() = withPhone { transport, root, runner, temporary ->
        val source = temporary.resolve("source").apply { writeBytes(binary) }
        runner.uploadCode = 1
        runner.unplugOnUpload = true
        check(assertFailsWith<UsbSessionLost> {
            transport.upload(source, root, "unfinished") { _, _ -> }
        }.message.orEmpty().contains("${root.id}/unfinished"))
        runner.connected = true
        runner.unplugOnUpload = false
        runner.uploadCode = 0
        transport.connect(transport.devices().first())
        transport.upload(source, root, "retry") { _, _ -> }
        assertContentEquals(binary, runner.received)
    }

    /** Builds a ready fake USB session with isolated preferences and temporary files. */
    private fun withPhone(test: suspend (AdbTransferTransport, UsbItem, FakeRunner, Path) -> Unit) = runTest {
        val directory = createTempDirectory("adb-transfer")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            executableFile(directory.resolve("Library/Android/sdk/platform-tools/adb"))
            val store = PreferenceDataStoreFactory.create(scope = scope) { directory.resolve("settings.preferences_pb").toFile() }
            val runner = FakeRunner()
            val transport = AdbTransferTransport(AdbExecutable(store, runner, emptyMap(), directory, directory), runner)
            val root = transport.connect(transport.devices().first()).single()
            test(transport, root, runner, directory)
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
            directory.toFile().deleteRecursively()
        }
    }

    /** Creates an executable fixture for discovery tests without launching it. */
    private fun executableFile(file: Path): Path {
        file.parent.createDirectories()
        file.writeText("test executable")
        check(file.toFile().setExecutable(true))
        return file
    }

    private class FakeRunner : AdbCommandRunner {
        var connected = true
        var unplugOnUpload = false
        var blockUpload = false
        var uploadCode = 0
        var listing = ""
        var received = byteArrayOf()
        var cleaned = false
        val started = CompletableDeferred<Unit>()
        val commands = mutableListOf<List<String>>()

        /** Simulates the ADB tracker and streams, with independent cleanup and device-loss outcomes. */
        override suspend fun run(executable: Path, arguments: List<String>, firstFrame: Boolean,
            input: suspend (OutputStream) -> Unit, output: (suspend (InputStream) -> Unit)?): AdbResult {
            commands += arguments
            val script = arguments.last()
            return when {
                arguments == listOf("version") -> ok("Android Debug Bridge version 1.0.41")
                firstFrame -> ok(if (connected) snapshot else "")
                script == AdbFileCommands.ROOT -> ok("/storage/emulated/0\n")
                script.startsWith(AdbFileCommands.shell(AdbFileCommands.LIST)) -> ok(listing)
                script.startsWith(AdbFileCommands.shell(AdbFileCommands.MKDIR)) -> ok()
                script.startsWith(AdbFileCommands.shell(AdbFileCommands.DOWNLOAD)) -> {
                    output?.invoke(binary.inputStream())
                    ok()
                }
                script.startsWith(AdbFileCommands.shell(AdbFileCommands.UPLOAD)) -> {
                    if (uploadCode != AdbFileCommands.CONFLICT) {
                        output?.invoke("OPEN 5:100\n".byteInputStream())
                        started.complete(Unit)
                        if (blockUpload) awaitCancellation()
                        val content = ByteArrayOutputStream()
                        input(content)
                        received = content.toByteArray()
                    }
                    if (unplugOnUpload) connected = false
                    AdbResult(uploadCode, "", byteArrayOf())
                }
                script.startsWith(AdbFileCommands.shell(AdbFileCommands.CLEANUP)) -> {
                    cleaned = connected
                    AdbResult(if (connected) 0 else 1, "", byteArrayOf())
                }
                else -> error("Unknown command")
            }
        }

        /** Encodes a normal textual command result. */
        private fun ok(stdout: String = "") = AdbResult(0, "", stdout.encodeToByteArray())
    }

    private companion object {
        val binary = byteArrayOf(0, 10, -1, 42)
        val snapshot = """
            device {
              connection_type: USB
              state: DEVICE
              model: "Test_Phone"
              transport_id: 11
            }
            device {
              connection_type: USB
              state: UNAUTHORIZED
              transport_id: 12
            }
            device {
              connection_type: USB
              state: OFFLINE
              transport_id: 13
            }
            device {
              connection_type: USB
              state: RECOVERY
              transport_id: 14
            }
            device {
              connection_type: SOCKET
              state: DEVICE
              transport_id: 15
            }
        """.trimIndent()
    }
}
