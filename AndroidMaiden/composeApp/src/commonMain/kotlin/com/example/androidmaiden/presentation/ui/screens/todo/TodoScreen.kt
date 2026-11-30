package com.example.androidmaiden.presentation.ui.screens.todo

import androidx.compose.runtime.*
import androidx.lifecycle.*
import androidx.lifecycle.compose.*
import com.example.androidmaiden.presentation.ui.adaptive.*
import com.example.androidmaiden.presentation.viewmodel.*

/**
 * The Stateful Entry Point for the Todo screen.
 *
 * @param viewModel ViewModel instance injecting repository and time provider.
 */
@Composable
fun TodoScreen(viewModel: TodoViewModel, taskToOpen: Long? = null, onTaskOpened: () -> Unit = {}) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    LaunchedEffect(taskToOpen) {
        taskToOpen?.let {
            viewModel.openTask(it)
            onTaskOpened()
        }
    }

    val windowSizeClass = LocalWindowSizeClass.current
    val currentTimeMillis = viewModel.currentTimeMillis

    TodoAdaptiveCoordinator(
        windowSizeClass = windowSizeClass,
        uiState = uiState,
        newTodoText = uiState.draft.text,
        newDescription = uiState.draft.description,
        selectedPriority = uiState.draft.priority,
        selectedCategory = uiState.draft.category,
        tagsInput = uiState.draft.tags,
        reminderSettings = uiState.draft.reminder,
        currentTimeMillis = currentTimeMillis,
        onNewTextChanged = viewModel::onNewTextChanged,
        onNewDescriptionChanged = viewModel::onNewDescriptionChanged,
        onGroupNameChanged = viewModel::onGroupNameChanged,
        onSubTopicChanged = viewModel::onSubTopicChanged,
        onPriorityChanged = viewModel::onPriorityChanged,
        onCategoryChanged = viewModel::onCategoryChanged,
        onTagsInputChanged = viewModel::onTagsInputChanged,
        onReminderSettingsChanged = viewModel::onReminderSettingsChanged,
        onSetDefaultReminder = viewModel::onSetDefaultReminder,
        onAddItem = viewModel::addItem,
        onSearchQueryChanged = viewModel::onSearchQueryChanged,
        onViewModeSelected = viewModel::onViewModeSelected,
        onSelectSubTopic = viewModel::onSelectSubTopic,
        onToggleTopicCompleted = viewModel::toggleTopicCompleted,
        onFilterSelected = viewModel::onFilterSelected,
        onSortOrderSelected = viewModel::onSortOrderSelected,
        onToggleChecked = viewModel::toggleChecked,
        onToggleSubtask = viewModel::toggleSubtask,
        onDeleteItem = viewModel::deleteItem,
        onClearCompleted = viewModel::clearCompleted,
        onStartEdit = viewModel::startEdit,
        onCancelEdit = { viewModel.cancelEdit() },
        onUpdateItem = viewModel::updateItem,
        actions = TodoPlanningActions(
            dueDate = viewModel::onDueDateChanged,
            category = viewModel::onCategoryFilterSelected,
            priority = viewModel::onPriorityFilterSelected,
            tag = viewModel::onTagFilterSelected,
            undo = viewModel::undo,
            dismissUndo = viewModel::dismissDeletion,
            restore = viewModel::restore,
            purge = viewModel::purge,
            enableNotifications = viewModel::requestReminderDelivery,
            editDraft = viewModel::onEditDraftChanged
        )
    )
}
