package com.example.androidmaiden.data.repository

import com.example.androidmaiden.core.experimental.time.SystemTimeProvider
import com.example.androidmaiden.data.local.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow

data class AppDescriptor(val name: String, val category: String)
data class AppFile(val path: String, val size: Long, val evidence: String)
data class AppBranch(val packageName: String, val app: AppDescriptor, val files: List<AppFile>,
    val count: Int = files.size, val bytes: Long = files.sumOf { it.size })

interface AppAttribution {
    suspend fun mediaOwners(volume: String?): Map<String, String>
    suspend fun archivePackage(path: String): String?
    fun describe(packageName: String): AppDescriptor
}

data class AppTree(val branches: List<AppBranch>, val partial: Boolean, val scannedAt: Long = 0)

private object FolderAttribution : AppAttribution {
    override suspend fun mediaOwners(volume: String?) = emptyMap<String, String>()
    override suspend fun archivePackage(path: String): String? = null
    override fun describe(packageName: String) = AppDescriptor(packageName, "Uncategorized")
}

private val packageFolder = Regex(
    """/Android/(?:media|data|obb)/([a-z][\w]*(?:\.[\w]+)+)/""", RegexOption.IGNORE_CASE
)

fun packageFromFolder(path: String): String? = packageFolder.find(path)?.groupValues?.get(1)

class AppFilesRepository(
    private val dao: FileMetadataDao,
    private val attribution: AppAttribution = FolderAttribution
) {
    private val scans = Mutex()

    fun members(volume: String?, pkg: String): Flow<List<AppFile>> =
        dao.appMembers(volume?.trimEnd('/').orEmpty(), pkg)

    suspend fun cached(volume: String?): AppTree? = scans.withLock {
        snapshot(volume?.trimEnd('/').orEmpty())
    }

    private suspend fun snapshot(root: String): AppTree? {
        val scan = dao.appScan(root) ?: return null
        val branches = dao.appSummaries(root).map {
            AppBranch(it.packageName, AppDescriptor(it.displayName, it.category), emptyList(), it.fileCount, it.bytes)
        }
        return AppTree(branches, scan.partial, scan.scannedAt)
    }

    suspend fun refresh(volume: String?): AppTree = withContext(Dispatchers.Default) {
        scans.withLock {
            val root = volume?.trimEnd('/').orEmpty()
            val rows = dao.observePackageFiles(if (volume == null) "" else "$root/", volume?.let { "${root}0" }).first()
            val tree = buildTree(volume?.trimEnd('/'), rows)
            // An incomplete read must not erase a previous successful snapshot.
            if (tree.partial) snapshot(root)?.takeIf { !it.partial && it.branches.isNotEmpty() }?.let {
                return@withLock it.copy(partial = true)
            }
            val now = SystemTimeProvider().nowMillis()
            dao.replaceApps(AppScan(root, now, tree.partial), tree.branches.map {
                AppSummary(root, it.packageName, it.app.name, it.app.category, it.count, it.bytes, now)
            }, tree.branches.flatMap { branch ->
                branch.files.map { AppAssociation(root, branch.packageName, it.path, it.evidence) }
            })
            // Keep only summaries alive after publication. Expanded groups read current files from Room.
            AppTree(tree.branches.map { it.copy(files = emptyList()) }, tree.partial, now)
        }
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
            } catch (cancelled: CancellationException) {
                throw cancelled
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
