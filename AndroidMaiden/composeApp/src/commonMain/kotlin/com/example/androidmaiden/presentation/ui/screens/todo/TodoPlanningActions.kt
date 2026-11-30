package com.example.androidmaiden.presentation.ui.screens.todo

import com.example.androidmaiden.domain.model.*
import kotlinx.datetime.*

/** Actions for planning, deleted tasks, and reminder settings, with inert defaults for previews. */
data class TodoPlanningActions(
    val dueDate: (LocalDate?) -> Unit = {},
    val category: (String?) -> Unit = {},
    val priority: (TodoPriority?) -> Unit = {},
    val tag: (String) -> Unit = {},
    val undo: (TodoDeletion) -> Unit = {},
    val dismissUndo: (TodoDeletion) -> Unit = {},
    val restore: (TodoItem) -> Unit = {},
    val purge: (TodoItem) -> Unit = {},
    val enableNotifications: () -> Unit = {},
    val editDraft: (Long, TodoEditDraft) -> Unit = { _, _ -> }
)
