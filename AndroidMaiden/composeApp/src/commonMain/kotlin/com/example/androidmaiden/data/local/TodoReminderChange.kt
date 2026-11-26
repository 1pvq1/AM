package com.example.androidmaiden.data.local

import androidx.room.*

/** Durable scheduling change written atomically with the task. */
@Entity(tableName = "todo_reminder_changes")
data class TodoReminderChange(
    @PrimaryKey val taskId: Long,
    val revision: Long,
    val triggerMillis: Long?
)
