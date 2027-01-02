package com.example.androidmaiden.platform.files

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import com.example.androidmaiden.data.repository.AppAttribution
import com.example.androidmaiden.data.repository.AppDescriptor
import com.example.androidmaiden.domain.service.CleanupStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class AndroidAppAttribution(private val context: Context, private val storage: CleanupStorage) : AppAttribution {
    override suspend fun mediaOwners(volume: String?): Map<String, String> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < 29) return@withContext emptyMap()
        val owner = MediaStore.MediaColumns.OWNER_PACKAGE_NAME
        val paths = mutableMapOf<String, String>()
        val cursor = context.contentResolver.query(
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL),
            arrayOf(MediaStore.MediaColumns.DATA, owner),
            "$owner IS NOT NULL", null, null
        ) ?: error("MediaStore unavailable")
        cursor.use {
            while (it.moveToNext()) {
                currentCoroutineContext().ensureActive()
                val path = it.getString(0) ?: continue
                val pkg = it.getString(1) ?: continue
                if (pkg.isNotBlank() && (volume == null || path.startsWith("$volume/"))) paths[path] = pkg
            }
        }
        paths
    }

    override suspend fun archivePackage(path: String) =
        storage.contextFor(path)?.takeIf { it.source == "APK manifest" }?.packageName

    @Suppress("DEPRECATION")
    override fun describe(packageName: String): AppDescriptor {
        val manager = context.packageManager
        val info = try {
            manager.getApplicationInfo(packageName, 0)
        } catch (_: PackageManager.NameNotFoundException) {
            return AppDescriptor(packageName, "Uncategorized")
        }
        val category = if (Build.VERSION.SDK_INT >= 26) ApplicationInfo.getCategoryTitle(context, info.category) else null
        return AppDescriptor(info.loadLabel(manager).toString(), category?.toString() ?: "Uncategorized")
    }
}
