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

    val changes = dao.directoryChanges()

    suspend fun query(path: String, query: FolderQuery, offset: Int = 0, limit: Int = 101): List<FolderQueryResult> = withContext(Dispatchers.Default) {
        if (query == FolderQuery.Duplicates) {
            return@withContext cleanup.duplicatesIn(path).map { FolderQueryResult(it.file, it.keeper) }
        }
        require(offset >= 0 && limit in 1..301)
        val root = path.trimEnd('/')
        dao.diagnosticPage("$root/", "${root}0", query == FolderQuery.Large, limit, offset)
            .map { FolderQueryResult(it) }
    }

}
