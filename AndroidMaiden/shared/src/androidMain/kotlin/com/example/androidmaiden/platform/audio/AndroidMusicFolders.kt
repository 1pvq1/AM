package com.example.androidmaiden.platform.audio

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.androidmaiden.data.repository.SavedMusicFolders
import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.*

internal class AndroidMusicFolders(context: Context) : SavedMusicFolders(
    PreferenceDataStoreFactory.create { context.noBackupFilesDir.resolve("music.preferences_pb") }
) {
    private val resolver = context.contentResolver
    private fun grant(tree: Uri) = resolver.persistedUriPermissions.firstOrNull { it.uri == tree }

    override fun acquire(folder: MusicDirectory): MusicDirectory {
        val tree = Uri.parse(folder.id)
        require(tree.scheme == "content" && DocumentsContract.isTreeUri(tree))
        if (grant(tree)?.isReadPermission == true) return folder
        resolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return folder.copy(ownsReadGrant = true)
    }

    override fun release(folder: MusicDirectory) {
        if (!folder.ownsReadGrant) return
        val tree = Uri.parse(folder.id)
        // Model storage can acquire a read/write grant for the same tree.
        val current = grant(tree) ?: return
        if (current.isReadPermission && !current.isWritePermission) {
            try {
                resolver.releasePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                // Access may have already been revoked by the provider.
                check(grant(tree)?.isReadPermission != true)
            }
        }
    }

    override suspend fun scan(folder: MusicDirectory) = withContext(Dispatchers.IO) {
        val tree = Uri.parse(folder.id)
        check(grant(tree)?.isReadPermission == true)
        val root = DocumentsContract.getTreeDocumentId(tree)
        val pending = ArrayDeque<Pair<String, String>>()
        val seen = mutableSetOf<String>()
        val tracks = mutableListOf<Pair<String, LocalTrack>>()
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_LAST_MODIFIED, Document.COLUMN_SIZE)
        pending.add(root to "")
        var partial = false
        while (pending.isNotEmpty()) {
            ensureActive()
            val (parent, prefix) = pending.removeFirst()
            if (!seen.add(parent)) continue
            val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
            try {
                checkNotNull(resolver.query(uri, columns, null, null, null)).use { cursor ->
                    val size = cursor.getColumnIndex(Document.COLUMN_SIZE)
                    val modified = cursor.getColumnIndex(Document.COLUMN_LAST_MODIFIED)
                    if (cursor.extras.getBoolean(DocumentsContract.EXTRA_LOADING)) partial = true
                    while (cursor.moveToNext()) {
                        ensureActive()
                        val id = cursor.getString(0) ?: continue
                        val name = cursor.getString(1) ?: continue
                        val type = cursor.getString(2).orEmpty()
                        if (type == Document.MIME_TYPE_DIR) {
                            pending.add(id to "$prefix$name/")
                        } else if (type.startsWith("audio/") || isSupportedMusic(name)) {
                            val file = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                            val identity = DocumentsContract.buildDocumentUri(requireNotNull(tree.authority), id)
                            tracks += (prefix + name) to LocalTrack(
                                file.toString(), name, identity.toString(), folder, prefix.removeSuffix("/"),
                                if (modified < 0) null else cursor.getLong(modified).takeIf { it > 0 },
                                if (size < 0 || cursor.isNull(size)) null else cursor.getLong(size)
                            )
                        }
                    }
                }
            } catch (failure: Exception) {
                if (parent == root || failure is CancellationException) throw failure
                partial = true
            }
        }
        FolderTracks(tracks.sortedBy { it.first.lowercase() }.map { it.second }.distinctBy { it.identity }, partial)
    }
}
