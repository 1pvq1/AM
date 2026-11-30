@file:OptIn(ExperimentalTime::class, ExperimentalUuidApi::class)
package com.example.androidmaiden.data.repository

import com.example.androidmaiden.core.experimental.time.*
import com.example.androidmaiden.data.local.*
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.repository.*
import com.example.androidmaiden.domain.usecase.*
import kotlinx.coroutines.flow.*
import kotlinx.datetime.*
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlin.uuid.*

/** Implements task persistence and durable reminder changes with Room. */
class TodoRepositoryImpl(
    private val dao: TodoDao,
    private val time: TimeProvider
) : TodoRepository {
    /** Maps the database stream to task domain values. */
    override fun observeTasks(): Flow<List<TodoItem>> = dao.getAllTodos().map { rows -> rows.map(TodoEntity::toDomain) }

    /** Reads a task by ID for navigation. */
    override suspend fun find(id: Long): TodoItem? = dao.getTodoById(id)?.toDomain()

    /** Validates and persists a new task and its first reminder. */
    override suspend fun add(item: TodoItem): Long {
        validateNewReminder(item.reminderSettings)
        return dao.insertWithReminder(newRow(item))
    }

    /** Merges changed editor fields into the latest row, preserving concurrent checklist progress. */
    override suspend fun edit(original: TodoItem, edited: TodoItem) = dao.mutate(original.id) { row ->
        if (row.deletedAt != null) return@mutate null
        val latest = row.toDomain()
        val due = changed(original.dueDate, edited.dueDate, latest.dueDate)
        val recurrence = changed(original.recurrence, edited.recurrence, latest.recurrence)
        val settings = changed(original.reminderSettings, edited.reminderSettings, latest.reminderSettings)
        if (settings != latest.reminderSettings) validateNewReminder(settings)
        val merged = latest.copy(
            text = changed(original.text, edited.text, latest.text),
            description = changed(original.description, edited.description, latest.description),
            category = changed(original.category, edited.category, latest.category),
            tags = changed(original.tags, edited.tags, latest.tags),
            priority = changed(original.priority, edited.priority, latest.priority),
            dueDate = due,
            recurrence = recurrence,
            reminderSettings = settings,
            subtasks = mergeSteps(original.subtasks, edited.subtasks, latest.subtasks)
        ).validated()
        TodoMutation(reschedule(row, merged))
    }

    /** Applies a parent completion and advances a recurring occurrence at most once. */
    override suspend fun setCompleted(id: Long, completed: Boolean) = dao.mutate(id) { row ->
        if (row.deletedAt != null || row.isChecked == completed) return@mutate null
        val now = time.now()
        val task = row.toDomain().copy(isChecked = completed, completedAt = now.takeIf { completed })
        val next = if (completed && !row.nextOccurrenceCreated) {
            TodoCalendar.nextOccurrence(task, now, TimeZone.currentSystemDefault())
        } else null
        TodoMutation(
            reschedule(row, task).copy(nextOccurrenceCreated = row.nextOccurrenceCreated || next != null),
            next?.let(::newRow)
        )
    }

    /** Sets a checklist step against the latest persisted copy. */
    override suspend fun setStepCompleted(id: Long, stepId: String, completed: Boolean) = dao.mutate(id) { row ->
        if (row.deletedAt != null) return@mutate null
        val task = row.toDomain()
        val steps = task.subtasks.map { if (it.id == stepId) it.copy(isCompleted = completed) else it }
        if (steps == task.subtasks) null else TodoMutation(row.withTask(task.copy(subtasks = steps)))
    }

    /** Moves one task to Recently Deleted and queues cancellation. */
    override suspend fun trash(id: Long): TodoDeletion {
        val token = Uuid.random().toString()
        dao.mutate(id) { row ->
            if (row.deletedAt == null) TodoMutation(trashed(row, token, time.now())) else null
        }
        return TodoDeletion(listOf(id), token)
    }

    /** Moves the completed set to Recently Deleted and queues all cancellations. */
    override suspend fun trashCompleted(): TodoDeletion {
        val token = Uuid.random().toString()
        val now = time.now()
        return TodoDeletion(dao.mutateCompleted { trashed(it, token, now) }, token)
    }

    /** Restores a deleted task and recalculates its next valid reminder. */
    override suspend fun restore(id: Long) = dao.mutate(id) { row ->
        if (row.deletedAt != null) TodoMutation(restored(row)) else null
    }

    /** Restores tasks still tagged by the supplied delete action. */
    override suspend fun undo(deletion: TodoDeletion) =
        dao.mutateDeleted(deletion.ids, deletion.token, ::restored)

    /** Permanently removes a trashed task. */
    override suspend fun purge(id: Long) = dao.purgeDeleted(id)

    /** Creates a storage row with initial scheduling metadata. */
    private fun newRow(task: TodoItem): TodoEntity {
        val validated = task.validated()
        return TodoEntity.fromDomain(validated).copy(
            reminderRevision = 1,
            nextReminderAt = trigger(validated)
        )
    }

    /** Recalculates work when task state or reminder settings change. */
    private fun reschedule(row: TodoEntity, task: TodoItem): TodoEntity {
        val previous = row.toDomain()
        val updated = row.withTask(task)
        return if (previous.reminderSettings != task.reminderSettings || previous.isChecked != task.isChecked ||
            previous.deletedAt != task.deletedAt) {
            updated.copy(reminderRevision = row.reminderRevision + 1, nextReminderAt = trigger(task))
        } else updated
    }

    /** Computes the next trigger for an eligible open task. */
    private fun trigger(task: TodoItem): Long? =
        task.reminderSettings?.takeIf { !task.isChecked && task.deletedAt == null }
            ?.let { TodoCalendar.nextReminder(it, time.now())?.toEpochMilliseconds() }

    /** Adds deletion metadata to the row. */
    private fun trashed(row: TodoEntity, token: String, now: Instant): TodoEntity =
        reschedule(row, row.toDomain().copy(deletedAt = now)).copy(deletionToken = token)

    /** Clears deletion metadata and restores eligible scheduling. */
    private fun restored(row: TodoEntity): TodoEntity =
        reschedule(row, row.toDomain().copy(deletedAt = null)).copy(deletionToken = null)

    /** Applies an editor value only when it changed relative to the editor's baseline. */
    private fun <T> changed(original: T, edited: T, latest: T): T =
        if (original == edited) latest else edited

    /** Merges intentional checklist edits while preserving independent status changes and additions. */
    private fun mergeSteps(original: List<Subtask>, edited: List<Subtask>, latest: List<Subtask>): List<Subtask> {
        if (original == edited) return latest
        val baseline = original.associateBy { it.id }
        val current = latest.associateBy { it.id }
        val editedIds = edited.mapTo(mutableSetOf()) { it.id }
        return edited.mapNotNull { step ->
            val before = baseline[step.id] ?: return@mapNotNull step
            val now = current[step.id] ?: return@mapNotNull null
            step.copy(
                title = changed(before.title, step.title, now.title),
                isCompleted = changed(before.isCompleted, step.isCompleted, now.isCompleted)
            )
        } + latest.filter { it.id !in baseline && it.id !in editedIds }
    }

    /** Rejects a newly selected one-time reminder that has already elapsed. */
    private fun validateNewReminder(settings: ReminderSettings?) {
        require(settings == null || settings.frequency != ReminderFrequency.ONCE || settings.time > time.now()) {
            "Choose a future time for a one-time reminder."
        }
    }

    /** Validates required task fields and captures the reminder's calendar time zone. */
    private fun TodoItem.validated(): TodoItem {
        require(text.isNotBlank()) { "Enter a task title." }
        require(recurrence == TodoRecurrence.NONE || dueDate != null) { "Choose a due date before repeating a task." }
        return copy(
            text = text.trim(),
            tags = tags.map(String::trim).filter(String::isNotEmpty).distinctBy(String::lowercase),
            reminderSettings = reminderSettings?.let {
                it.copy(zoneId = it.zoneId ?: TimeZone.currentSystemDefault().id)
            }
        )
    }
}
