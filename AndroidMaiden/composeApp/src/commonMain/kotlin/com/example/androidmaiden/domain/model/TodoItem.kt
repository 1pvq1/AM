@file:OptIn(ExperimentalTime::class)
package com.example.androidmaiden.domain.model

import kotlinx.datetime.*
import kotlinx.serialization.*
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Represents the priority level of a task.
 */
enum class TodoPriority {
    LOW, MEDIUM, HIGH, URGENT
}

/**
 * Frequency configuration for task reminders.
 */
enum class ReminderFrequency {
    ONCE, DAILY, WEEKLY
}

/**
 * Reminder settings configuration for a todo item.
 *
 * @property time Scheduled reminder instant.
 * @property frequency Recurrence pattern for reminder notifications.
 * @property zoneId Time zone anchoring recurring reminder wall time.
 */
data class ReminderSettings(
    val time: Instant,
    val frequency: ReminderFrequency,
    val zoneId: String? = null
)

/**
 * Represents a single subtask within a parent task.
 *
 * @property id Unique identifier for the subtask.
 * @property title Text description of the subtask.
 * @property isCompleted Completion status of the subtask.
 */
@Serializable
data class Subtask(
    val id: String,
    val title: String,
    val isCompleted: Boolean = false
)

/**
 * Core Domain Model representing a To-Do Task item.
 *
 * @property id Unique identifier for the task.
 * @property text Short title or main summary of the task.
 * @property isChecked Status flag indicating if task is completed.
 * @property description Detailed notes or long-form description of the task.
 * @property category Optional primary category (e.g. Work, Personal, Study).
 * @property tags List of flexible organizational tags.
 * @property priority Task priority level (LOW, MEDIUM, HIGH, URGENT).
 * @property dueDate Optional calendar due date.
 * @property reminderSettings Optional notification reminder settings.
 * @property completedAt Instant when task was marked completed.
 * @property subtasks List of child subtasks.
 * @property orderIndex Manual ordering index for list sorting.
 * @property createdAt Timestamp when task was created.
 * @property deletedAt Timestamp when task was moved to Recently Deleted.
 * @property recurrence Schedule for repeating the task itself.
 * @property groupName Optional top-level group theme (e.g., "Learn AI").
 * @property subTopic Optional sub-topic within the group (e.g., "ML", "DL", "NLP").
 */
data class TodoItem(
    val id: Long = 0,
    val text: String,
    val isChecked: Boolean = false,
    val description: String? = null,
    val category: String? = null,
    val tags: List<String> = emptyList(),
    val priority: TodoPriority = TodoPriority.MEDIUM,
    val dueDate: LocalDate? = null,
    val reminderSettings: ReminderSettings? = null,
    val completedAt: Instant? = null,
    val subtasks: List<Subtask> = emptyList(),
    val orderIndex: Int = 0,
    val createdAt: Instant,
    val deletedAt: Instant? = null,
    val recurrence: TodoRecurrence = TodoRecurrence.NONE,
    val groupName: String? = null,
    val subTopic: String? = null
)

/** Calendar repetition pattern for completing and advancing a task. */
enum class TodoRecurrence { NONE, DAILY, WEEKLY }
