package com.example.androidmaiden.presentation.ui.screens.todo.components

import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.presentation.ui.screens.todo.TodoPlanningActions
import com.example.androidmaiden.presentation.ui.screens.todo.TodoUiState
import org.jetbrains.compose.ui.tooling.preview.Preview

/**
 * Task Creator Card component featuring single-row title entry, emergent "Add details" collapsible control, and expandable advanced options including group theme and sub-topic assignment.
 *
 * @param uiState Reactive task UI state.
 * @param newTodoText Draft task title string.
 * @param newDescription Draft task description string.
 * @param selectedPriority Draft priority selection.
 * @param selectedCategory Draft category string.
 * @param tagsInput Draft comma-separated tags string.
 * @param reminderSettings Draft reminder settings.
 * @param onNewTextChanged Callback when task title text changes.
 * @param onNewDescriptionChanged Callback when description text changes.
 * @param onGroupNameChanged Callback when group theme text changes.
 * @param onSubTopicChanged Callback when sub-topic text changes.
 * @param onPriorityChanged Callback when priority selection changes.
 * @param onCategoryChanged Callback when category selection changes.
 * @param onTagsInputChanged Callback when tags string input changes.
 * @param onReminderSettingsChanged Callback when reminder settings change.
 * @param onSetDefaultReminder Callback to set 10-minute default reminder.
 * @param onAddItem Callback to insert new task.
 * @param actions Planning actions for due date picking.
 */
@Composable
fun TodoTaskCreatorCard(
    uiState: TodoUiState,
    newTodoText: String,
    newDescription: String,
    selectedPriority: TodoPriority,
    selectedCategory: String?,
    tagsInput: String,
    reminderSettings: ReminderSettings?,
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
    actions: TodoPlanningActions = TodoPlanningActions()
) {
    var isDraftExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .padding(bottom = 12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = newTodoText,
                    onValueChange = { text ->
                        onNewTextChanged(text)
                        if (text.isBlank()) {
                            isDraftExpanded = false
                        }
                    },
                    label = { Text("New Task Title") },
                    placeholder = { Text("What needs to be done?") },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        if (newTodoText.isNotBlank() && !uiState.isSaving) {
                            onAddItem()
                            isDraftExpanded = false
                        }
                    })
                )
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = {
                        onAddItem()
                        isDraftExpanded = false
                    },
                    enabled = newTodoText.isNotBlank() && !uiState.isSaving,
                    colors = IconButtonDefaults.filledIconButtonColors()
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add Task")
                }
            }

            /* 'Add details' Collapsible Control (only emerges when title content is entered) */
            if (newTodoText.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.Start,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { isDraftExpanded = !isDraftExpanded }) {
                        Icon(
                            imageVector = if (isDraftExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (isDraftExpanded) "Collapse details" else "Expand details",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Add details",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            /* Collapsible Advanced Options Section */
            AnimatedVisibility(
                visible = newTodoText.isNotBlank() && isDraftExpanded,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 8.dp)
                ) {
                    TodoDateField(uiState.draft.dueDate, uiState.today, actions.dueDate)

                    // Group & Sub-Topic Section
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = uiState.draft.groupName ?: "",
                            onValueChange = { onGroupNameChanged(it.ifBlank { null }) },
                            label = { Text("Group (e.g. Learn AI)") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )

                        OutlinedTextField(
                            value = uiState.draft.subTopic ?: "",
                            onValueChange = { onSubTopicChanged(it.ifBlank { null }) },
                            label = { Text("Sub-Topic (e.g. ML)") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                    }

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

/**
 * Preview for [TodoTaskCreatorCard].
 */
@Preview
@Composable
fun TodoTaskCreatorCardPreview() {
    MaterialTheme {
        TodoTaskCreatorCard(
            uiState = TodoUiState(),
            newTodoText = "Refactor UI Architecture",
            newDescription = "Modularize TodoContent",
            selectedPriority = TodoPriority.HIGH,
            selectedCategory = "Dev",
            tagsInput = "android, compose",
            reminderSettings = null,
            onNewTextChanged = {},
            onNewDescriptionChanged = {},
            onPriorityChanged = {},
            onCategoryChanged = {},
            onTagsInputChanged = {},
            onReminderSettingsChanged = {},
            onSetDefaultReminder = {},
            onAddItem = {}
        )
    }
}
