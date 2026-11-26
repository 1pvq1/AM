package com.example.androidmaiden.domain.repository

import com.example.androidmaiden.domain.model.*
import kotlinx.coroutines.flow.*

/** Persistence boundary for task queries and transactional commands. */
interface TodoRepository {
    /** Observes active, completed, and recently deleted tasks. */
    fun observeTasks(): Flow<List<TodoItem>>

    /** Reads a task by its stable ID. */
    suspend fun find(id: Long): TodoItem?

    /** Inserts a task and records its reminder scheduling change. */
    suspend fun add(item: TodoItem): Long

    /** Applies an edit to the latest persisted task and preserves concurrent progress. */
    suspend fun edit(original: TodoItem, edited: TodoItem)

    /** Changes the parent status and creates a successor when a recurring task completes. */
    suspend fun setCompleted(id: Long, completed: Boolean)

    /** Sets a single checklist step's status without changing the parent. */
    suspend fun setStepCompleted(id: Long, stepId: String, completed: Boolean)

    /** Moves one task to Recently Deleted and returns a token for undo. */
    suspend fun trash(id: Long): TodoDeletion

    /** Moves completed tasks to Recently Deleted as a single operation. */
    suspend fun trashCompleted(): TodoDeletion

    /** Restores one task from Recently Deleted. */
    suspend fun restore(id: Long)

    /** Restores only the rows still associated with the original deletion. */
    suspend fun undo(deletion: TodoDeletion)

    /** Permanently removes a task that is already in Recently Deleted. */
    suspend fun purge(id: Long)
}
