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
        val snapshot = dao.folderReport(path)
        val root = snapshot.root
        val coverage = when {
            root == null -> "Cached"
            root.state != "Ready" -> root.state
            root.lastAttemptAt == null -> "Cached"
            snapshot.incomplete -> "Partial"
            root.verifiedEntries == 0 -> "Empty"
            else -> "Ready"
        }
        val app = try {
            storage.contextFor(path)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
        FolderDiagnosticSummary(path, snapshot.totals.files, snapshot.totals.folders, snapshot.totals.bytes,
            snapshot.types.associate { it.category to it.bytes },
            snapshot.totals.latestModified, snapshot.largest.map { FolderSummaryItem(it.entry, it.indexedBytes) }, app, coverage)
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

}
