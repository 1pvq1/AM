package com.example.androidmaiden.platform.litert

import android.content.*
import android.net.*
import android.os.*
import android.provider.*
import androidx.documentfile.provider.*
import com.example.androidmaiden.domain.models.*
import java.io.*
import java.security.*
import kotlinx.coroutines.*

/** Keeps a user-owned SAF tree authoritative when the native engine needs a separate path. */
internal class SharedModelStorage(private val context: Context, private val local: ModelStorage) : ModelFiles by local {
    private val resolver = context.contentResolver
    override val sharedStorage = true

    override fun locationLabel(value: String) = modelLocationLabel(context, value)

    /** Resolves accessible local documents without copying them into app storage. */
    override fun source(value: String): ImportSource {
        val uri = Uri.parse(value)
        if (uri.scheme != "content") return ImportSource(value, 0L, false)
        if (uri.authority == "com.android.externalstorage.documents") {
            val id = DocumentsContract.getDocumentId(uri)
            val base = Environment.getExternalStorageDirectory().canonicalFile
            val path = base.resolve(id.substringAfter(':')).canonicalFile
            if (id.startsWith("primary:") && path.path.startsWith(base.path + "/") &&
                "/.androidmaiden-models/" !in path.path && !path.path.contains("/AndroidMaiden-") &&
                path.isFile && path.canRead()) return ImportSource(path.path, path.length(), false)
        }
        val size = DocumentFile.fromSingleUri(context, uri)?.length() ?: 0L
        check(size > 0 && local.fit().free >= size + (512L shl 20)) {
            "Cannot read document size or insufficient storage for a runtime copy."
        }
        return ImportSource(value, size, true)
    }

    /** Never follow a link outside the private imports directory. */
    override fun removeImport(path: String): Boolean {
        val file = File(path).canonicalFile
        return file.path.startsWith(context.filesDir.resolve("imports").canonicalPath + "/") &&
            file.extension == "litertlm" && file.delete()
    }

    /** Checks the persisted grant on every access, including worker restarts. */
    private fun tree(root: String): DocumentFile {
        val folder = DocumentFile.fromTreeUri(context, Uri.parse(root))
        return checkNotNull(folder?.takeIf { it.isDirectory && it.canRead() }) {
            "Shared folder unavailable. Reconnect it or choose the folder again."
        }
    }

    /** Uses a real accessible path only for the primary local documents provider. */
    override fun resolveRoot(value: String): String {
        val uri = Uri.parse(value)
        try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        } catch (e: SecurityException) {
            throw IllegalStateException("Folder access expired. Choose the download folder again.", e)
        }
        check(tree(value).canWrite()) { "Folder is read-only. Choose a writable shared folder." }
        if (uri.authority == "com.android.externalstorage.documents") {
            val id = DocumentsContract.getTreeDocumentId(uri)
            val base = Environment.getExternalStorageDirectory().canonicalFile
            val path = base.resolve(id.substringAfter(':')).canonicalFile
            if (id.startsWith("primary:") && path.path.startsWith(base.path + "/") &&
                path.isDirectory && path.canRead() && path.canWrite() &&
                runCatching { File.createTempFile("probe", ".part", path).delete() }.getOrDefault(false)) return path.path
        }
        return value
    }

    /** Requires a shared destination for new Android downloads. */
    override fun destination(root: String): DeviceFit {
        if (root.isEmpty()) return local.fit().copy(writable = false)
        if (!root.startsWith("content:")) return local.destination(root)
        val folder = tree(root)
        val fit = local.fit()
        val capacity = runCatching {
            val uri = Uri.parse(root)
            val roots = DocumentsContract.buildRootsUri(checkNotNull(uri.authority))
            val id = DocumentsContract.getTreeDocumentId(uri).substringBefore(':')
            resolver.query(roots, arrayOf(DocumentsContract.Root.COLUMN_ROOT_ID,
                DocumentsContract.Root.COLUMN_AVAILABLE_BYTES), null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) if (cursor.getString(0) == id && !cursor.isNull(1)) return@use cursor.getLong(1)
                null
            }
        }.getOrNull()
        return fit.copy(writable = folder.canWrite() && fit.writable,
            free = minOf(fit.free / 2, capacity?.takeIf { it >= 0 } ?: Long.MAX_VALUE))
    }

    /** Keeps each release separate without assuming a document provider supports rename. */
    private fun directory(job: ModelManifest, create: Boolean): DocumentFile {
        val parent = tree(job.rootId)
        val name = ModelFolder.sharedKey(job)
        return checkNotNull(parent.findFile(name) ?: if (create) parent.createDirectory(name) else null) {
            "Shared version unavailable. Check folder access."
        }
    }

    /** Reads shared bytes back through the provider before exposing them to LiteRT. */
    private suspend fun verify(document: DocumentFile, part: Artifact, output: OutputStream? = null) {
        val hash = MessageDigest.getInstance("SHA-256")
        var count = 0L
        checkNotNull(resolver.openInputStream(document.uri)).use { stream ->
            val buffer = ByteArray(262144)
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = stream.read(buffer)
                if (n < 0) break
                count += n
                if (count > part.size) throw IntegrityFailure("Shared file exceeds its published size.")
                hash.update(buffer, 0, n)
                output?.write(buffer, 0, n)
            }
        }
        if (count != part.size || hash.digest().toHexString() != part.sha256)
            throw IntegrityFailure("Shared model changed. Re-download or select another source.")
    }

    /** Copies only into newly created documents and never truncates a preexisting shared file. */
    override suspend fun install(job: ModelManifest, checkpoint: suspend (ModelManifest) -> Unit): String {
        if (!job.rootId.startsWith("content:")) return local.install(job, checkpoint)
        val folder = directory(job, !job.verifyOnly)
        val path = checkNotNull(local.installedPath(job))
        if (job.verifyOnly && !File(path).exists()) {
            check(local.fit().free >= job.total + (512L shl 20)) { "Free space for the runtime copy first." }
            for (part in job.files) {
                val target = File(path).resolveSibling(part.name)
                target.parentFile!!.mkdirs()
                if (target.exists()) continue // Local verification below checks every retained sidecar.
                val temp = File.createTempFile("restore", ".part", target.parentFile)
                try {
                    temp.outputStream().use { verify(checkNotNull(folder.findFile(part.name)), part, it) }
                    check(!target.exists() && temp.renameTo(target))
                } finally { temp.delete() }
            }
        }
        local.install(job, checkpoint)
        for (part in job.files) {
            val existing = folder.findFile(part.name)
            if (existing != null) verify(existing, part)
            else {
                check(!job.verifyOnly) { "Shared file missing. Re-download this model." }
                val doc = checkNotNull(folder.createFile("application/octet-stream", part.name))
                try {
                    File(path).resolveSibling(part.name).inputStream().use { input ->
                        checkNotNull(resolver.openOutputStream(doc.uri)).use { output ->
                            val buffer = ByteArray(262144)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val n = input.read(buffer)
                                if (n < 0) break
                                output.write(buffer, 0, n)
                            }
                        }
                    }
                    verify(doc, part)
                } catch (e: Exception) {
                    doc.delete()
                    throw e
                }
            }
        }
        return path
    }

    /** Rechecks the authoritative shared source before a native load. */
    override suspend fun fingerprint(path: String, records: List<ModelManifest>): String? {
        val job = records.find { it.rootId.startsWith("content:") && local.installedPath(it) == path }
        if (job != null) {
            val folder = directory(job, false)
            for (part in job.files) verify(checkNotNull(folder.findFile(part.name)), part)
        }
        return local.fingerprint(path, records)
    }
}
