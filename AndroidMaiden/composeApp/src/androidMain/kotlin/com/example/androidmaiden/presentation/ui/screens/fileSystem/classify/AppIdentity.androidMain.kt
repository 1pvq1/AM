package com.example.androidmaiden.presentation.ui.screens.fileSystem.classify

import com.example.androidmaiden.domain.model.FileItem
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import kotlinx.coroutines.ensureActive
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.ImageBitmap
import android.util.LruCache
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val logos = LruCache<String, ImageBitmap>(48)

@Composable
internal actual fun packageLogo(packageName: String, revision: Long): Logo {
    val context = LocalContext.current.applicationContext
    val key = "$revision:$packageName"
    return key(key) {
        produceState<Logo>(logos.get(key)?.let { Logo.Loaded(it) } ?: Logo.Loading) {
            if (value == Logo.Loading) value = withContext(Dispatchers.IO) {
                try {
                    val pm = context.packageManager
                    val info = pm.getApplicationInfo(packageName, 0)
                    // PackageManager supplies Android's standard icon for packages without a custom resource.
                    val icon = pm.getApplicationIcon(info)
                    Logo.Loaded(icon.toBitmap(112, 112).asImageBitmap().also { logos.put(key, it) })
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: PackageManager.NameNotFoundException) {
                    Logo.Missing("Package hidden or not installed")
                } catch (_: SecurityException) {
                    Logo.Missing("Package access restricted")
                } catch (_: Exception) {
                    Logo.Missing("Icon could not be decoded")
                }
            }
        }.value
    }
}

@Composable
internal actual fun packageKinds(packages: List<String>, revision: Long): Map<String, AppKind>? {
    val pm = LocalContext.current.packageManager
    return key(packages, revision) {
        produceState<Map<String, AppKind>?>(null) {
            value = withContext(Dispatchers.IO) {
                packages.associateWith { id ->
                    ensureActive()
                    try {
                        val flags = pm.getApplicationInfo(id, 0).flags
                        val system = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
                        if (flags and system != 0) AppKind.System else AppKind.User
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        AppKind.Unknown
                    }
                }
            }
        }.value
    }
}

@Composable
internal actual fun archiveMetadataResolved(file: FileItem): Boolean {
    val pm = LocalContext.current.applicationContext.packageManager
    return key(file.path, file.lastModified, file.size) {
        produceState(false) {
            value = withContext(Dispatchers.IO) {
                try {
                    @Suppress("DEPRECATION")
                    !pm.getPackageArchiveInfo(file.path, 0)?.packageName.isNullOrBlank()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    false
                }
            }
        }.value
    }
}
