@file:OptIn(ExperimentalTime::class)
package com.example.androidmaiden.presentation.ui.screens.todo

import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.usecase.*
import com.example.androidmaiden.presentation.ui.adaptive.*
import com.example.androidmaiden.presentation.ui.theme.*
import com.example.androidmaiden.presentation.ui.theme.core.*
import com.example.androidmaiden.presentation.viewmodel.*
import org.jetbrains.compose.ui.tooling.preview.Preview
import kotlin.time.*

/**
 * The Adaptive Coordinator for the Todo screen, adapting layouts based on screen window size class.
 *
 * @param windowSizeClass Window size class configuration.
 * @param uiState Reactive UI state.
 * @param newTodoText Draft text input string.
 * @param newDescription Draft description input string.
 * @param selectedPriority Draft priority selection.
 * @param selectedCategory Draft category string.
 * @param tagsInput Draft tags string.
 * @param reminderSettings Draft reminder settings.
 * @param currentTimeMillis Current system time timestamp.
 * @param onNewTextChanged Draft text change callback.
 * @param onNewDescriptionChanged Draft description change callback.
 * @param onGroupNameChanged Draft group name change callback.
 * @param onSubTopicChanged Draft sub-topic change callback.
 * @param onPriorityChanged Draft priority change callback.
 * @param onCategoryChanged Draft category change callback.
 * @param onTagsInputChanged Draft tags string change callback.
 * @param onReminderSettingsChanged Draft reminder settings change callback.
 * @param onSetDefaultReminder Default 10-minute reminder action.
 * @param onAddItem Add task action.
 * @param onSearchQueryChanged Search query change callback.
 * @param onViewModeSelected View mode selection callback (LIST vs GROUPS).
 * @param onSelectSubTopic Sub-topic detail page navigation callback.
 * @param onToggleTopicCompleted Batch topic completion toggle callback.
 * @param onFilterSelected Filter mode selection callback.
 * @param onSortOrderSelected Sort order selection callback.
 * @param onToggleChecked Toggle checked status action.
 * @param onToggleSubtask Toggle subtask status action.
 * @param onDeleteItem Delete task action.
 * @param onClearCompleted Clear completed tasks batch action.
 * @param onStartEdit Open task edit dialog action.
 * @param onCancelEdit Close task edit dialog action.
 * @param onUpdateItem Save updated task action.
 * @param actions Planning, recovery, and notification settings callbacks.
 */
@Composable
fun TodoAdaptiveCoordinator(
    windowSizeClass: WindowSizeClass,
    uiState: TodoUiState,
    newTodoText: String,
    newDescription: String,
    selectedPriority: TodoPriority,
    selectedCategory: String?,
    tagsInput: String,
    reminderSettings: ReminderSettings?,
    currentTimeMillis: Long,
    onNewTextChanged: (String) -> Unit,
    onNewDescriptionChanged: (String) -> Unit,
    onGroupNameChanged: (String?) -> Unit = {},
    onSubTopicChanged: (String?) -> Unit = {},
    onPriorityChanged: (TodoPriority) -> Unit,
    onCategoryChanged: (String?) -> Unit,
    onTagsInputChanged: (String) -> Unit,
    onReminderSettingsChanged: (ReminderSettings?) -> Unit,
    onSetDefaultReminder: () -> Unit,
    onAddItem: () -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onViewModeSelected: (TodoViewMode) -> Unit = {},
    onSelectSubTopic: (groupName: String?, subTopicName: String?) -> Unit = { _, _ -> },
    onToggleTopicCompleted: (groupName: String, subTopicName: String, isCompleted: Boolean) -> Unit = { _, _, _ -> },
    onFilterSelected: (TodoFilter) -> Unit,
    onSortOrderSelected: (TodoSortOrder) -> Unit,
    onToggleChecked: (TodoItem, Boolean) -> Unit,
    onToggleSubtask: (TodoItem, String, Boolean) -> Unit,
    onDeleteItem: (TodoItem) -> Unit,
    onClearCompleted: () -> Unit,
    onStartEdit: (TodoItem) -> Unit,
    onCancelEdit: (TodoItem) -> Unit,
    onUpdateItem: (TodoItem) -> Unit,
    actions: TodoPlanningActions = TodoPlanningActions()
) {
    val isWide = windowSizeClass.widthCategory != WindowSizeCategory.Compact

    TodoContent(
        isWide = isWide,
        uiState = uiState,
        newTodoText = newTodoText,
        newDescription = newDescription,
        selectedPriority = selectedPriority,
        selectedCategory = selectedCategory,
        tagsInput = tagsInput,
        reminderSettings = reminderSettings,
        currentTimeMillis = currentTimeMillis,
        onNewTextChanged = onNewTextChanged,
        onNewDescriptionChanged = onNewDescriptionChanged,
        onGroupNameChanged = onGroupNameChanged,
        onSubTopicChanged = onSubTopicChanged,
        onPriorityChanged = onPriorityChanged,
        onCategoryChanged = onCategoryChanged,
        onTagsInputChanged = onTagsInputChanged,
        onReminderSettingsChanged = onReminderSettingsChanged,
        onSetDefaultReminder = onSetDefaultReminder,
        onAddItem = onAddItem,
        onSearchQueryChanged = onSearchQueryChanged,
        onViewModeSelected = onViewModeSelected,
        onSelectSubTopic = onSelectSubTopic,
        onToggleTopicCompleted = onToggleTopicCompleted,
        onFilterSelected = onFilterSelected,
        onSortOrderSelected = onSortOrderSelected,
        onToggleChecked = onToggleChecked,
        onToggleSubtask = onToggleSubtask,
        onDeleteItem = onDeleteItem,
        onClearCompleted = onClearCompleted,
        onStartEdit = onStartEdit,
        onCancelEdit = onCancelEdit,
        onUpdateItem = onUpdateItem,
        actions = actions
    )
}

/* Visual comparison previews across three size classes. */

/**
 * Visual Preview 1: Smartphone / Mobile (Compact Viewport Size Class).
 */
@Preview(name = "1. Smartphone (Compact)", widthDp = 360, heightDp = 800, showBackground = true)
@Composable
fun TodoAdaptiveCoordinatorCompactPreview() {
    AppTheme(
        themeType = AppThemeType.DEFAULT,
        themeMode = ThemeMode.LIGHT,
        useDynamicColor = false,
        buttonDisplayStyle = ButtonDisplayStyle.ICON_AND_TEXT
    ) {
        Surface {
            TodoAdaptiveCoordinatorPreviewHelper(WindowSizeCategory.Compact)
        }
    }
}

/**
 * Visual Preview 2: Foldable / Extended (Medium Viewport Size Class).
 */
@Preview(name = "2. Foldable / Extended (Medium)", widthDp = 700, heightDp = 900, showBackground = true)
@Composable
fun TodoAdaptiveCoordinatorMediumPreview() {
    AppTheme(
        themeType = AppThemeType.DEFAULT,
        themeMode = ThemeMode.DARK,
        useDynamicColor = false,
        buttonDisplayStyle = ButtonDisplayStyle.ICON_AND_TEXT
    ) {
        Surface {
            TodoAdaptiveCoordinatorPreviewHelper(WindowSizeCategory.Medium)
        }
    }
}

/**
 * Visual Preview 3: Tablet / Desktop Wide Screen (Expanded Viewport Size Class).
 */
@Preview(name = "3. Wide Screen (Expanded)", widthDp = 1200, heightDp = 800, showBackground = true)
@Composable
fun TodoAdaptiveCoordinatorExpandedPreview() {
    AppTheme(
        themeType = AppThemeType.DEFAULT,
        themeMode = ThemeMode.DARK,
        useDynamicColor = false,
        buttonDisplayStyle = ButtonDisplayStyle.ICON_AND_TEXT
    ) {
        Surface {
            TodoAdaptiveCoordinatorPreviewHelper(WindowSizeCategory.Expanded)
        }
    }
}

@Composable
private fun TodoAdaptiveCoordinatorPreviewHelper(widthCategory: WindowSizeCategory) {
    val sampleTodos = listOf(
        TodoItem(id = 1L, text = "Buy milk", description = "Whole milk", isChecked = false, createdAt = Instant.fromEpochMilliseconds(0)),
        TodoItem(id = 2L, text = "Learn Compose", description = null, isChecked = true, category = "Study", priority = TodoPriority.HIGH, createdAt = Instant.fromEpochMilliseconds(0))
    )
    TodoAdaptiveCoordinator(
        windowSizeClass = WindowSizeClass(widthCategory, WindowSizeCategory.Medium),
        uiState = TodoUiState(items = sampleTodos, totalCount = 2, completedCount = 1),
        newTodoText = "",
        newDescription = "",
        selectedPriority = TodoPriority.MEDIUM,
        selectedCategory = null,
        tagsInput = "",
        reminderSettings = null,
        currentTimeMillis = 0L,
        onNewTextChanged = { },
        onNewDescriptionChanged = { },
        onPriorityChanged = { },
        onCategoryChanged = { },
        onTagsInputChanged = { },
        onReminderSettingsChanged = { },
        onSetDefaultReminder = { },
        onAddItem = { },
        onSearchQueryChanged = { },
        onFilterSelected = { },
        onSortOrderSelected = { },
        onToggleChecked = { _, _ -> },
        onToggleSubtask = { _, _, _ -> },
        onDeleteItem = { },
        onClearCompleted = { },
        onStartEdit = { },
        onCancelEdit = { },
        onUpdateItem = { }
    )
}
