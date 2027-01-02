package com.example.androidmaiden.platform.litert

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.documentfile.provider.DocumentFile
import com.example.androidmaiden.data.local.ModelDao
import com.example.androidmaiden.domain.model.LocalAiModel
import com.example.androidmaiden.domain.model.ModelFileFormat
import com.example.androidmaiden.domain.models.ModelManifest
import com.example.androidmaiden.platform.litert.ModelFolder.Kind
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json

private const val EXTERNAL_STORAGE = "com.android.externalstorage.documents"

/** Resolve system storage IDs only. A third-party provider can use arbitrary opaque IDs. */
internal fun modelLocationLabel(context: Context, value: String): String {
    if (!value.startsWith("content:")) return value
    val uri = Uri.parse(value)
    return try {
        val id = DocumentsContract.getTreeDocumentId(uri)
        if (uri.authority == EXTERNAL_STORAGE) {
            val volume = id.substringBefore(':')
            val root = when {
                volume == "primary" -> Environment.getExternalStorageDirectory().absolutePath
                Build.VERSION.SDK_INT >= 30 -> context.getSystemService(StorageManager::class.java)
                    .storageVolumes.firstOrNull { it.uuid?.equals(volume, true) == true }?.directory?.absolutePath
                else -> null
            }
            ModelFolder.localLabel(id, root)?.let { return it }
        }
        val name = DocumentFile.fromTreeUri(context, uri)?.name ?: "Model folder"
        val manager = context.packageManager
        val provider = uri.authority?.let { manager.resolveContentProvider(it, 0)?.loadLabel(manager) }
        "${provider ?: "Shared storage"} / $name"
    } catch (_: RuntimeException) {
        "Shared storage / Model folder"
    }
}

/** Reads each directory once so provider failures cannot silently become empty folders. */
internal class AndroidModelTree(private val context: Context, private val dao: ModelDao) {
    private val resolver = context.contentResolver
    private val json = Json { ignoreUnknownKeys = true }
    private data class Directory(val id: String, val path: String, val kind: Kind)
    private data class Child(val id: String, val name: String, val directory: Boolean, val size: Long)

    suspend fun scan(value: String): List<LocalAiModel> = withContext(Dispatchers.IO) {
        val tree = Uri.parse(value)
        if (resolver.persistedUriPermissions.none { it.uri == tree && it.isReadPermission }) {
            resolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val root = DocumentsContract.getTreeDocumentId(tree)
        val label = modelLocationLabel(context, value)
        val known = mutableSetOf<String>()
        for (record in dao.records()) {
            val job = json.decodeFromString<ModelManifest>(record.manifest)
            // Even paused or damaged installations must go through their own recovery controls.
            if (job.rootId.startsWith("content:")) {
                val folder = Uri.parse(job.rootId)
                if (folder.authority == tree.authority) {
                    known += DocumentsContract.getTreeDocumentId(folder).trimEnd('/') + "/" + ModelFolder.sharedKey(job)
                }
            } else if (job.rootId.startsWith("/")) {
                known += "${job.rootId}/${ModelFolder.MANAGED}/${ModelFolder.directKey(job)}/${job.revision}"
            }
        }
        val pending = ArrayDeque<Directory>()
        val seen = mutableSetOf<String>()
        val models = mutableListOf<LocalAiModel>()
        val rootKind = if (tree.authority == EXTERNAL_STORAGE) {
            root.substringAfter(':').split('/').filter(String::isNotBlank).fold(Kind.Ordinary, ModelFolder::child)
        } else Kind.Ordinary
        if (rootKind != Kind.Skip && root !in known && label !in known) {
            pending.add(Directory(root, "", rootKind))
        }
        while (pending.isNotEmpty()) {
            ensureActive()
            val current = pending.removeFirst()
            if (!seen.add(current.id)) continue
            val children = children(tree, current.id)
            for (child in children) {
                ensureActive()
                val path = current.path + "/" + child.name
                if (child.directory) {
                    val kind = ModelFolder.child(current.kind, child.name)
                    if (kind != Kind.Skip && root.trimEnd('/') + path !in known && label + path !in known) {
                        pending.add(Directory(child.id, path, kind))
                    }
                    continue
                }
                if (current.kind != Kind.Ordinary && current.kind != Kind.Published) continue
                if (!child.name.endsWith(".litertlm", true)) continue
                val uri = DocumentsContract.buildDocumentUriUsingTree(tree, child.id)
                val recovered = current.kind == Kind.Published
                val issue = if (recovered) recoveryIssue(children.size, uri, child.size) else null
                val identity = DocumentsContract.buildDocumentUri(requireNotNull(tree.authority), child.id)
                models += LocalAiModel(
                    id = identity.toString(), name = child.name.substringBeforeLast('.'), path = uri.toString(), uriString = uri.toString(),
                    format = ModelFileFormat.LITERT_LM, sizeBytes = child.size,
                    sourceTag = if (recovered) "Previous download" else "Shared folder",
                    displayPath = label + path, isAvailable = issue == null, recoveryIssue = issue
                )
            }
        }
        models
    }

    private fun recoveryIssue(count: Int, uri: Uri, size: Long): String? {
        if (count != 1) return "Multiple files found. Verify the complete download in the original app."
        try {
            if (size > 32 && resolver.openInputStream(uri)?.use { StandaloneBundle.isComplete(it, size) } == true) return null
        } catch (_: java.io.IOException) {
            return "Cannot read the model. Reconnect the folder and rescan."
        }
        return "Cannot confirm a complete model. Check the original download and rescan."
    }

    private suspend fun children(tree: Uri, id: String): List<Child> {
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE)
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id)
        return checkNotNull(resolver.query(uri, columns, null, null, null)).use { cursor ->
            check(!cursor.extras.getBoolean(DocumentsContract.EXTRA_LOADING))
            check(cursor.extras.getString(DocumentsContract.EXTRA_ERROR) == null)
            buildList {
                while (cursor.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    add(Child(checkNotNull(cursor.getString(0)), checkNotNull(cursor.getString(1)),
                        cursor.getString(2) == Document.MIME_TYPE_DIR, cursor.getLong(3)))
                }
            }
        }
    }
}
