package com.example.androidmaiden.platform.files

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants.*
import android.system.StructStat
import com.example.androidmaiden.domain.model.FileItem
import com.example.androidmaiden.domain.service.*
import java.io.File
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class AndroidFileStorage(
    private val context: Context,
    private val provider: FileProvider
) : FileStorage, CleanupStorage {
    private val recoveryDirectory get() = File(context.noBackupFilesDir, "file-operation-backups")
    private val primaryRoot = Environment.getExternalStorageDirectory().absolutePath
    private val storageManager get() = context.getSystemService(StorageManager::class.java)

    override suspend fun volumes() = withContext(Dispatchers.IO) { mountedVolumes() }

    private fun mountedVolumes() = provider.getStorageLocations().filter {
        it.path == primaryRoot || (it.isExternalRemovable && File(it.path).isDirectory)
    }

    private fun broadReadAccess(): Boolean = if (Build.VERSION.SDK_INT >= 30) {
        Environment.isExternalStorageManager()
    } else {
        Build.VERSION.SDK_INT <= 28 && context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }

    private fun broadWriteAccess(): Boolean = if (Build.VERSION.SDK_INT >= 30) {
        Environment.isExternalStorageManager()
    } else {
        Build.VERSION.SDK_INT <= 28 && context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }

    override suspend fun capability(path: String): StorageCapability = withContext(Dispatchers.IO) {
        try {
            if (isProtectedPath(path)) {
                return@withContext StorageCapability(FileAccess.Restricted, FileAccess.Restricted, DirectoryIssue.ProtectedPath)
            }
            val file = File(path)
            val state = Environment.getExternalStorageState(file)
            when {
                state != Environment.MEDIA_MOUNTED && state != Environment.MEDIA_MOUNTED_READ_ONLY ->
                    StorageCapability(FileAccess.Unavailable, FileAccess.Unavailable, DirectoryIssue.VolumeUnavailable)
                file.canonicalPath != path ->
                    StorageCapability(FileAccess.Restricted, FileAccess.Restricted, DirectoryIssue.ProtectedPath)
                !broadReadAccess() ->
                    StorageCapability(FileAccess.Restricted, FileAccess.Restricted, DirectoryIssue.PermissionRequired)
                state == Environment.MEDIA_MOUNTED_READ_ONLY ->
                    StorageCapability(FileAccess.Ready, FileAccess.Restricted, DirectoryIssue.ReadOnlyMount)
                !broadWriteAccess() ->
                    StorageCapability(FileAccess.Ready, FileAccess.Restricted, DirectoryIssue.PermissionRequired)
                else -> StorageCapability(FileAccess.Ready, FileAccess.Ready)
            }
        } catch (_: SecurityException) {
            StorageCapability(FileAccess.Restricted, FileAccess.Restricted, DirectoryIssue.PermissionRequired)
        } catch (_: java.io.IOException) {
            StorageCapability(FileAccess.Error, FileAccess.Error, DirectoryIssue.IoFailure)
        }
    }

    override suspend fun list(path: String): DirectoryListing = withContext(Dispatchers.IO) {
        try {
            if (isProtectedPath(path)) {
                return@withContext DirectoryListing(FileAccess.Restricted, issue = DirectoryIssue.ProtectedPath)
            }
            if (path.startsWith("/storage/") && path != primaryRoot &&
                !path.startsWith("$primaryRoot/") && mountedVolumes().none { path == it.path || path.startsWith(it.path + "/") }) {
                return@withContext DirectoryListing(FileAccess.Unavailable, issue = DirectoryIssue.VolumeUnavailable)
            }
            val root = resolve(path)
            val info = stat(root) ?: return@withContext DirectoryListing(
                if (broadReadAccess()) FileAccess.Missing else FileAccess.Restricted
            )
            if (!S_ISDIR(info.st_mode)) return@withContext DirectoryListing(FileAccess.Error)
            val children = root.listFiles() ?: return@withContext DirectoryListing(
                if (!root.canRead() || !broadReadAccess()) FileAccess.Restricted else FileAccess.Error
            )
            val scopedAndroidDirectory = Build.VERSION.SDK_INT >= 30 && root.name == "Android" &&
                (root.parent == primaryRoot || root.parentFile?.parent == "/storage")
            var access = if (broadReadAccess() && !scopedAndroidDirectory) FileAccess.Ready else FileAccess.Partial
            val entries = children.mapNotNull { child ->
                currentCoroutineContext().ensureActive()
                try {
                    val childInfo = stat(child)
                    if (childInfo == null) {
                        access = FileAccess.Partial
                        null
                    } else if (S_ISREG(childInfo.st_mode) || S_ISDIR(childInfo.st_mode)) {
                        describe(child, childInfo).file
                    } else {
                        null
                    }
                } catch (_: ErrnoException) {
                    access = FileAccess.Partial
                    null
                }
            }
            DirectoryListing(access, entries, children.size,
                if (access == FileAccess.Partial) DirectoryIssue.IncompleteListing else null)
        } catch (error: FileStorageException) {
            DirectoryListing(error.reason)
        } catch (error: ErrnoException) {
            DirectoryListing(error.toAccess())
        } catch (_: SecurityException) {
            DirectoryListing(FileAccess.Restricted, issue = DirectoryIssue.PermissionRequired)
        } catch (_: java.io.IOException) {
            DirectoryListing(FileAccess.Error, issue = DirectoryIssue.IoFailure)
        }
    }

    override suspend fun identify(path: String): FileIdentity? = withContext(Dispatchers.IO) {
        guarded {
            val access = capability(path)
            if (access.read != FileAccess.Ready) throw FileStorageException(access.read, access.issue?.name)
            val file = resolve(path)
            stat(file)?.let { describe(file, it) }
        }
    }

    override suspend fun backup(path: String, expected: String, key: String): String = withContext(Dispatchers.IO) {
        guarded {
            val source = resolve(path)
            requireIdentity(source, expected)
            val folder = recoveryDirectory
            if (!folder.isDirectory && !folder.mkdirs()) throw FileStorageException(FileAccess.Error)
            val saved = copyVerified(source, expected, recoveryFile(key))
            saved.stamp
        }
    }

    override suspend fun backupIdentity(key: String): String? = withContext(Dispatchers.IO) {
        guarded {
            val file = recoveryFile(key)
            stat(file)?.let { describe(file, it).stamp }
        }
    }

    override suspend fun copy(source: String, expected: String, destination: String): FileIdentity =
        withContext(Dispatchers.IO) {
            guarded { copyVerified(resolve(source), expected, resolve(destination, writing = true)) }
        }

    override suspend fun restore(key: String, expected: String, destination: String): FileIdentity =
        withContext(Dispatchers.IO) {
            guarded { copyVerified(recoveryFile(key), expected, resolve(destination, writing = true)) }
        }

    override suspend fun remove(path: String, expected: String) = withContext(Dispatchers.IO) {
        guarded {
            val file = resolve(path, writing = true)
            requireIdentity(file, expected)
            Os.remove(file.absolutePath)
        }
    }

    override suspend fun discardBackup(key: String) = withContext(Dispatchers.IO) {
        guarded {
            val file = recoveryFile(key)
            if (stat(file) != null) Os.remove(file.absolutePath)
        }
    }

    override suspend fun roots() = volumes().map { it.path }

    override suspend fun volumeAt(path: String) = withContext(Dispatchers.IO) {
        guarded { requireVolume(cleanupPath(path)) }
    }

    override suspend fun inspect(path: String): CleanupFile? = withContext(Dispatchers.IO) {
        guarded {
            val file = cleanupPath(path)
            val volume = requireVolume(file)
            val info = stat(file) ?: return@guarded null
            val identity = describe(file, info)
            val app = appContext(file, readArchive = false)
            val volumeRoot = sharedVolumeRoot(file)
            val relative = volumeRoot?.let { file.absolutePath.removePrefix(it).trimStart('/') }.orEmpty()
            val managed = identity.file.isDirectory && (
                relative.isEmpty() || relative.lowercase() in sharedFolders ||
                    relative.lowercase() == "android" || relative.lowercase() == "android/media" ||
                    (app != null && (relative.split('/').size == 3 || file.name.lowercase() in sharedFolders))
                )
            CleanupFile(identity, volume, app, ownedCache(file), managed)
        }
    }

    override suspend fun contextFor(path: String): FileAppContext? = withContext(Dispatchers.IO) {
        guarded { appContext(cleanupPath(path), readArchive = true) }
    }

    override suspend fun cacheFiles(olderThan: Long): List<String> = withContext(Dispatchers.IO) {
        val paths = mutableListOf<String>()
        val pending = ArrayDeque(context.externalCacheDirs.filterNotNull().filter { it.isDirectory })
        while (pending.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val directory = pending.removeLast()
            val children = runCatching { directory.listFiles() }.getOrNull() ?: continue
            for (child in children) {
                val info = runCatching { stat(child) }.getOrNull() ?: continue
                if (S_ISDIR(info.st_mode)) pending.add(child)
                else if (S_ISREG(info.st_mode) && info.st_mtime * 1000 < olderThan) paths.add(child.absolutePath)
            }
        }
        paths
    }

    override suspend fun emptyDirectory(path: String, expected: String): Boolean = withContext(Dispatchers.IO) {
        guarded {
            val file = cleanupPath(path)
            val before = stat(file) ?: return@guarded false
            val members = file.list() ?: return@guarded false
            S_ISDIR(before.st_mode) && stamp(before) == expected && members.isEmpty() &&
                stat(file)?.let(::stamp) == expected
        }
    }

    override suspend fun digest(path: String, expected: String): String = withContext(Dispatchers.IO) {
        guarded { digestFile(cleanupPath(path), expected) }
    }

    override suspend fun stageInBin(source: CleanupFile, id: String): RecyclePayload = withContext(Dispatchers.IO) {
        guarded {
            val file = cleanupPath(source.identity.file.path, writing = true)
            checkVolume(file, source.volume)
            val item = binItem(source.volume, id, createRoot = true)
            if (!item.mkdir()) throw FileStorageException(FileAccess.Error, "A recovery entry already exists")
            val payload = File(item, "payload")
            if (source.identity.file.isDirectory) {
                val info = stat(file) ?: throw FileStorageException(FileAccess.Missing)
                if (stamp(info) != source.identity.stamp || file.list()?.isEmpty() != true || !payload.mkdir()) {
                    throw FileStorageException(FileAccess.Error, "Directory changed")
                }
            } else {
                copyVerified(file, source.identity.stamp, payload)
            }
            requireNotNull(readPayload(payload))
        }
    }

    override suspend fun binPayload(volume: String, id: String): RecyclePayload? = withContext(Dispatchers.IO) {
        guarded { readPayload(File(binItem(volume, id), "payload")) }
    }

    override suspend fun removeOriginal(source: CleanupFile) = withContext(Dispatchers.IO) {
        guarded {
            val file = cleanupPath(source.identity.file.path, writing = true)
            checkVolume(file, source.volume)
            val current = stat(file) ?: throw FileStorageException(FileAccess.Missing)
            if (stamp(current) != source.identity.stamp) throw FileStorageException(FileAccess.Error, "Source changed")
            Os.remove(file.absolutePath)
        }
    }

    override suspend fun restoreFromBin(volume: String, id: String, path: String, expected: RecyclePayload): FileIdentity =
        withContext(Dispatchers.IO) {
            guarded {
                val destination = cleanupPath(path, writing = true)
                checkVolume(destination, volume)
                if (stat(destination) != null) throw FileStorageException(FileAccess.Error, "Original path is occupied")
                val payload = File(binItem(volume, id), "payload")
                val before = stat(payload) ?: throw FileStorageException(FileAccess.Missing)
                if (readPayload(payload) != expected || stat(payload)?.let(::stamp) != stamp(before)) {
                    throw FileStorageException(FileAccess.Error, "Recycle Bin payload changed")
                }
                if (expected.directory) {
                    if (!destination.mkdir()) throw FileStorageException(FileAccess.Error, "Could not recreate the folder")
                    describe(destination, requireNotNull(stat(destination)))
                } else {
                    copyVerified(payload, stamp(before), destination)
                }
            }
        }

    override suspend fun purgeBin(volume: String, id: String, expected: RecyclePayload) = withContext(Dispatchers.IO) {
        guarded {
            val item = binItem(volume, id)
            val payload = File(item, "payload")
            val before = stat(payload) ?: throw FileStorageException(FileAccess.Missing)
            if (readPayload(payload) != expected || stat(payload)?.let(::stamp) != stamp(before)) {
                throw FileStorageException(FileAccess.Error, "Recycle Bin payload changed")
            }
            Os.remove(payload.absolutePath)
            item.delete()
            Unit
        }
    }

    private fun binItem(volume: String, id: String, createRoot: Boolean = false): File {
        require(id.matches(Regex("[a-f0-9-]+")))
        val base = context.getExternalFilesDirs(null).filterNotNull().firstOrNull {
            volumeKey(it) == volume && Environment.getExternalStorageState(it) == Environment.MEDIA_MOUNTED
        } ?: throw FileStorageException(FileAccess.Unavailable, "Reconnect the original storage volume")
        val bin = File(base, "file-management-recycle")
        val item = File(bin, id)
        if (item.canonicalPath != item.absolutePath || File(item, "payload").canonicalPath != File(item, "payload").absolutePath) {
            throw FileStorageException(FileAccess.Restricted)
        }
        if (createRoot && !bin.isDirectory && !bin.mkdir()) throw FileStorageException(FileAccess.Error, "Could not open Recycle Bin")
        return item
    }

    private suspend fun readPayload(payload: File): RecyclePayload? {
        val info = stat(payload) ?: return null
        return when {
            S_ISREG(info.st_mode) -> RecyclePayload(digestFile(payload, stamp(info)), info.st_size, directory = false)
            S_ISDIR(info.st_mode) && payload.list()?.isEmpty() == true -> RecyclePayload("", 0, directory = true)
            else -> throw FileStorageException(FileAccess.Error, "Recycle Bin payload changed")
        }
    }

    private suspend fun digestFile(file: File, expected: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        withDescriptor(file, O_RDONLY or O_NOFOLLOW) { descriptor ->
            val info = Os.fstat(descriptor)
            if (!S_ISREG(info.st_mode) || stamp(info) != expected) throw FileStorageException(FileAccess.Error, "File changed")
            FileInputStream(descriptor).use { input ->
                val buffer = ByteArray(128 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val length = input.read(buffer)
                    if (length < 0) break
                    digest.update(buffer, 0, length)
                }
            }
            if (stat(file)?.let(::stamp) != expected) throw FileStorageException(FileAccess.Error, "File changed")
        }
        return digest.digest().toHexString()
    }

    private fun cleanupPath(path: String, writing: Boolean = false): File {
        val file = File(path)
        if (ownedCache(file)) {
            if (file.canonicalPath != path) throw FileStorageException(FileAccess.Restricted)
            return file
        }
        if (isProtectedPath(path)) throw FileStorageException(FileAccess.Restricted)
        val resolved = resolve(path, writing)
        if (!broadReadAccess()) throw FileStorageException(FileAccess.Restricted)
        return resolved
    }

    private fun ownedCache(file: File): Boolean = context.externalCacheDirs.filterNotNull().any {
        file.absolutePath.startsWith(it.absolutePath.trimEnd('/') + "/")
    }

    private fun volumeKey(file: File): String? {
        val volume = storageManager?.getStorageVolume(file) ?: return null
        return if (volume.isPrimary) "primary" else volume.uuid?.lowercase()?.let { "removable:$it" }
    }

    private fun requireVolume(file: File): String =
        volumeKey(file) ?: throw FileStorageException(FileAccess.Unavailable, "Storage volume could not be verified")

    private fun checkVolume(file: File, expected: String) {
        if (requireVolume(file) != expected) throw FileStorageException(FileAccess.Unavailable, "Storage volume changed")
    }

    private fun sharedVolumeRoot(file: File): String? {
        val path = file.absolutePath
        if (path == primaryRoot || path.startsWith("$primaryRoot/")) return primaryRoot
        return mountedVolumes().firstOrNull { path == it.path || path.startsWith(it.path + "/") }?.path
    }

    @Suppress("DEPRECATION")
    private fun appContext(file: File, readArchive: Boolean): FileAppContext? {
        if (ownedCache(file)) return FileAppContext(context.packageName, null, "App-owned cache", installed = true)
        if (readArchive && file.extension.equals("apk", true)) {
            val info = runCatching { context.packageManager.getPackageArchiveInfo(file.absolutePath, 0) }.getOrNull()
            if (info != null) return packageContext(info.packageName, "APK manifest")
        }
        val relative = sharedVolumeRoot(file)?.let { file.absolutePath.removePrefix(it).trimStart('/') }.orEmpty()
        val segments = relative.split('/')
        val packageName = segments.getOrNull(2)?.takeIf { candidate ->
            segments[0].equals("Android", true) && segments[1].equals("media", true) &&
                packageNamePattern.matches(candidate)
        }
        return packageName?.let { packageContext(it, "Android media folder") }
    }

    @Suppress("DEPRECATION")
    private fun packageContext(packageName: String, source: String): FileAppContext {
        val manager = context.packageManager
        val info = runCatching { manager.getApplicationInfo(packageName, 0) }.getOrNull()
        val label = info?.let { runCatching { it.loadLabel(manager).toString() }.getOrNull() }
        return FileAppContext(packageName, label, source, installed = true.takeIf { info != null })
    }

    private fun recoveryFile(key: String): File {
        require(key.matches(Regex("[a-f0-9-]+")))
        return File(recoveryDirectory, key)
    }

    private fun isProtectedPath(path: String): Boolean {
        if (path != primaryRoot && !path.startsWith("$primaryRoot/") && !path.startsWith("/storage/")) return true
        val relative = if (path == primaryRoot || path.startsWith("$primaryRoot/")) {
            path.removePrefix(primaryRoot).trimStart('/')
        } else {
            path.removePrefix("/storage/").substringAfter('/', "")
        }.lowercase()
        return relative == "android/data" || relative.startsWith("android/data/") ||
            relative == "android/obb" || relative.startsWith("android/obb/")
    }

    private fun resolve(path: String, writing: Boolean = false): File {
        val file = File(path)
        val root = if (path == primaryRoot || path.startsWith(primaryRoot.trimEnd('/') + "/")) primaryRoot
        else mountedVolumes().firstOrNull { path == it.path || path.startsWith(it.path.trimEnd('/') + "/") }?.path
            ?: throw FileStorageException(FileAccess.Restricted)
        val relative = path.removePrefix(root).trimStart('/')
        if (!file.isAbsolute || file.canonicalPath != path ||
            relative == "Android/data" || relative.startsWith("Android/data/") ||
            relative == "Android/obb" || relative.startsWith("Android/obb/") ||
            (writing && (!broadWriteAccess() || relative.isEmpty()))
        ) throw FileStorageException(FileAccess.Restricted)
        if (writing && Environment.getExternalStorageState(file) != Environment.MEDIA_MOUNTED) {
            throw FileStorageException(FileAccess.Restricted, "Storage is not writable")
        }
        return file
    }

    private fun stat(file: File): StructStat? = try {
        Os.lstat(file.absolutePath)
    } catch (error: ErrnoException) {
        if (error.errno == ENOENT || error.errno == ENOTDIR) null else throw error
    }

    @OptIn(ExperimentalTime::class)
    private fun describe(file: File, info: StructStat): FileIdentity {
        val directory = S_ISDIR(info.st_mode)
        if (!directory && !S_ISREG(info.st_mode)) throw FileStorageException(FileAccess.Restricted)
        val modified = info.st_mtime * 1000
        return FileIdentity(
            FileItem(file.absolutePath, file.name, directory, modified,
                if (directory) 0 else info.st_size, file.parent.orEmpty(), createdAt = Instant.fromEpochMilliseconds(modified)),
            stamp(info),
            "${info.st_dev}:${info.st_ino}"
        )
    }

    private fun stamp(info: StructStat): String {
        val seconds = "${info.st_dev}:${info.st_ino}:${info.st_size}:${info.st_mtime}:${info.st_ctime}"
        return if (Build.VERSION.SDK_INT >= 27) "$seconds:${info.st_mtim.tv_nsec}:${info.st_ctim.tv_nsec}" else seconds
    }

    private fun requireIdentity(file: File, expected: String): StructStat {
        val info = stat(file) ?: throw FileStorageException(FileAccess.Missing)
        if (!S_ISREG(info.st_mode) || stamp(info) != expected) throw FileStorageException(FileAccess.Error)
        return info
    }

    private suspend fun copyVerified(source: File, expected: String, destination: File): FileIdentity {
        val size = requireIdentity(source, expected).st_size
        val parent = destination.parentFile ?: throw FileStorageException(FileAccess.Missing)
        if (StatFs(parent.absolutePath).availableBytes < size) {
            throw FileStorageException(FileAccess.Error, "Not enough free storage")
        }
        val originalHash = MessageDigest.getInstance("SHA-256")
        val created = withDescriptor(source, O_RDONLY or O_NOFOLLOW) { sourceDescriptor ->
            if (stamp(Os.fstat(sourceDescriptor)) != expected) throw FileStorageException(FileAccess.Error)
            FileInputStream(sourceDescriptor).use { input ->
                withDescriptor(destination, O_WRONLY or O_CREAT or O_EXCL or O_NOFOLLOW, mode = 384) { targetDescriptor ->
                    FileOutputStream(targetDescriptor).use { output ->
                        val bytes = ByteArray(128 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(bytes)
                            if (read < 0) break
                            originalHash.update(bytes, 0, read)
                            output.write(bytes, 0, read)
                        }
                        targetDescriptor.sync()
                    }
                    Os.fstat(targetDescriptor)
                }
            }
        }
        requireIdentity(source, expected)
        val verifiedHash = MessageDigest.getInstance("SHA-256")
        return withDescriptor(destination, O_RDONLY or O_NOFOLLOW) { descriptor ->
            val opened = Os.fstat(descriptor)
            if (opened.st_dev != created.st_dev || opened.st_ino != created.st_ino || opened.st_size != size) {
                throw FileStorageException(FileAccess.Error)
            }
            FileInputStream(descriptor).use { input ->
                val bytes = ByteArray(128 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(bytes)
                    if (read < 0) break
                    verifiedHash.update(bytes, 0, read)
                }
            }
            val info = Os.fstat(descriptor)
            if (stamp(opened) != stamp(info) || !originalHash.digest().contentEquals(verifiedHash.digest()) ||
                stat(destination)?.let(::stamp) != stamp(info)
            ) throw FileStorageException(FileAccess.Error)
            describe(destination, info)
        }
    }

    private inline fun <T> withDescriptor(file: File, flags: Int, mode: Int = 0, action: (FileDescriptor) -> T): T {
        val descriptor = Os.open(file.absolutePath, flags, mode)
        try {
            return action(descriptor)
        } finally {
            Os.close(descriptor)
        }
    }

    private fun ErrnoException.toAccess() = when (errno) {
        EACCES, EPERM, EROFS -> FileAccess.Restricted
        ENOENT, ENOTDIR, ENODEV -> FileAccess.Missing
        else -> FileAccess.Error
    }

    private inline fun <T> guarded(block: () -> T): T = try {
        block()
    } catch (error: ErrnoException) {
        throw FileStorageException(error.toAccess())
    } catch (_: SecurityException) {
        throw FileStorageException(FileAccess.Restricted)
    } catch (_: java.io.IOException) {
        throw FileStorageException(FileAccess.Error)
    }

    private companion object {
        val packageNamePattern = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
        val sharedFolders = setOf("download", "downloads", "documents", "dcim", "pictures", "movies",
            "music", "podcasts", "audiobooks", "ringtones", "alarms", "notifications", "recordings")
    }

}
