package com.example.androidmaiden.platform.job

import android.util.*
import com.example.androidmaiden.data.local.*
import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.*

/** Drains committed reminder changes and retries failures independently of the task screen. */
class TodoReminderReconciler(
    private val dao: TodoDao,
    private val scheduler: TodoReminderScheduler,
    private val scope: CoroutineScope
) {
    private val lock = Mutex()

    /** Reconciles pending changes on process startup and after task transactions. */
    fun start() {
        scope.launch {
            dao.observeReminderChanges()
                .retryWhen { cause, _ ->
                    Log.w("TodoReminders", "Could not read pending reminder changes", cause)
                    delay(5_000)
                    true
                }
                .collect { changes ->
                    if (changes.isNotEmpty()) {
                        while (!drain()) delay(5_000)
                    }
                }
        }
    }

    /** Applies a snapshot of pending changes and acknowledges only those that succeeded. */
    suspend fun drain(): Boolean = lock.withLock {
        val pending = try {
            dao.observeReminderChanges().first()
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            Log.w("TodoReminders", "Could not read pending reminder changes", failure)
            return@withLock false
        }
        var succeeded = true
        for (change in pending) {
            try {
                scheduler.apply(change.taskId, change.revision, change.triggerMillis)
                dao.acknowledgeReminderChange(change.taskId, change.revision, change.triggerMillis)
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                Log.w("TodoReminders", "Could not apply task reminder change", failure)
                succeeded = false
            }
        }
        succeeded
    }
}
