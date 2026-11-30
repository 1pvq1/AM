@file:OptIn(ExperimentalTime::class)
package com.example.androidmaiden.domain.usecase

import com.example.androidmaiden.domain.model.*
import kotlinx.datetime.*
import kotlin.test.*
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Covers calendar rules that differ from fixed elapsed durations. */
class TodoCalendarTest {
    /** A daily 09:00 reminder stays at 09:00 after a daylight-saving transition. */
    @Test
    fun dailyReminderKeepsLocalTime() {
        val settings = ReminderSettings(
            Instant.parse("2026-03-07T14:00:00Z"), ReminderFrequency.DAILY, "America/New_York"
        )
        assertEquals(
            Instant.parse("2026-03-08T13:00:00Z"),
            TodoCalendar.nextReminder(settings, Instant.parse("2026-03-07T15:00:00Z"))
        )
        assertNull(TodoCalendar.nextReminder(
            settings.copy(frequency = ReminderFrequency.ONCE),
            Instant.parse("2026-03-07T15:00:00Z")
        ))
    }

    /** An overdue recurring task advances on its original cadence and keeps its reminder offset. */
    @Test
    fun weeklyOccurrenceSkipsMissedDates() {
        val task = TodoItem(
            id = 1,
            text = "Weekly review",
            dueDate = LocalDate(2026, 3, 1),
            reminderSettings = ReminderSettings(
                Instant.parse("2026-02-28T14:00:00Z"), ReminderFrequency.ONCE, "America/New_York"
            ),
            subtasks = listOf(Subtask("review", "Review notes", true)),
            recurrence = TodoRecurrence.WEEKLY,
            createdAt = Instant.parse("2026-02-28T14:00:00Z")
        )
        val next = assertNotNull(TodoCalendar.nextOccurrence(
            task, Instant.parse("2026-03-18T15:00:00Z"), TimeZone.of("America/New_York")
        ))
        assertEquals(LocalDate(2026, 3, 22), next.dueDate)
        assertEquals(Instant.parse("2026-03-21T13:00:00Z"), next.reminderSettings?.time)
        assertFalse(next.subtasks.single().isCompleted)
    }
}
