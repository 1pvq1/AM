@file:OptIn(ExperimentalTime::class)
package com.example.androidmaiden.presentation.ui.screens.todo

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.usecase.*
import com.example.androidmaiden.presentation.ui.screens.todo.components.*
import com.example.androidmaiden.presentation.viewmodel.*
import org.jetbrains.compose.ui.tooling.preview.Preview
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Clean Orchestrator Root UI for the Todo screen, delegating layout rendering to modular sub-components.
 *
 * @param isWide Flag indicating if wide layout mode is enabled (tablet/desktop).
 * @param uiState Current reactive [TodoUiState] containing task list and state flags.
 * @param newTodoText Draft text input value.
 * @param newDescription Draft description input value.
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
 * @param onReminderSettingsChanged Draft reminder change callback.
 * @param onSetDefaultReminder Default 10-min reminder action.
 * @param onAddItem Add task action.
 * @param onSearchQueryChanged Search query change callback.
 * @param onViewModeSelected View mode selection callback (LIST vs GROUPS).
 * @param onSelectSubTopic Sub-topic detail page navigation callback.
 * @param onToggleTopicCompleted Batch topic completion toggle callback.
 * @param onFilterSelected Filter mode selection callback.
 * @param onSortOrderSelected Sort criterion selection callback.
 * @param onToggleChecked Task checked state toggle callback.
 * @param onToggleSubtask Subtask checked state toggle callback.
 * @param onDeleteItem Delete task action.
 * @param onClearCompleted Clear completed tasks batch action.
 * @param onStartEdit Open task edit dialog action.
 * @param onCancelEdit Close task edit dialog action.
 * @param onUpdateItem Save updated task action.
 * @param actions Planning, recovery, and notification settings callbacks.
 */
@Composable
fun TodoContent(
    isWide: Boolean,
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
    val contentModifier = if (isWide) {
        Modifier.widthIn(max = 800.dp).fillMaxWidth().fillMaxHeight().padding(horizontal = 24.dp)
    } else {
        Modifier.fillMaxSize()
    }

    var isSearchExpanded by remember { mutableStateOf(uiState.searchQuery.isNotEmpty()) }
    var isChipBarVisible by remember { mutableStateOf(false) }

    val snackbar = remember { SnackbarHostState() }
    val isTrash = uiState.selectedFilter == TodoFilter.TRASH

    LaunchedEffect(uiState.deletion) {
        uiState.deletion?.let { deletion ->
            val result = snackbar.showSnackbar(
                message = if (deletion.ids.size == 1) "Task deleted" else "${deletion.ids.size} tasks deleted",
                actionLabel = "Undo",
                withDismissAction = true,
                duration = SnackbarDuration.Long
            )
            if (result == SnackbarResult.ActionPerformed) actions.undo(deletion) else actions.dismissUndo(deletion)
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = contentModifier,
            contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = if (uiState.deletion == null) 16.dp else 84.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Column {
                    /* 1. Header Bar with Marquee Title, Search Button, View Mode Toggle, and Tool Switch Button */
                    TodoHeaderBar(
                        searchQuery = uiState.searchQuery,
                        onSearchQueryChanged = onSearchQueryChanged,
                        isSearchExpanded = isSearchExpanded,
                        onToggleSearchExpanded = { isSearchExpanded = it },
                        isChipBarVisible = isChipBarVisible,
                        onToggleChipBarVisible = { isChipBarVisible = it },
                        viewMode = uiState.viewMode,
                        onViewModeSelected = onViewModeSelected
                    )

                    /* 2. Collapsible Filter & Sort Chip Bar */
                    TodoCollapsibleFilterBar(
                        isVisible = isChipBarVisible,
                        uiState = uiState,
                        onFilterSelected = onFilterSelected,
                        onSortOrderSelected = onSortOrderSelected,
                        actions = actions
                    )

                    uiState.error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(4.dp)) }

                    /* 3. Task Progress Quick Stats Bar */
                    if (!isTrash) {
                        TodoQuickStatsBar(
                            completedCount = uiState.completedCount,
                            totalCount = uiState.totalCount,
                            onClearCompleted = onClearCompleted
                        )
                    }

                    /* 4. Context-Aware Animated Task Creator Card */
                    if (!isTrash) {
                        TodoTaskCreatorCard(
                            uiState = uiState,
                            newTodoText = newTodoText,
                            newDescription = newDescription,
                            selectedPriority = selectedPriority,
                            selectedCategory = selectedCategory,
                            tagsInput = tagsInput,
                            reminderSettings = reminderSettings,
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
                            actions = actions
                        )
                    }
                }
            }

            /* 5. Group View Mode vs Sub-Topic Dedicated Detail Page vs Standard Task List */
            if (uiState.isLoading) {
                item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            } else if (uiState.selectedSubTopic != null && uiState.selectedGroup != null) {
                item {
                    TodoSubTopicDetailPage(
                        groupName = uiState.selectedGroup,
                        subTopicName = uiState.selectedSubTopic,
                        items = uiState.items,
                        onBack = { onSelectSubTopic(null, null) },
                        onToggleChecked = onToggleChecked,
                        onDeleteItem = onDeleteItem,
                        onStartEdit = onStartEdit,
                        onToggleSubtask = onToggleSubtask
                    )
                }
            } else if (uiState.viewMode == TodoViewMode.GROUPS) {
                if (uiState.groups.isEmpty()) {
                    item {
                        TodoEmptyState(
                            searchQuery = uiState.searchQuery,
                            isTrash = isTrash
                        )
                    }
                } else {
                    items(uiState.groups, key = { it.name }) { group ->
                        TodoGroupCard(
                            group = group,
                            onSelectSubTopic = { groupName, subTopicName ->
                                onSelectSubTopic(groupName, subTopicName)
                            },
                            onToggleTopicCompleted = onToggleTopicCompleted
                        )
                    }
                }
            } else if (uiState.items.isEmpty()) {
                item {
                    TodoEmptyState(
                        searchQuery = uiState.searchQuery,
                        isTrash = isTrash
                    )
                }
            } else {
                items(uiState.items, key = { it.id }) { item ->
                    if (isTrash) {
                        DeletedTodoRow(item, onRestore = { actions.restore(item) }, onPurge = { actions.purge(item) })
                    } else {
                        TodoListItem(
                            item = item,
                            onCheckedChange = { checked -> onToggleChecked(item, checked) },
                            onDelete = { onDeleteItem(item) },
                            onEdit = { onStartEdit(item) },
                            onToggleSubtask = { subtaskId, isCompleted ->
                                onToggleSubtask(item, subtaskId, isCompleted)
                            }
                        )
                    }
                }
            }
        }
        SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
    }

    /* 6. Edit Task Dialog */
    val editing = uiState.itemToEdit
    val editorDraft = uiState.editDraft
    if (editing != null && editorDraft != null) {
        EditTodoDialog(
            item = editing,
            draft = editorDraft,
            onDraftChanged = { actions.editDraft(editing.id, it) },
            currentTimeMillis = currentTimeMillis,
            onDismiss = { onCancelEdit(editing) },
            onSave = onUpdateItem,
            isSaving = uiState.isSaving,
            saveError = uiState.error,
            delivery = uiState.reminderDelivery,
            onEnableNotifications = actions.enableNotifications
        )
    }
}

/**
 * Preview for [TodoContent] stateless screen layout.
 */
@Preview
@Composable
fun TodoContentPreview() {
    MaterialTheme {
        TodoContent(
            isWide = false,
            uiState = TodoUiState(
                items = listOf(
                    TodoItem(id = 1L, text = "Design MVVM & Clean Architecture", description = "Create UseCases", isChecked = false, category = "Work", tags = listOf("android"), priority = TodoPriority.HIGH, createdAt = Instant.fromEpochMilliseconds(0)),
                    TodoItem(id = 2L, text = "Implement Compose previews", description = null, isChecked = true, category = "Study", priority = TodoPriority.MEDIUM, createdAt = Instant.fromEpochMilliseconds(0))
                ),
                totalCount = 2,
                completedCount = 1
            ),
            newTodoText = "",
            newDescription = "",
            selectedPriority = TodoPriority.MEDIUM,
            selectedCategory = null,
            tagsInput = "",
            reminderSettings = null,
            currentTimeMillis = 0L,
            onNewTextChanged = {},
            onNewDescriptionChanged = {},
            onPriorityChanged = {},
            onCategoryChanged = {},
            onTagsInputChanged = {},
            onReminderSettingsChanged = {},
            onSetDefaultReminder = {},
            onAddItem = {},
            onSearchQueryChanged = {},
            onFilterSelected = {},
            onSortOrderSelected = {},
            onToggleChecked = { _, _ -> },
            onToggleSubtask = { _, _, _ -> },
            onDeleteItem = {},
            onClearCompleted = {},
            onStartEdit = {},
            onCancelEdit = {},
            onUpdateItem = {}
        )
    }
}
