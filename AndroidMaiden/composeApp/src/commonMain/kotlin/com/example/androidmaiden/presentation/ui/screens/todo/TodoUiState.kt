package com.example.androidmaiden.presentation.ui.screens.todo

import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.domain.usecase.*
import kotlinx.datetime.*

/** Editable quick-add fields. */
data class TodoDraft(
    val text: String = "",
    val description: String = "",
    val priority: TodoPriority = TodoPriority.MEDIUM,
    val category: String? = null,
    val tags: String = "",
    val dueDate: LocalDate? = null,
    val reminder: ReminderSettings? = null,
    val groupName: String? = null,
    val subTopic: String? = null
)

/** Screen state combining task results with query, editor, grouping, and feedback state. */
data class TodoUiState(
    val items: List<TodoItem> = emptyList(),
    val groups: List<TodoGroup> = emptyList(),
    val viewMode: TodoViewMode = TodoViewMode.LIST,
    val selectedGroup: String? = null,
    val selectedSubTopic: String? = null,
    val query: TodoQuery = TodoQuery(),
    val draft: TodoDraft = TodoDraft(),
    val today: LocalDate = LocalDate(1970, 1, 1),
    val categories: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val itemToEdit: TodoItem? = null,
    val editDraft: TodoEditDraft? = null,
    val totalCount: Int = 0,
    val completedCount: Int = 0,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val error: String? = null,
    val deletion: TodoDeletion? = null,
    val reminderDelivery: TodoReminderDelivery = TodoReminderDelivery.UNSUPPORTED
) {
    val searchQuery get() = query.search
    val selectedFilter get() = query.filter
    val sortOrder get() = query.sort
}

/** Independent summary for the home panel. */
data class TodoHomeState(
    val items: List<TodoItem> = emptyList(),
    val totalCount: Int = 0,
    val completedCount: Int = 0,
    val isLoading: Boolean = true,
    val error: String? = null
)
