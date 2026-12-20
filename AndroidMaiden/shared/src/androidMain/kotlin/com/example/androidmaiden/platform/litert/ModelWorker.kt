package com.example.androidmaiden.platform.litert

import android.app.ActivityManager
import android.content.*
import android.net.*
import androidx.work.*
import com.example.androidmaiden.domain.models.*
import org.koin.core.context.*

/** Resumes the application-owned queue even after process recreation. */
class ModelWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    /** WorkManager cancellation propagates to the active stream. */
    override suspend fun doWork(): Result {
        GlobalContext.get().get<ModelLibrary>().drain()
        return Result.success()
    }
}

/** Serial work signals avoid losing a new enqueue as an earlier worker exits. */
internal fun Context.scheduleModels() {
    val request = OneTimeWorkRequestBuilder<ModelWorker>().setConstraints(
        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    ).build()
    WorkManager.getInstance(this).enqueueUniqueWork("model-library", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
}

/** Reads physical headroom rather than the Java heap limit. */
internal fun Context.memoryInfo() = ActivityManager.MemoryInfo().also {
    getSystemService(ActivityManager::class.java).getMemoryInfo(it)
}

/** Distinguishes metered connections before asking the user to download. */
internal fun Context.connection(): String {
    val service = getSystemService(ConnectivityManager::class.java)
    return when {
        service.activeNetwork == null -> "Offline"
        service.isActiveNetworkMetered -> "Metered"
        else -> "Unmetered"
    }
}
