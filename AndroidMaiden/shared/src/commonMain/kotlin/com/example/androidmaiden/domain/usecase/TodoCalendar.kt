@file:OptIn(ExperimentalTime::class)
package com.example.androidmaiden.domain.usecase

import com.example.androidmaiden.domain.model.*
import kotlinx.datetime.*
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Calculates task and notification dates using calendar arithmetic. */
object TodoCalendar {
    /** Returns a reminder's first eligible trigger after the given instant. */
    fun nextReminder(settings: ReminderSettings, after: Instant): Instant? {
        if (settings.time > after) return settings.time
        val days = when (settings.frequency) {
            ReminderFrequency.ONCE -> return null
            ReminderFrequency.DAILY -> 1
            ReminderFrequency.WEEKLY -> 7
        }
        val zone = settings.zoneId?.let(TimeZone::of) ?: TimeZone.currentSystemDefault()
        val anchor = settings.time.toLocalDateTime(zone)
        val elapsedDays = anchor.date.daysUntil(after.toLocalDateTime(zone).date)
        val occurrenceDate = anchor.date.plus((elapsedDays / days) * days, DateTimeUnit.DAY)
        val candidate = LocalDateTime(occurrenceDate, anchor.time).toInstant(zone)
        return if (candidate > after) candidate else
            LocalDateTime(occurrenceDate.plus(days, DateTimeUnit.DAY), anchor.time).toInstant(zone)
    }

    /** Creates the next scheduled task with a fresh checklist and one-time reminder. */
    fun nextOccurrence(task: TodoItem, completedAt: Instant, zone: TimeZone): TodoItem? {
        val due = task.dueDate ?: return null
        val days = when (task.recurrence) {
            TodoRecurrence.NONE -> return null
            TodoRecurrence.DAILY -> 1
            TodoRecurrence.WEEKLY -> 7
        }
        val elapsedDays = due.daysUntil(completedAt.toLocalDateTime(zone).date).coerceAtLeast(0)
        val nextDue = due.plus((elapsedDays / days + 1) * days, DateTimeUnit.DAY)
        val nextReminder = task.reminderSettings?.takeIf { it.frequency == ReminderFrequency.ONCE }?.let {
            val reminderZone = it.zoneId?.let(TimeZone::of) ?: zone
            val local = it.time.toLocalDateTime(reminderZone)
            val nextDate = nextDue.plus(due.daysUntil(local.date), DateTimeUnit.DAY)
            it.copy(time = LocalDateTime(nextDate, local.time).toInstant(reminderZone))
        }
        return task.copy(
            id = 0,
            isChecked = false,
            completedAt = null,
            dueDate = nextDue,
            reminderSettings = nextReminder,
            subtasks = task.subtasks.map { it.copy(isCompleted = false) },
            createdAt = completedAt,
            deletedAt = null
        )
    }
}
