package com.example.androidmaiden.core.util

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.LruCache
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.asImage
import coil3.decode.DataSource
import coil3.disk.DiskCache
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.memory.MemoryCache
import coil3.request.Options
import coil3.video.VideoFrameDecoder
import okio.Path.Companion.toPath
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Thread-safe LRU cache for extracted APK icons to prevent OOM and repeated parsing.
 */
private val apkIconCache = LruCache<String, Bitmap>(60)

/**
 * Thread-safe LRU cache for extracted audio album cover artwork.
 */
private val audioArtworkCache = LruCache<String, Bitmap>(80)

/**
 * Dispatcher for throttling heavy file resource parsing.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
private val mediaParseDispatcher = Dispatchers.IO.limitedParallelism(2)

/**
 * Custom Coil 3 Fetcher for extracting embedded album artwork from audio files (e.g., MP3, FLAC, M4A).
 */
class AudioArtworkFetcher(
    private val file: File
) : Fetcher {

    override suspend fun fetch(): FetchResult? = withContext(mediaParseDispatcher) {
        val path = file.absolutePath

        // 1. Check in-memory cache
        val cached = audioArtworkCache.get(path)
        if (cached != null && !cached.isRecycled) {
            return@withContext ImageFetchResult(
                image = cached.asImage(),
                isSampled = false,
                dataSource = DataSource.MEMORY
            )
        }

        // 2. Extract artwork safely
        val bitmap = extractAudioArtworkBitmap(path) ?: return@withContext null

        // 3. Cache and return
        audioArtworkCache.put(path, bitmap)

        ImageFetchResult(
            image = bitmap.asImage(),
            isSampled = false,
            dataSource = DataSource.DISK
        )
    }

    class Factory : Fetcher.Factory<Any> {
        override fun create(data: Any, options: Options, imageLoader: ImageLoader): Fetcher? {
            val file = resolveAudioFile(data) ?: return null
            return AudioArtworkFetcher(file)
        }

        private fun resolveAudioFile(data: Any): File? {
            val rawPath = when (data) {
                is File -> data.absolutePath
                is String -> data
                is coil3.Uri -> data.path ?: data.toString()
                is android.net.Uri -> data.path ?: data.toString()
                else -> data.toString()
            }

            val cleanPath = when {
                rawPath.startsWith("file://") -> rawPath.substring(7)
                rawPath.startsWith("file:") -> rawPath.substring(5)
                else -> rawPath
            }

            val ext = cleanPath.substringAfterLast('.', "").lowercase()
            if (ext !in listOf("mp3", "flac", "m4a", "aac", "ogg", "wav", "wma", "opus", "amr", "3gp")) {
                return null
            }

            val file = File(cleanPath)
            return if (file.exists() && file.isFile) file else null
        }
    }
}

/**
 * Safely extracts embedded album cover artwork from an audio file.
 */
private fun extractAudioArtworkBitmap(audioPath: String): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(audioPath)
        val pictureBytes = retriever.embeddedPicture ?: return null

        val options = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeByteArray(pictureBytes, 0, pictureBytes.size, options)

        var sampleSize = 1
        val maxDim = 384
        while (options.outWidth / sampleSize > maxDim || options.outHeight / sampleSize > maxDim) {
            sampleSize *= 2
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        BitmapFactory.decodeByteArray(pictureBytes, 0, pictureBytes.size, decodeOptions)
    } catch (t: Throwable) {
        null
    } finally {
        try {
            retriever.release()
        } catch (t: Throwable) {
            // Suppress release exception
        }
    }
}

/**
 * Custom Coil 3 Fetcher for safely extracting application icons from uninstalled APK/AAB files.
 */
class ApkIconFetcher(
    private val context: Context,
    private val file: File
) : Fetcher {

    override suspend fun fetch(): FetchResult? = withContext(mediaParseDispatcher) {
        val path = file.absolutePath

        val cachedBitmap = apkIconCache.get(path)
        if (cachedBitmap != null && !cachedBitmap.isRecycled) {
            return@withContext ImageFetchResult(
                image = cachedBitmap.asImage(),
                isSampled = false,
                dataSource = DataSource.MEMORY
            )
        }

        val bitmap = extractApkIconBitmap(context, path) ?: return@withContext null
        apkIconCache.put(path, bitmap)

        ImageFetchResult(
            image = bitmap.asImage(),
            isSampled = false,
            dataSource = DataSource.DISK
        )
    }

    class Factory(private val context: Context) : Fetcher.Factory<Any> {
        override fun create(data: Any, options: Options, imageLoader: ImageLoader): Fetcher? {
            val file = resolveApkFile(data) ?: return null
            return ApkIconFetcher(context, file)
        }

        private fun resolveApkFile(data: Any): File? {
            val rawPath = when (data) {
                is File -> data.absolutePath
                is String -> data
                is coil3.Uri -> data.path ?: data.toString()
                is android.net.Uri -> data.path ?: data.toString()
                else -> data.toString()
            }

            val cleanPath = when {
                rawPath.startsWith("file://") -> rawPath.substring(7)
                rawPath.startsWith("file:") -> rawPath.substring(5)
                else -> rawPath
            }

            if (!cleanPath.endsWith(".apk", ignoreCase = true) && !cleanPath.endsWith(".aab", ignoreCase = true)) {
                return null
            }

            val file = File(cleanPath)
            return if (file.exists() && file.isFile) file else null
        }
    }
}

/**
 * Safely extracts the application icon bitmap from an uninstalled APK file.
 */
private fun extractApkIconBitmap(context: Context, apkPath: String): Bitmap? {
    return try {
        val pm = context.packageManager

        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(apkPath, PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkPath, 0)
        } ?: return null

        val appInfo = info.applicationInfo ?: return null

        appInfo.sourceDir = apkPath
        appInfo.publicSourceDir = apkPath

        val drawable: Drawable? = try {
            val res = pm.getResourcesForApplication(appInfo)
            if (appInfo.icon != 0) {
                res.getDrawable(appInfo.icon, context.theme)
            } else {
                appInfo.loadIcon(pm)
            }
        } catch (t: Throwable) {
            appInfo.loadIcon(pm)
        }

        drawable?.let { drawableToBitmap(it) }
    } catch (t: Throwable) {
        null
    }
}

/**
 * Converts a Drawable into a Bitmap safely.
 */
private fun drawableToBitmap(drawable: Drawable): Bitmap? {
    return try {
        if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
            return drawable.bitmap
        }
        val width = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth.coerceAtMost(192) else 96
        val height = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight.coerceAtMost(192) else 96
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        bitmap
    } catch (t: Throwable) {
        null
    }
}

/**
 * Android implementation of the ImageLoader with Memory & Disk caching, Audio artwork, Video, and APK icon decoder support.
 */
actual fun getAsyncImageLoader(context: PlatformContext): ImageLoader {
    return ImageLoader.Builder(context)
        .memoryCache {
            MemoryCache.Builder()
                .maxSizePercent(context, 0.15)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(context.cacheDir.resolve("coil_disk_cache").absolutePath.toPath())
                .maxSizeBytes(80L * 1024L * 1024L)
                .build()
        }
        .components {
            add(AudioArtworkFetcher.Factory())
            add(ApkIconFetcher.Factory(context))
            add(VideoFrameDecoder.Factory())
        }
        .build()
}
