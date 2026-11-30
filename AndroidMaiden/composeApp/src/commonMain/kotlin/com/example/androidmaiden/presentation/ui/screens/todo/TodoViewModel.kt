@file:OptIn(ExperimentalTime::class, ExperimentalCoroutinesApi::class)
package com.example.androidmaiden.presentation.ui.screens.todo

import androidx.lifecycle.*
import com.example.androidmaiden.core.experimental.time.*
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.repository.*
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.domain.usecase.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.*
import kotlinx.datetime.*
import kotlin.time.ExperimentalTime

/** Coordinates task queries, editable drafts, and coroutine-based task commands. */
class TodoViewModel(
    private val repository: TodoRepository,
    private val tasks: GetTodosUseCase,
    private val time: TimeProvider,
    private val scheduler: TodoReminderScheduler
) : ViewModel() {
    private val inputs = MutableStateFlow(TodoUiState())
    private val clockRefresh = MutableStateFlow(0)
    private val commands = Mutex()

    val currentTimeMillis: Long get() = time.nowMillis()

    private val taskRows = tasks.observe().map { TodoRows(it, loading = false) }
        .retryWhen { cause, _ ->
            if (cause is CancellationException) throw cause
            emit(TodoRows(loading = false, error = "Couldn't load tasks. Retrying…"))
            delay(3_000)
            true
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodoRows())

    private val calendar = clockRefresh.flatMapLatest {
        flow {
            while (currentCoroutineContext().isActive) {
                val zone = TimeZone.currentSystemDefault()
                val now = time.now()
                val today = now.toLocalDateTime(zone).date
                emit(today)
                val midnight = today.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone)
                delay((midnight.toEpochMilliseconds() - now.toEpochMilliseconds()).coerceIn(1, 30_000))
            }
        }
    }.distinctUntilChanged()

    /** Screen results use one consistent snapshot for list, counts, and available filters. */
    val uiState: StateFlow<TodoUiState> =
        combine(taskRows, inputs, calendar, scheduler.delivery) { rows, input, today, delivery ->
            val visible = rows.items.filter { it.deletedAt == null }
            val groupsList = tasks.group(rows.items)
            input.copy(
                items = tasks.filter(rows.items, input.query, today),
                groups = groupsList,
                today = today,
                categories = rows.items.mapNotNull { it.category }.distinctBy(String::lowercase).sorted(),
                tags = rows.items.flatMap { it.tags }.distinctBy(String::lowercase).sorted(),
                totalCount = visible.size,
                completedCount = visible.count { it.isChecked },
                isLoading = rows.loading,
                error = input.error ?: rows.error,
                reminderDelivery = delivery
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodoUiState(isLoading = true))

    /** Home uses an independent query and receives errors from task writes. */
    val homeState: StateFlow<TodoHomeState> = combine(taskRows, calendar, inputs) { rows, today, input ->
        val visible = rows.items.filter { it.deletedAt == null }
        TodoHomeState(tasks.home(rows.items, today), visible.size, visible.count { it.isChecked }, rows.loading, input.error ?: rows.error)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodoHomeState())

    /** Refreshes date-based views and reminder availability when the screen resumes. */
    fun refresh() {
        clockRefresh.update { it + 1 }
        scheduler.refreshDelivery()
    }

    /** Opens notification permission settings. */
    fun requestReminderDelivery() = scheduler.requestDelivery()

    /** Updates the draft title. */
    fun onNewTextChanged(text: String) = changeDraft { it.copy(text = text) }

    /** Updates the draft notes. */
    fun onNewDescriptionChanged(description: String) = changeDraft { it.copy(description = description) }

    /** Updates draft group theme string. */
    fun onGroupNameChanged(groupName: String?) = changeDraft { it.copy(groupName = groupName) }

    /** Updates draft sub-topic string. */
    fun onSubTopicChanged(subTopic: String?) = changeDraft { it.copy(subTopic = subTopic) }

    /** Updates the draft priority. */
    fun onPriorityChanged(priority: TodoPriority) = changeDraft { it.copy(priority = priority) }

    /** Updates the draft category. */
    fun onCategoryChanged(category: String?) = changeDraft { it.copy(category = category) }

    /** Updates comma-separated draft tags. */
    fun onTagsInputChanged(tags: String) = changeDraft { it.copy(tags = tags) }

    /** Sets or clears the draft's calendar due date. */
    fun onDueDateChanged(date: LocalDate?) = changeDraft { it.copy(dueDate = date) }

    /** Sets or clears the draft's reminder settings. */
    fun onReminderSettingsChanged(settings: ReminderSettings?) = changeDraft { it.copy(reminder = settings) }

    /** Sets the existing ten-minute reminder shortcut. */
    fun onSetDefaultReminder() = onReminderSettingsChanged(ReminderSettings(time.nowPlus(600_000), ReminderFrequency.ONCE))

    /** Updates the search keyword. */
    fun onSearchQueryChanged(query: String) = changeQuery { it.copy(search = query) }

    /** Toggles view mode between LIST and GROUPS. */
    fun onViewModeSelected(mode: TodoViewMode) {
        inputs.update { it.copy(viewMode = mode) }
    }

    /** Navigates into a sub-topic's dedicated task page or returns to group overview. */
    fun onSelectSubTopic(groupName: String?, subTopicName: String?) {
        inputs.update {
            it.copy(
                selectedGroup = groupName,
                selectedSubTopic = subTopicName
            )
        }
        changeQuery {
            it.copy(
                groupName = groupName,
                subTopic = subTopicName
            )
        }
    }

    /** Batch updates all tasks belonging to a specific topic within a group. */
    fun toggleTopicCompleted(groupName: String, subTopicName: String, completed: Boolean) {
        val targetTasks = uiState.value.items.filter {
            it.deletedAt == null &&
            it.groupName.equals(groupName, ignoreCase = true) &&
            it.subTopic.equals(subTopicName, ignoreCase = true) &&
            it.isChecked != completed
        }
        if (targetTasks.isEmpty()) return
        act("Couldn't update topic tasks.") {
            targetTasks.forEach { item ->
                repository.setCompleted(item.id, completed)
            }
        }
    }

    /** Selects a built-in task view and clears unrelated filters when opening Trash. */
    fun onFilterSelected(filter: TodoFilter) = changeQuery {
        if (filter == TodoFilter.TRASH || it.filter == TodoFilter.TRASH) TodoQuery(filter = filter) else it.copy(filter = filter)
    }

    /** Applies the category filter. */
    fun onCategoryFilterSelected(category: String?) = changeQuery { it.copy(category = category) }

    /** Applies the priority filter. */
    fun onPriorityFilterSelected(priority: TodoPriority?) = changeQuery { it.copy(priority = priority) }

    /** Adds or removes one tag from the set of required tags. */
    fun onTagFilterSelected(tag: String) = changeQuery {
        val selected = it.tags.firstOrNull { value -> value.equals(tag, ignoreCase = true) }
        it.copy(tags = if (selected == null) it.tags + tag else it.tags - selected)
    }

    /** Changes the ordering for the current task view. */
    fun onSortOrderSelected(sortOrder: TodoSortOrder) = changeQuery { it.copy(sort = sortOrder) }

    /** Saves a quick-add draft and clears it only after a successful write. */
    fun addItem() {
        val draft = inputs.value.draft
        if (draft.text.isBlank() || inputs.value.isSaving) return
        inputs.update { it.copy(isSaving = true, error = null) }
        act("Couldn't add task.", saving = true) {
            repository.add(
                TodoItem(
                    text = draft.text,
                    description = draft.description.trim().ifEmpty { null },
                    category = draft.category?.trim()?.ifEmpty { null },
                    tags = draft.tags.split(','),
                    priority = draft.priority,
                    dueDate = draft.dueDate,
                    reminderSettings = draft.reminder,
                    createdAt = time.now(),
                    groupName = draft.groupName?.trim()?.ifEmpty { null },
                    subTopic = draft.subTopic?.trim()?.ifEmpty { null }
                )
            )
            inputs.update { if (it.draft == draft) it.copy(draft = TodoDraft()) else it }
        }
    }

    /** Changes one checklist step while leaving parent completion under user control. */
    fun toggleSubtask(item: TodoItem, subtaskId: String, completed: Boolean) = act("Couldn't update checklist.") {
        repository.setStepCompleted(item.id, subtaskId, completed)
    }

    /** Saves editor fields against the baseline loaded when the editor opened. */
    fun updateItem(item: TodoItem) {
        val original = inputs.value.itemToEdit ?: return
        if (original.id != item.id || inputs.value.isSaving) return
        inputs.update { it.copy(isSaving = true, error = null) }
        act("Couldn't save task.", saving = true) {
            repository.edit(original, item)
            inputs.update { if (it.itemToEdit == original) it.copy(itemToEdit = null, editDraft = null, error = null) else it }
        }
    }

    /** Completes or reopens the parent task. */
    fun toggleChecked(item: TodoItem, checked: Boolean) = act("Couldn't update task.") {
        repository.setCompleted(item.id, checked)
    }

    /** Moves one task to Recently Deleted. */
    fun deleteItem(item: TodoItem) = act("Couldn't delete task.") {
        val deletion = repository.trash(item.id)
        inputs.update { it.copy(deletion = deletion) }
    }

    /** Moves completed tasks to Recently Deleted and offers batch undo. */
    fun clearCompleted() = act("Couldn't clear completed tasks.") {
        val deletion = repository.trashCompleted()
        if (deletion.ids.isNotEmpty()) inputs.update { it.copy(deletion = deletion) }
    }

    /** Restores the tasks covered by the current snackbar action. */
    fun undo(deletion: TodoDeletion) = act("Couldn't undo deletion.") {
        repository.undo(deletion)
        dismissDeletion(deletion)
    }

    /** Clears the undo action if it is still the latest one. */
    fun dismissDeletion(deletion: TodoDeletion) {
        inputs.update { if (it.deletion == deletion) it.copy(deletion = null) else it }
    }

    /** Restores one task from the trash view. */
    fun restore(item: TodoItem) = act("Couldn't restore task.") { repository.restore(item.id) }

    /** Permanently removes a task after UI confirmation. */
    fun purge(item: TodoItem) = act("Couldn't delete task permanently.") { repository.purge(item.id) }

    /** Opens the editor with an immutable baseline for concurrent edits. */
    fun startEdit(item: TodoItem) {
        inputs.update { it.copy(itemToEdit = item, editDraft = TodoEditDraft.from(item), error = null) }
    }

    /** Stores the current editor draft for the matching task across recompositions and recreation. */
    fun onEditDraftChanged(itemId: Long, draft: TodoEditDraft) {
        inputs.update { if (it.itemToEdit?.id == itemId) it.copy(editDraft = draft) else it }
    }

    /** Opens a notification's task by ID, even when it is outside the current filters. */
    suspend fun openTask(id: Long) {
        try {
            val item = repository.find(id)
            if (item != null && item.deletedAt == null) startEdit(item)
            else inputs.update { it.copy(error = "This task is no longer available.") }
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            inputs.update { it.copy(error = "Couldn't open task.") }
        }
    }

    /** Closes the editor. */
    fun cancelEdit() {
        inputs.update { it.copy(itemToEdit = null, editDraft = null, error = null) }
    }

    /** Applies a single draft change. */
    private fun changeDraft(update: (TodoDraft) -> TodoDraft) {
        inputs.update { it.copy(draft = update(it.draft)) }
    }

    /** Applies a single query change. */
    private fun changeQuery(update: (TodoQuery) -> TodoQuery) {
        inputs.update { it.copy(query = update(it.query)) }
    }

    /** Serializes user commands and reports errors while retaining the original draft. */
    private fun act(message: String, saving: Boolean = false, action: suspend () -> Unit) {
        viewModelScope.launch {
            commands.withLock {
                try {
                    action()
                } catch (failure: Exception) {
                    if (failure is CancellationException) throw failure
                    inputs.update { it.copy(error = (failure as? IllegalArgumentException)?.message ?: message) }
                } finally {
                    if (saving) inputs.update { it.copy(isSaving = false) }
                }
            }
        }
    }

    /** Task stream snapshot with loading or recoverable read failure. */
    private data class TodoRows(val items: List<TodoItem> = emptyList(), val loading: Boolean = true, val error: String? = null)
}
