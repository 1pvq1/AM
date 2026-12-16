package com.example.androidmaiden.data.repository

import com.example.androidmaiden.data.local.FileMetadataDao
import com.example.androidmaiden.data.local.IndexedAppFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

data class AppDescriptor(val name: String, val category: String)
data class AppFile(val path: String, val size: Long, val evidence: String)
data class AppBranch(val packageName: String, val app: AppDescriptor, val files: List<AppFile>) {
    val bytes = files.sumOf { it.size }
}

interface AppAttribution {
    suspend fun mediaOwners(volume: String?): Map<String, String>
    suspend fun archivePackage(path: String): String?
    fun describe(packageName: String): AppDescriptor
}

data class AppTree(val branches: List<AppBranch>, val partial: Boolean)

class AppFilesRepository(private val dao: FileMetadataDao, private val attribution: AppAttribution) {
    fun observe(volume: String?): Flow<AppTree> {
        val root = volume?.trimEnd('/')
        return dao.observePackageFiles(root?.plus("/").orEmpty(), root?.plus("0"))
            .conflate().map { candidates -> buildTree(root, candidates) }.flowOn(Dispatchers.Default)
    }

    private suspend fun buildTree(volume: String?, candidates: List<IndexedAppFile>): AppTree {
        var partial = false
        val owners = try {
            attribution.mediaOwners(volume)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            partial = true
            emptyMap()
        }
        val files = mutableMapOf<String, MutableMap<String, AppFile>>()
        fun associate(pkg: String, file: IndexedAppFile, evidence: String) {
            files.getOrPut(pkg) { mutableMapOf() }[file.path] = AppFile(file.path, file.size, evidence)
        }
        // A MediaStore record alone cannot resurrect a removed or trashed index entry.
        owners.keys.filter { volume == null || it.startsWith("$volume/") }.chunked(500).forEach { paths ->
            for (file in dao.indexedAppFiles(paths)) {
                associate(owners.getValue(file.path), file, "MediaStore contributor")
            }
        }
        for (file in candidates) {
            val folder = mediaFolder.find(file.path)?.groupValues?.get(1)
            if (folder != null) associate(folder, file, "Android media folder")
            if (file.path.endsWith(".apk", ignoreCase = true)) {
                try {
                    attribution.archivePackage(file.path)?.let { associate(it, file, "APK manifest") }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    partial = true
                }
            }
        }
        val branches = files.map { (pkg, entries) ->
            val app = try {
                attribution.describe(pkg)
            } catch (_: RuntimeException) {
                AppDescriptor(pkg, "Uncategorized")
            }
            AppBranch(pkg, app, entries.values.sortedBy { it.path })
        }.sortedWith(compareBy<AppBranch> { it.app.category }.thenBy { it.app.name.lowercase() }.thenBy { it.packageName })
        return AppTree(branches, partial)
    }

    private val mediaFolder = Regex(
        """^/storage/(?:emulated/\d+|[^/]+)/Android/media/([a-z][\w]*(?:\.[\w]+)+)/""",
        RegexOption.IGNORE_CASE
    )
}
