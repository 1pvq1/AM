@file:OptIn(ExperimentalTime::class)
package com.example.androidmaiden.presentation.viewmodel

import com.example.androidmaiden.domain.model.*
import kotlinx.datetime.LocalDate
import kotlin.time.ExperimentalTime

/** Unsaved task editor fields kept separately from the original task snapshot. */
data class TodoEditDraft(
    val text: String,
    val description: String,
    val category: String,
    val tags: String,
    val priority: TodoPriority,
    val dueDate: LocalDate?,
    val recurrence: TodoRecurrence,
    val reminder: ReminderSettings?,
    val steps: List<Subtask>
) {
    /** Builds the edited task while retaining fields controlled by task commands. */
    fun applyTo(original: TodoItem): TodoItem = original.copy(
        text = text,
        description = description.trim().ifEmpty { null },
        category = category.trim().ifEmpty { null },
        tags = tags.split(',').map(String::trim).filter(String::isNotEmpty),
        priority = priority,
        dueDate = dueDate,
        recurrence = recurrence,
        reminderSettings = reminder,
        subtasks = steps
    )

    companion object {
        /** Copies editable fields from the loaded task. */
        fun from(item: TodoItem): TodoEditDraft = TodoEditDraft(
            text = item.text,
            description = item.description.orEmpty(),
            category = item.category.orEmpty(),
            tags = item.tags.joinToString(", "),
            priority = item.priority,
            dueDate = item.dueDate,
            recurrence = item.recurrence,
            reminder = item.reminderSettings,
            steps = item.subtasks
        )
    }
}
