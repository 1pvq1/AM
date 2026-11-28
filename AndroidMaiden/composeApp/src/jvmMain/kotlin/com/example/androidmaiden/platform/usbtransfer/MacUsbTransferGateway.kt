package com.example.androidmaiden.platform.usbtransfer

import com.example.androidmaiden.domain.usbtransfer.*
import java.nio.file.*
import java.nio.file.attribute.*
import javax.swing.*
import kotlinx.coroutines.*
import kotlinx.coroutines.swing.*
import kotlinx.serialization.json.*
import kotlin.io.path.*

/** Reports whether the running JVM can use the bundled Apple Silicon USB transport. */
fun supportsMacUsbTransfer(): Boolean =
    System.getProperty("os.name").startsWith("Mac", ignoreCase = true) &&
        System.getProperty("os.arch") in setOf("aarch64", "arm64")

/** Combines Mac filesystem access with the single-session MTP helper. */
internal class MacUsbTransferGateway(private val helper: MtpHelperClient = MtpHelperClient()) : UsbTransferGateway {
    /** Starts at Downloads when it exists and otherwise uses the Mac home directory. */
    override suspend fun localRoot(): UsbItem = withContext(Dispatchers.IO) {
        val home = Path(System.getProperty("user.home"))
        macFolder(home.resolve("Downloads").takeIf { Files.isDirectory(it) } ?: home)
    }

    /** Opens a directory-only picker on the Swing event thread. */
    override suspend fun chooseMacFolder(): UsbItem? = withContext(Dispatchers.Swing) {
        val picker = JFileChooser().apply { fileSelectionMode = JFileChooser.DIRECTORIES_ONLY }
        if (picker.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
            withContext(Dispatchers.IO) { macFolder(picker.selectedFile.toPath()) }
        } else null
    }

    /** Reads the set of current USB MTP phones. */
    override suspend fun devices(): List<UsbDevice> = helper.execute("devices").jsonArray.map {
        val device = it.jsonObject
        UsbDevice(checkNotNull(device.string("id")), checkNotNull(device.string("name")))
    }

    /** Opens the selected device and reads its storage roots. */
    override suspend fun connect(device: UsbDevice): List<UsbItem> =
        entries(helper.execute("open", mapOf("device" to JsonPrimitive(device.id))))

    /** Releases USB resources and ends the helper process. */
    override suspend fun disconnect() = helper.disconnect()

    /** Lists only folders and regular files on the Mac, and uses MTP handles on Android. */
    override suspend fun children(side: UsbSide, folder: UsbItem): List<UsbItem> {
        if (side == UsbSide.ANDROID) return entries(helper.execute("list", remoteFolder(folder)))
        return withContext(Dispatchers.IO) {
            Files.newDirectoryStream(localDirectory(folder)).use { paths ->
                paths.mapNotNull { path ->
                    currentCoroutineContext().ensureActive()
                    val attributes = try {
                        Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
                    } catch (_: NoSuchFileException) {
                        return@mapNotNull null
                    }
                    if (attributes.isDirectory || attributes.isRegularFile) {
                        UsbItem(path.toString(), path.name, attributes.isDirectory,
                            attributes.size().takeIf { attributes.isRegularFile })
                    } else null
                }
            }
        }
    }

    /** Creates a new folder without merging or replacing a destination folder. */
    override suspend fun createFolder(side: UsbSide, destination: UsbItem, name: String): UsbItem {
        require(isValidUsbName(name))
        if (side == UsbSide.ANDROID) {
            return entry(helper.execute("mkdir", remoteFolder(destination) + ("name" to JsonPrimitive(name))))
        }
        return withContext(Dispatchers.IO) {
            try {
                macFolder(Files.createDirectory(localDirectory(destination).resolve(name)))
            } catch (_: FileAlreadyExistsException) {
                throw UsbDestinationChanged()
            }
        }
    }

    /** Uploads directly through MTP or publishes a complete staged download without overwriting. */
    override suspend fun copyFile(
        sourceSide: UsbSide,
        source: UsbItem,
        destination: UsbItem,
        name: String,
        onProgress: (Long, Long?) -> Unit
    ) {
        require(isValidUsbName(name))
        if (sourceSide == UsbSide.MAC) {
            helper.execute("upload", remoteFolder(destination) + mapOf(
                "name" to JsonPrimitive(name), "path" to JsonPrimitive(source.id)
            ), onProgress)
        } else {
            withContext(Dispatchers.IO) {
                val parent = localDirectory(destination)
                val staged = Files.createTempFile(parent, ".androidmaiden-", ".part")
                try {
                    helper.execute("download", mapOf(
                        "object" to JsonPrimitive(source.id.substringAfter(':').toLong()),
                        "path" to JsonPrimitive(staged.toString())
                    ), onProgress)
                    check(source.bytes == null || Files.size(staged) == source.bytes) {
                        "The file size changed during download. Refresh the folder and try again."
                    }
                    currentCoroutineContext().ensureActive()
                    withContext(NonCancellable) {
                        helper.execute("publish", mapOf(
                            "path" to JsonPrimitive(staged.toString()),
                            "destination" to JsonPrimitive(parent.resolve(name).toString())
                        ))
                    }
                } finally {
                    Files.deleteIfExists(staged)
                }
            }
        }
    }

    /** Rejects changed Mac paths rather than following a replacement symbolic link. */
    private fun localDirectory(folder: UsbItem): Path {
        val path = Path(folder.id)
        check(Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS) && path.toRealPath() == path) {
            "The Mac folder moved or is no longer available. Choose it again."
        }
        return path
    }

    /** Uses the real Mac directory so breadcrumbs stay within the chosen location. */
    private fun macFolder(folder: Path): UsbItem {
        val path = folder.toRealPath()
        return UsbItem(path.toString(), path.fileName?.toString() ?: path.toString(), true)
    }

    /** Splits the MTP storage and object handles without deriving them from display names. */
    private fun remoteFolder(folder: UsbItem): Map<String, JsonElement> = mapOf(
        "storage" to JsonPrimitive(folder.id.substringBefore(':').toLong()),
        "parent" to JsonPrimitive(folder.id.substringAfter(':').toLong())
    )

    /** Converts a JSON array of MTP entries to portable browser items. */
    private fun entries(value: JsonElement): List<UsbItem> = value.jsonArray.map(::entry)

    /** Reads filenames and handles separately so duplicate names cannot select the wrong object. */
    private fun entry(value: JsonElement): UsbItem {
        val data = value.jsonObject
        return UsbItem(
            checkNotNull(data.string("id")), checkNotNull(data.string("name")),
            data.getValue("folder").jsonPrimitive.boolean, data["bytes"]?.jsonPrimitive?.longOrNull
        )
    }
}
