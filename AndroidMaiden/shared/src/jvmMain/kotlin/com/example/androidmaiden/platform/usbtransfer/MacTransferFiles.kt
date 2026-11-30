package com.example.androidmaiden.platform.usbtransfer

import com.example.androidmaiden.domain.usbtransfer.*
import java.nio.file.*
import java.nio.file.attribute.*
import javax.swing.*
import kotlinx.coroutines.*
import kotlinx.coroutines.swing.*
import kotlin.io.path.*

/** File operations shared by both Android USB transports. */
internal class MacTransferFiles(private val helper: MtpHelperClient) {
    /** Starts at Downloads when it exists and otherwise uses the Mac home directory. */
    suspend fun localRoot(): UsbItem = withContext(Dispatchers.IO) {
        val home = Path(System.getProperty("user.home"))
        macFolder(home.resolve("Downloads").takeIf { Files.isDirectory(it) } ?: home)
    }

    /** Opens a directory-only picker on the Swing event thread. */
    suspend fun chooseMacFolder(): UsbItem? = withContext(Dispatchers.Swing) {
        val picker = JFileChooser().apply { fileSelectionMode = JFileChooser.DIRECTORIES_ONLY }
        if (picker.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
            withContext(Dispatchers.IO) { macFolder(picker.selectedFile.toPath()) }
        } else null
    }

    /** Lists folders and regular files without following symbolic links. */
    suspend fun children(folder: UsbItem): List<UsbItem> = withContext(Dispatchers.IO) {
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

    /** Creates a new Mac folder without merging into an existing folder. */
    suspend fun createFolder(destination: UsbItem, name: String): UsbItem = withContext(Dispatchers.IO) {
        require(isValidUsbName(name))
        try {
            macFolder(Files.createDirectory(localDirectory(destination).resolve(name)))
        } catch (_: FileAlreadyExistsException) {
            throw UsbDestinationChanged()
        }
    }

    /** Downloads beside the destination and publishes completed files using an exclusive rename. */
    suspend fun download(source: UsbItem, destination: UsbItem, name: String, receive: suspend (Path) -> Unit) {
        require(isValidUsbName(name))
        withContext(Dispatchers.IO) {
            val parent = localDirectory(destination)
            val staged = Files.createTempFile(parent, ".androidmaiden-", ".part")
            try {
                receive(staged)
                check(source.bytes == null || Files.size(staged) == source.bytes) {
                    "The file size changed during download. Refresh the folder and try again."
                }
                currentCoroutineContext().ensureActive()
                withContext(NonCancellable) { helper.publish(staged, localDirectory(destination).resolve(name)) }
            } finally {
                Files.deleteIfExists(staged)
            }
        }
    }

    /** Validates a selected Mac source before either transport opens it. */
    suspend fun sourcePath(item: UsbItem): Path = withContext(Dispatchers.IO) {
        val path = Path(item.id)
        check(Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) && path.toRealPath() == path) {
            "The Mac file moved or is no longer available. Refresh and try again."
        }
        path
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
}
