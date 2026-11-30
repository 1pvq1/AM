@file:OptIn(ExperimentalTime::class)
package com.example.androidmaiden.data.local

import androidx.room.*
import com.example.androidmaiden.domain.model.*
import kotlinx.datetime.*
import kotlinx.serialization.*
import kotlinx.serialization.json.*
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Room row for the task and its reminder lifecycle.
 *
 * Legacy fields retain their original epoch due date and delimited tag and checklist text
 * so older data can be recovered when a delimiter cannot be resolved unambiguously.
 */
@Entity(tableName = "todos")
data class TodoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val isChecked: Boolean,
    val description: String? = null,
    val category: String? = null,
    val tagsString: String? = null,
    val priority: String = TodoPriority.MEDIUM.name,
    val dueDate: Long? = null,
    val reminderTime: Long? = null,
    val reminderFrequency: String? = null,
    val completedAt: Long? = null,
    val subtasksRaw: String? = null,
    val orderIndex: Int = 0,
    val createdAt: Long = 0L,
    val dueDay: String? = null,
    val tagsJson: String? = null,
    val stepsJson: String? = null,
    val reminderZone: String? = null,
    val deletedAt: Long? = null,
    val deletionToken: String? = null,
    @ColumnInfo(defaultValue = "'NONE'") val recurrence: String = TodoRecurrence.NONE.name,
    @ColumnInfo(defaultValue = "0") val nextOccurrenceCreated: Boolean = false,
    @ColumnInfo(defaultValue = "0") val reminderRevision: Long = 0,
    val nextReminderAt: Long? = null,
    val groupName: String? = null,
    val subTopic: String? = null
) {
    /** Converts persisted task fields into domain values. */
    fun toDomain(): TodoItem = TodoItem(
        id = id,
        text = text,
        isChecked = isChecked,
        description = description,
        category = category,
        tags = decode(tagsJson) ?: TodoLegacyFields.tags(tagsString),
        priority = TodoPriority.entries.firstOrNull { it.name == priority } ?: TodoPriority.MEDIUM,
        dueDate = dueDay?.let(LocalDate::parse),
        reminderSettings = reminderTime?.let {
            ReminderSettings(
                Instant.fromEpochMilliseconds(it),
                ReminderFrequency.entries.firstOrNull { entry -> entry.name == reminderFrequency } ?: ReminderFrequency.ONCE,
                reminderZone
            )
        },
        completedAt = completedAt?.let(Instant::fromEpochMilliseconds),
        subtasks = decode(stepsJson) ?: TodoLegacyFields.steps(subtasksRaw),
        orderIndex = orderIndex,
        createdAt = Instant.fromEpochMilliseconds(createdAt),
        deletedAt = deletedAt?.let(Instant::fromEpochMilliseconds),
        recurrence = TodoRecurrence.entries.firstOrNull { it.name == recurrence } ?: TodoRecurrence.NONE,
        groupName = groupName,
        subTopic = subTopic
    )

    /** Copies edited task fields while preserving raw legacy values and lifecycle metadata. */
    fun withTask(item: TodoItem): TodoEntity = copy(
        text = item.text,
        isChecked = item.isChecked,
        description = item.description,
        category = item.category,
        priority = item.priority.name,
        reminderTime = item.reminderSettings?.time?.toEpochMilliseconds(),
        reminderFrequency = item.reminderSettings?.frequency?.name,
        completedAt = item.completedAt?.toEpochMilliseconds(),
        orderIndex = item.orderIndex,
        createdAt = item.createdAt.toEpochMilliseconds(),
        dueDay = item.dueDate?.toString(),
        tagsJson = Json.encodeToString(item.tags),
        stepsJson = Json.encodeToString(item.subtasks),
        reminderZone = item.reminderSettings?.zoneId,
        deletedAt = item.deletedAt?.toEpochMilliseconds(),
        recurrence = item.recurrence.name,
        groupName = item.groupName,
        subTopic = item.subTopic
    )

    companion object {
        /** Creates a new Room row from the domain model. */
        fun fromDomain(item: TodoItem): TodoEntity =
            TodoEntity(id = item.id, text = item.text, isChecked = item.isChecked).withTask(item)

        /** Decodes a structured field or allows recovery from its original value. */
        private inline fun <reified T> decode(raw: String?): T? =
            raw?.let { runCatching { Json.decodeFromString<T>(it) }.getOrNull() }
    }
}
