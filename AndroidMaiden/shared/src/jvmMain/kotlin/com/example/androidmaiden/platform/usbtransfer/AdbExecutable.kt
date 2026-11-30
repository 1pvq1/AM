package com.example.androidmaiden.platform.usbtransfer

import androidx.datastore.core.*
import androidx.datastore.preferences.core.*
import com.example.androidmaiden.domain.usbtransfer.*
import java.nio.file.*
import javax.swing.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.swing.*

/** Stores only explicitly selected ADB paths and resolves installed Platform-Tools at runtime. */
internal class AdbExecutable(
    private val settings: DataStore<Preferences>,
    private val runner: AdbCommandRunner,
    private val environment: Map<String, String> = System.getenv(),
    private val home: Path = Path.of(System.getProperty("user.home")),
    private val homebrew: Path = Path.of("/opt/homebrew")
) {
    private val key = stringPreferencesKey("usb_transfer_adb_executable")

    /** Finds the first working executable in the documented order. */
    suspend fun resolve(): Path = withContext(Dispatchers.IO) {
        val saved = settings.data.first()[key]
        val candidates = buildList {
            saved?.let { runCatching { Path.of(it) }.getOrNull()?.takeIf(Path::isAbsolute)?.let(::add) }
            listOf("ANDROID_HOME", "ANDROID_SDK_ROOT").mapNotNull(environment::get)
                .filter(String::isNotBlank).forEach { add(Path.of(it, "platform-tools", "adb")) }
            add(home.resolve("Library/Android/sdk/platform-tools/adb"))
            add(homebrew.resolve("bin/adb"))
            environment["PATH"].orEmpty().split(java.io.File.pathSeparator).filter(String::isNotBlank)
                .map { Path.of(it, "adb") }.filter(Path::isAbsolute).forEach(::add)
        }
        var found = false
        for (candidate in candidates.distinct()) {
            if (!Files.isRegularFile(candidate) || !Files.isExecutable(candidate)) continue
            found = true
            if (isAdb(candidate)) return@withContext candidate.toRealPath()
        }
        throw AdbSetupRequired(!found, if (found) "ADB is incompatible. Update Android Platform-Tools or locate another ADB."
            else "ADB was not found. Install Android Platform-Tools or locate an existing ADB executable.")
    }

    /** Opens the picker and saves the selected executable only after it returns a USB tracker snapshot. */
    suspend fun locate(): Boolean {
        val selection = withContext(Dispatchers.Swing) {
            val picker = JFileChooser().apply { dialogTitle = "Locate Android Platform-Tools adb" }
            if (picker.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) picker.selectedFile else null
        } ?: return false
        save(selection.toPath())
        return true
    }

    /** Validates and persists a manually selected executable across launches. */
    suspend fun save(candidate: Path) = withContext(Dispatchers.IO) {
        if (!candidate.isAbsolute || !Files.isRegularFile(candidate) || !Files.isExecutable(candidate) || !isAdb(candidate)) {
            throw AdbSetupRequired(false, "Choose an executable adb file from Android Platform-Tools.")
        }
        val path = candidate.toRealPath()
        adbUsbDevices(runner, path)
        settings.edit { it[key] = path.toString() }
        Unit
    }

    /** Checks the executable identity without starting device discovery. */
    private suspend fun isAdb(candidate: Path): Boolean = try {
        val version = runner.run(candidate, listOf("version"))
        version.code == 0 && version.output.decodeToString().startsWith("Android Debug Bridge version ")
    } catch (_: java.io.IOException) {
        false
    }
}

/** Requests USB device metadata without inferring transport type from serial numbers. */
internal suspend fun adbUsbDevices(runner: AdbCommandRunner, path: Path): List<UsbDevice> {
    val snapshot = try {
        runner.run(path, listOf("track-devices", "--proto-text"), firstFrame = true)
    } catch (error: java.io.IOException) {
        if (error !is java.io.EOFException) throw error
        throw AdbSetupRequired(false, "ADB cannot read the USB device list. Update Android Platform-Tools and refresh.")
    }
    if (snapshot.code != 0) {
        throw AdbSetupRequired(false, "ADB cannot read the USB device list. Update Android Platform-Tools and refresh.")
    }
    return parseAdbUsbDevices(snapshot.output.decodeToString())
}

/** Parses the fixed protobuf text fields emitted by the ADB device tracker. */
internal fun parseAdbUsbDevices(snapshot: String): List<UsbDevice> {
    val devices = mutableListOf<UsbDevice>()
    val fields = mutableMapOf<String, String>()
    for (line in snapshot.lineSequence().map(String::trim)) {
        when (line) {
            "device {" -> fields.clear()
            "}" -> {
                val id = fields["transport_id"]?.toLongOrNull()?.takeIf { it > 0 } ?: continue
                if (fields["connection_type"] != "USB") continue
                val state = when (fields["state"]) {
                    "DEVICE" -> UsbDeviceState.READY
                    "UNAUTHORIZED", "AUTHORIZING" -> UsbDeviceState.AUTHORIZE
                    "OFFLINE", "CONNECTING", "DETACHED" -> UsbDeviceState.OFFLINE
                    else -> UsbDeviceState.UNAVAILABLE
                }
                val model = fields["model"]?.removeSurrounding("\"")?.replace('_', ' ')?.takeIf(String::isNotBlank)
                devices += UsbDevice(id.toString(), "${model ?: "Android phone"} · $id", state)
            }
            else -> {
                val field = line.substringBefore(':')
                if (field in setOf("transport_id", "connection_type", "state", "model")) {
                    fields[field] = line.substringAfter(':').trim()
                }
            }
        }
    }
    return devices
}
