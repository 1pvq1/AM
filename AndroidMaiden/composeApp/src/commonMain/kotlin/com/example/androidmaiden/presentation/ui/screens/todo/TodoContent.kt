@file:OptIn(ExperimentalTime::class)
package com.example.androidmaiden.presentation.ui.screens.todo

import androidx.compose.foundation.*
import androidx.compose.foundation.text.*
import androidx.compose.ui.text.input.*
import com.example.androidmaiden.domain.service.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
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
 * The Stateless UI for the Todo screen, presenting tasks list, search, filter chips, stats, draft entry, and edit dialog.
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
 * @param onPriorityChanged Draft priority change callback.
 * @param onCategoryChanged Draft category change callback.
 * @param onTagsInputChanged Draft tags string change callback.
 * @param onReminderSettingsChanged Draft reminder change callback.
 * @param onSetDefaultReminder Default 10-min reminder action.
 * @param onAddItem Add task action.
 * @param onSearchQueryChanged Search query change callback.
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
    onPriorityChanged: (TodoPriority) -> Unit,
    onCategoryChanged: (String?) -> Unit,
    onTagsInputChanged: (String) -> Unit,
    onReminderSettingsChanged: (ReminderSettings?) -> Unit,
    onSetDefaultReminder: () -> Unit,
    onAddItem: () -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onFilterSelected: (TodoFilter) -> Unit,
    onSortOrderSelected: (TodoSortOrder) -> Unit,
    onToggleChecked: (TodoItem, Boolean) -> Unit,
    onToggleSubtask: (TodoItem, String, Boolean) -> Unit,
    onDeleteItem: (TodoItem) -> Unit,
    onClearCompleted: () -> Unit,
    onStartEdit: (TodoItem) -> Unit,
    onCancelEdit: () -> Unit,
    onUpdateItem: (TodoItem) -> Unit,
    actions: TodoPlanningActions = TodoPlanningActions()
) {
    val contentModifier = if (isWide) {
        Modifier.widthIn(max = 800.dp).fillMaxWidth().fillMaxHeight().padding(horizontal = 24.dp)
    } else {
        Modifier.fillMaxSize()
    }

    var isDraftExpanded by remember { mutableStateOf(false) }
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
                    Text(
                        text = "Tasks & Reminders",
                        style = MaterialTheme.typography.headlineLarge,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    /* Search tasks. */
                    OutlinedTextField(
                        value = uiState.searchQuery,
                        onValueChange = onSearchQueryChanged,
                        placeholder = { Text("Search tasks, tags, categories...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search") },
                        trailingIcon = {
                            if (uiState.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchQueryChanged("") }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Clear search")
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        singleLine = true
                    )

                    /* Built-in task views. */
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TodoFilter.entries.forEach { filter ->
                            FilterChip(
                                selected = uiState.selectedFilter == filter,
                                onClick = { onFilterSelected(filter) },
                                label = { Text(filter.label) }
                            )
                        }

                        Spacer(Modifier.width(8.dp))

                        /* Sorting for the current view. */
                        var sortExpanded by remember { mutableStateOf(false) }
                        Box {
                            AssistChip(
                                onClick = { sortExpanded = true },
                                label = { Text("Sort: ${uiState.sortOrder.label}") },
                                trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = "Sort Menu") }
                            )
                            DropdownMenu(expanded = sortExpanded, onDismissRequest = { sortExpanded = false }) {
                                TodoSortOrder.entries.forEach { sort ->
                                    DropdownMenuItem(
                                        text = { Text(sort.label) },
                                        onClick = {
                                            onSortOrderSelected(sort)
                                            sortExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (!isTrash) TodoListFilters(uiState, actions.category, actions.priority, actions.tag)
                    uiState.error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(4.dp)) }

                    /* Quick stats and Clear completed. */
                    if (!isTrash && uiState.totalCount > 0) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Completed: ${uiState.completedCount} / ${uiState.totalCount}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                if (uiState.completedCount > 0) {
                                    TextButton(
                                        onClick = onClearCompleted,
                                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = "Clear Completed Tasks", modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Clear Completed", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }

                    /* Task input and optional draft details. */
                    if (!isTrash) Card(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = newTodoText,
                                    onValueChange = onNewTextChanged,
                                    label = { Text("New Task Title") },
                                    modifier = Modifier.weight(1f),
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = {
                                        if (newTodoText.isNotBlank() && !uiState.isSaving) onAddItem()
                                    })
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = onAddItem,
                                    enabled = newTodoText.isNotBlank() && !uiState.isSaving
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "Add Task")
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(onClick = { isDraftExpanded = !isDraftExpanded }) {
                                    Text(if (isDraftExpanded) "Fewer details" else "More details (Category, Priority, Reminder)")
                                    Icon(
                                        imageVector = if (isDraftExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = "Toggle draft details"
                                    )
                                }
                            }

                            TodoDateField(uiState.draft.dueDate, uiState.today, actions.dueDate)

                            if (isDraftExpanded) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(top = 4.dp)
                                ) {
                                    OutlinedTextField(
                                        value = newDescription,
                                        onValueChange = onNewDescriptionChanged,
                                        label = { Text("Detailed Notes / Description") },
                                        modifier = Modifier.fillMaxWidth(),
                                        maxLines = 2
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = selectedCategory ?: "",
                                            onValueChange = { onCategoryChanged(it.ifBlank { null }) },
                                            label = { Text("Category") },
                                            modifier = Modifier.weight(1f),
                                            singleLine = true
                                        )

                                        OutlinedTextField(
                                            value = tagsInput,
                                            onValueChange = onTagsInputChanged,
                                            label = { Text("Tags") },
                                            placeholder = { Text("work, urgent") },
                                            modifier = Modifier.weight(1f),
                                            singleLine = true
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        var priorityExpanded by remember { mutableStateOf(false) }
                                        Box {
                                            TextButton(onClick = { priorityExpanded = true }) {
                                                Text("Priority: ${selectedPriority.name}")
                                            }
                                            DropdownMenu(expanded = priorityExpanded, onDismissRequest = { priorityExpanded = false }) {
                                                TodoPriority.entries.forEach { priority ->
                                                    DropdownMenuItem(
                                                        text = { Text(priority.name) },
                                                        onClick = {
                                                            onPriorityChanged(priority)
                                                            priorityExpanded = false
                                                        }
                                                    )
                                                }
                                            }
                                        }

                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Checkbox(
                                                checked = reminderSettings != null,
                                                onCheckedChange = { checked ->
                                                    if (checked) onSetDefaultReminder() else onReminderSettingsChanged(null)
                                                }
                                            )
                                            Text("Reminder (10m)")
                                        }
                                    }
                                }
                            }
                        }
                    }

                }
            }
            /* Task list or empty state. */
            if (uiState.isLoading) {
                item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            } else if (uiState.items.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Empty State",
                                modifier = Modifier.size(64.dp),
                                tint = MaterialTheme.colorScheme.outline
                            )
                            Spacer(Modifier.height(16.dp))
                            Text(
                                text = if (uiState.searchQuery.isNotBlank()) "No tasks matching '${uiState.searchQuery}'" else if (isTrash) "Recently Deleted is empty" else "No tasks in this view",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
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

    val editing = uiState.itemToEdit
    val editorDraft = uiState.editDraft
    if (editing != null && editorDraft != null) {
        EditTodoDialog(
            item = editing,
            draft = editorDraft,
            onDraftChanged = { actions.editDraft(editing.id, it) },
            currentTimeMillis = currentTimeMillis,
            onDismiss = onCancelEdit,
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
