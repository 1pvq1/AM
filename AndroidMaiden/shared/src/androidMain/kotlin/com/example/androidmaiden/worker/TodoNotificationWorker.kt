@file:OptIn(ExperimentalTime::class)
package com.example.androidmaiden.worker

import android.annotation.SuppressLint
import android.app.*
import android.content.*
import android.net.*
import android.os.*
import android.util.*
import androidx.core.app.*
import androidx.work.*
import com.example.androidmaiden.data.local.*
import com.example.androidmaiden.domain.usecase.*
import com.example.androidmaiden.platform.job.*
import kotlinx.coroutines.*
import org.koin.core.context.*
import org.koin.core.qualifier.named
import kotlin.time.*

/** Delivers reminders only for the task revision and occurrence that still match the database. */
class TodoNotificationWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    /** Revalidates the task, posts its current title, and durably advances repeating reminders. */
    override suspend fun doWork(): Result {
        val taskId = inputData.getLong(TASK_ID, 0)
        val revision = inputData.getLong(REVISION, -1)
        val trigger = inputData.getLong(TRIGGER, Long.MIN_VALUE)
        if (taskId <= 0 || revision < 0 || trigger == Long.MIN_VALUE) return Result.success()
        val koin = GlobalContext.get()
        val dao = koin.get<TodoDao>()
        val reconciler = koin.get<TodoReminderReconciler>()
        return try {
            val row = dao.getTodoById(taskId)
            if (row != null && row.reminderRevision == revision && row.nextReminderAt == trigger &&
                row.deletedAt == null && !row.isChecked) {
                val now = Clock.System.now()
                if (now.toEpochMilliseconds() < trigger) return Result.retry()
                showNotification(row.text, taskId, trigger)
                val next = row.toDomain().reminderSettings?.let { TodoCalendar.nextReminder(it, now) }
                dao.finishReminder(taskId, revision, trigger, next?.toEpochMilliseconds())
            }
            if (reconciler.drain()) Result.success() else Result.retry()
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            Log.w("TodoReminders", "Could not deliver task reminder", failure)
            Result.retry()
        }
    }

    /** Posts a notification whose tap routes to the task editor. */
    @SuppressLint("MissingPermission")
    private fun showNotification(text: String, taskId: Long, trigger: Long) {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        if (!NotificationManagerCompat.from(applicationContext).areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Task reminders", NotificationManager.IMPORTANCE_DEFAULT))
            if (manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return
        }

        val destination = GlobalContext.get().get<ComponentName>(named(DESTINATION))
        val openTask = Intent().apply {
            component = destination
            data = Uri.parse("androidmaiden://tasks/$taskId")
            putExtra(TASK_ID, taskId)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val action = PendingIntent.getActivity(applicationContext, 0, openTask, PendingIntent.FLAG_IMMUTABLE)
        val tag = "task-reminder-$taskId"
        val repeatedDelivery = manager.activeNotifications.any { it.tag == tag && it.notification.`when` == trigger }
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setContentTitle("Task reminder")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm) /* Use the existing system icon. */
            .setContentIntent(action)
            .setWhen(trigger)
            .setOnlyAlertOnce(repeatedDelivery)
            .setAutoCancel(true)
            .build()
        manager.notify(tag, 0, notification)
    }

    companion object {
        const val DESTINATION = "todoReminderActivity"
        const val CHANNEL = "todo_notifications"
        const val TASK_ID = "task_id"
        const val REVISION = "task_revision"
        const val TRIGGER = "task_trigger"
    }
}
