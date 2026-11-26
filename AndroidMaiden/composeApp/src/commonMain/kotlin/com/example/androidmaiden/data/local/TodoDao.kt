package com.example.androidmaiden.data.local

import androidx.room.*
import kotlinx.coroutines.flow.*

/** Room storage for tasks and their pending notification changes. */
@Dao
interface TodoDao {
    /** Observes all tasks, including completed and recently deleted rows. */
    @Query("SELECT * FROM todos ORDER BY createdAt DESC")
    fun getAllTodos(): Flow<List<TodoEntity>>

    /** Reads a task by its unique ID. */
    @Query("SELECT * FROM todos WHERE id = :id")
    suspend fun getTodoById(id: Long): TodoEntity?

    /** Finds completed tasks eligible for batch deletion. */
    @Query("SELECT * FROM todos WHERE isChecked = 1 AND deletedAt IS NULL")
    suspend fun getCompletedTodos(): List<TodoEntity>

    /** Inserts a task and returns the assigned row ID. */
    @Insert
    suspend fun insertTodo(todo: TodoEntity): Long

    /** Updates a persisted task. */
    @Update
    suspend fun updateTodo(todo: TodoEntity)

    /** Permanently deletes the row by ID. */
    @Query("DELETE FROM todos WHERE id = :id")
    suspend fun deleteTodoById(id: Long)

    /** Records the newest unscheduled change for the task. */
    @Upsert
    suspend fun saveReminderChange(change: TodoReminderChange)

    /** Observes committed scheduling changes and supplies them again after process restart. */
    @Query("SELECT * FROM todo_reminder_changes ORDER BY taskId")
    fun observeReminderChanges(): Flow<List<TodoReminderChange>>

    /** Acknowledges the change only if its scheduling generation still matches. */
    @Query("DELETE FROM todo_reminder_changes WHERE taskId = :taskId AND revision = :revision AND triggerMillis IS :triggerMillis")
    suspend fun acknowledgeReminderChange(taskId: Long, revision: Long, triggerMillis: Long?)

    /** Inserts a task and its first reminder change atomically. */
    @Transaction
    suspend fun insertWithReminder(todo: TodoEntity): Long {
        val id = insertTodo(todo)
        if (todo.nextReminderAt != null) {
            saveReminderChange(TodoReminderChange(id, todo.reminderRevision, todo.nextReminderAt))
        }
        return id
    }

    /** Applies a task change to the latest row, including any recurring successor. */
    @Transaction
    suspend fun mutate(id: Long, transform: (TodoEntity) -> TodoMutation?) {
        val previous = getTodoById(id) ?: return
        val mutation = transform(previous) ?: return
        storeMutation(previous, mutation.item)
        mutation.successor?.let { insertWithReminder(it) }
    }

    /** Applies a mutation to the completed set found inside the transaction. */
    @Transaction
    suspend fun mutateCompleted(transform: (TodoEntity) -> TodoEntity): List<Long> =
        getCompletedTodos().map { row ->
            storeMutation(row, transform(row))
            row.id
        }

    /** Restores only matching rows from a recent deletion. */
    @Transaction
    suspend fun mutateDeleted(ids: List<Long>, token: String, transform: (TodoEntity) -> TodoEntity) {
        for (id in ids) {
            val row = getTodoById(id) ?: continue
            if (row.deletionToken == token) storeMutation(row, transform(row))
        }
    }

    /** Deletes a trashed row and retains a cancellation request after the row is gone. */
    @Transaction
    suspend fun purgeDeleted(id: Long) {
        val row = getTodoById(id) ?: return
        if (row.deletedAt == null) return
        saveReminderChange(TodoReminderChange(id, row.reminderRevision + 1, null))
        deleteTodoById(id)
    }

    /** Marks an occurrence delivered and records its next repeating reminder, if any. */
    @Transaction
    suspend fun finishReminder(id: Long, revision: Long, trigger: Long, next: Long?) {
        val row = getTodoById(id) ?: return
        if (row.reminderRevision != revision || row.nextReminderAt != trigger) return
        updateTodo(row.copy(nextReminderAt = next))
        if (next != null) saveReminderChange(TodoReminderChange(id, revision, next))
    }

    /** Persists a mutation and queues platform work only when scheduling state changes. */
    private suspend fun storeMutation(previous: TodoEntity, new: TodoEntity) {
        updateTodo(new)
        if (previous.reminderRevision != new.reminderRevision || previous.nextReminderAt != new.nextReminderAt) {
            saveReminderChange(TodoReminderChange(new.id, new.reminderRevision, new.nextReminderAt))
        }
    }
}

/** Atomic update of an occurrence and its optional successor. */
data class TodoMutation(val item: TodoEntity, val successor: TodoEntity? = null)
