package com.example.androidmaiden.data.repository

import com.example.androidmaiden.data.local.FileMetadataDao
import com.example.androidmaiden.data.local.FolderIndexEntry
import com.example.androidmaiden.domain.service.CleanupStorage
import com.example.androidmaiden.domain.service.FileAppContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class FolderDiagnosticSummary(
    val path: String,
    val fileCount: Int,
    val folderCount: Int,
    val bytes: Long,
    val typeBytes: Map<String, Long>,
    val latestModified: Long?,
    val largest: List<FolderSummaryItem>,
    val app: FileAppContext?,
    val coverage: String
)

data class FolderSummaryItem(val entry: FolderIndexEntry, val bytes: Long)

enum class FolderQuery { Large, Untagged, Duplicates }

data class FolderQueryResult(val entry: FolderIndexEntry, val keeper: String? = null)

class FileDiagnosticsRepository(
    private val dao: FileMetadataDao,
    private val storage: CleanupStorage,
    private val cleanup: FileClearRepository
) {
    suspend fun summarize(path: String): FolderDiagnosticSummary = withContext(Dispatchers.Default) {
        val snapshot = dao.folderIndex(path)
        val files = snapshot.entries.filterNot { it.isDirectory }
        val root = snapshot.directories.firstOrNull { it.path == path }
        val coverage = when {
            root == null -> "Cached"
            root.state != "Ready" -> root.state
            root.lastAttemptAt == null -> "Cached"
            snapshot.directories.any { it.state != "Ready" || it.lastAttemptAt == null } -> "Partial"
            root.verifiedEntries == 0 -> "Empty"
            else -> "Ready"
        }
        val prefix = path.trimEnd('/') + "/"
        val childBytes = files.groupBy { it.path.removePrefix(prefix).substringBefore('/') }
            .mapValues { (_, entries) -> entries.sumOf { it.size } }
        val biggest = snapshot.entries.asSequence().filter { !it.path.removePrefix(prefix).contains('/') }
            .map { FolderSummaryItem(it, childBytes[it.name] ?: 0) }
            .sortedByDescending { it.bytes }.take(8).toList()
        val types = files.groupBy { typeOf(it.name) }.mapValues { (_, entries) -> entries.sumOf { it.size } }
            .entries.sortedByDescending { it.value }.associate { it.toPair() }
        val app = try {
            storage.contextFor(path)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
        FolderDiagnosticSummary(path, files.size, snapshot.entries.count { it.isDirectory }, files.sumOf { it.size },
            types, snapshot.entries.maxOfOrNull { it.lastModified }?.takeIf { it > 0 }, biggest, app, coverage)
    }

    suspend fun query(path: String, query: FolderQuery): List<FolderQueryResult> = withContext(Dispatchers.Default) {
        if (query == FolderQuery.Duplicates) {
            return@withContext cleanup.duplicatesIn(path).map { FolderQueryResult(it.file, it.keeper) }
        }
        dao.folderIndex(path).entries.asSequence()
            .filter { !it.isDirectory && if (query == FolderQuery.Large) it.size >= 100_000_000 else !it.tagged }
            .sortedByDescending { it.size }
            .map { FolderQueryResult(it) }.toList()
    }

    private fun typeOf(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "jpg", "jpeg", "png", "gif", "webp", "svg", "heic", "bmp", "avif" -> "Images"
        "mp4", "mkv", "mov", "avi", "webm", "3gp" -> "Video"
        "mp3", "m4a", "wav", "flac", "ogg", "aac", "opus" -> "Audio"
        "pdf", "txt", "doc", "docx", "csv", "xls", "xlsx", "ppt", "pptx", "epub" -> "Documents"
        "zip", "gz", "rar", "7z", "tar" -> "Archives"
        "apk", "apks", "xapk" -> "App packages"
        else -> "Other"
    }
}
