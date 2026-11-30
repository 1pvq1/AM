package com.example.androidmaiden.platform.job

import android.app.*
import android.content.*
import android.os.*
import android.net.*
import android.provider.Settings
import androidx.core.app.*
import androidx.work.*
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.worker.*
import kotlinx.coroutines.flow.*

import java.util.concurrent.TimeUnit

/** Android adapter for approximate reminder delivery and notification settings. */
class AndroidTodoReminderScheduler(private val context: Context) : TodoReminderScheduler {
    private val manager get() = WorkManager.getInstance(context)
    private val capability = MutableStateFlow(TodoReminderDelivery.BLOCKED)
    override val delivery = capability.asStateFlow()

    /** Reads application and channel notification settings on startup and resume. */
    override fun refreshDelivery() {
        val appEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        val channelEnabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = context.getSystemService(NotificationManager::class.java)
                .getNotificationChannel(TodoNotificationWorker.CHANNEL)
            channel?.importance != NotificationManager.IMPORTANCE_NONE
        } else true
        capability.value = if (appEnabled && channelEnabled) {
            TodoReminderDelivery.AVAILABLE
        } else TodoReminderDelivery.BLOCKED
    }

    /** Opens the system notification settings for this app. */
    override fun requestDelivery() {
        val settings = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        }
        context.startActivity(settings.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    /** Replaces obsolete work and idempotently enqueues the current trigger. */
    override suspend fun apply(taskId: Long, revision: Long, triggerMillis: Long?) {
        manager.cancelUniqueWork("todo_$taskId").await()
        val tag = "task-reminder-$taskId"
        if (triggerMillis == null) {
            manager.cancelAllWorkByTag(tag).await()
            context.getSystemService(NotificationManager::class.java).cancel(tag, 0)
            return
        }
        val name = "$tag-$revision-$triggerMillis"
        for (work in manager.getWorkInfosByTagFlow(tag).first()) {
            if (!work.state.isFinished && work.state != WorkInfo.State.RUNNING && name !in work.tags) {
                manager.cancelWorkById(work.id).await()
            }
        }
        val request = OneTimeWorkRequestBuilder<TodoNotificationWorker>()
            .addTag(tag)
            .addTag(name)
            .setInitialDelay((triggerMillis - System.currentTimeMillis()).coerceAtLeast(0), TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(
                TodoNotificationWorker.TASK_ID to taskId,
                TodoNotificationWorker.REVISION to revision,
                TodoNotificationWorker.TRIGGER to triggerMillis
            ))
            .build()
        manager.enqueueUniqueWork(name, ExistingWorkPolicy.KEEP, request).await()
    }
}
