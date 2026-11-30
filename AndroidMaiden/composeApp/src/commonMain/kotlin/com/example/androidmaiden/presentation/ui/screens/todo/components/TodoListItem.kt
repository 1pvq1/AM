@file:OptIn(ExperimentalTime::class)
package com.example.androidmaiden.presentation.ui.screens.todo.components

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.core.util.*
import com.example.androidmaiden.domain.model.*
import org.jetbrains.compose.ui.tooling.preview.Preview
import kotlin.time.*

/**
 * Composable for displaying a single task item in the task list.
 *
 * @param item Target domain task object.
 * @param onCheckedChange Callback when item checked status is toggled.
 * @param onDelete Callback when delete action is triggered.
 * @param onEdit Callback when item is tapped for editing.
 * @param onToggleSubtask Optional callback when a subtask completion state is toggled.
 */
@Composable
fun TodoListItem(
    item: TodoItem,
    onCheckedChange: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onEdit: () -> Unit,
    onToggleSubtask: ((subtaskId: String, isCompleted: Boolean) -> Unit)? = null
) {
    var isExpanded by remember { mutableStateOf(false) }

    val completedSubtasks = item.subtasks.count { it.isCompleted }
    val totalSubtasks = item.subtasks.size

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (item.isChecked) {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        )
    ) {
        Column(
            modifier = Modifier
                .padding(8.dp)
                .fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Checkbox(
                    checked = item.isChecked,
                    onCheckedChange = onCheckedChange
                )

                Spacer(modifier = Modifier.width(8.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onEdit)
                    ) {
                        Text(
                            text = item.text,
                            style = MaterialTheme.typography.bodyLarge,
                            textDecoration = if (item.isChecked) TextDecoration.LineThrough else TextDecoration.None,
                            color = if (item.isChecked) {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 2
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        item.dueDate?.let { due ->
                            Text("Due $due", style = MaterialTheme.typography.labelSmall)
                        }

                        item.category?.let {
                            SuggestionChip(
                                onClick = {},
                                label = { Text(it, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.height(24.dp)
                            )
                        }

                        val priorityColor = when (item.priority) {
                            TodoPriority.URGENT -> MaterialTheme.colorScheme.error
                            TodoPriority.HIGH -> MaterialTheme.colorScheme.error
                            TodoPriority.MEDIUM -> MaterialTheme.colorScheme.primary
                            TodoPriority.LOW -> MaterialTheme.colorScheme.secondary
                        }

                        AssistChip(
                            onClick = {},
                            label = {
                                Text(
                                    text = item.priority.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = priorityColor
                                )
                            },
                            modifier = Modifier.height(24.dp)
                        )

                        if (totalSubtasks > 0) {
                            Text(
                                text = "[$completedSubtasks/$totalSubtasks]",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (item.reminderSettings != null) {
                            Icon(
                                imageVector = Icons.Default.NotificationsActive,
                                contentDescription = "Reminder set",
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    if (item.tags.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(top = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            item.tags.forEach { tag ->
                                Text(
                                    text = "#$tag",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                IconButton(onClick = { isExpanded = !isExpanded }) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (isExpanded) "Collapse" else "Expand"
                    )
                }
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, start = 48.dp, end = 8.dp, bottom = 8.dp)
                ) {
                    val description = item.description
                    if (!description.isNullOrBlank()) {
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }

                    if (item.subtasks.isNotEmpty()) {
                        Text(
                            text = "Subtasks:",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                        item.subtasks.forEach { subtask ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                            ) {
                                Checkbox(
                                    checked = subtask.isCompleted,
                                    onCheckedChange = { checked ->
                                        onToggleSubtask?.invoke(subtask.id, checked)
                                    },
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = subtask.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    textDecoration = if (subtask.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Created: ${formatInstant(item.createdAt)}" +
                                if (item.completedAt != null) "\nCompleted: ${formatInstant(item.completedAt)}" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = onEdit) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit Task")
                            Spacer(Modifier.width(4.dp))
                            Text("Edit")
                        }

                        Spacer(Modifier.width(8.dp))

                        TextButton(
                            onClick = onDelete,
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete Task")
                            Spacer(Modifier.width(4.dp))
                            Text("Delete")
                        }
                    }
                }
            }
        }
    }
}

/**
 * Preview for [TodoListItem] displaying active task with subtasks and tags.
 */
@Preview
@Composable
fun TodoListItemPreview() {
    MaterialTheme {
        TodoListItem(
            item = TodoItem(
                id = 1L,
                text = "Refine architecture & code cleanups",
                description = "Implement Clean Architecture UseCases and UI StateFlow",
                isChecked = false,
                category = "Dev",
                tags = listOf("android", "compose", "clean-code"),
                priority = TodoPriority.HIGH,
                subtasks = listOf(
                    Subtask("s1", "Create UseCases", true),
                    Subtask("s2", "Refactor ViewModel", false)
                ),
                createdAt = Instant.fromEpochMilliseconds(1700000000000L)
            ),
            onCheckedChange = {},
            onDelete = {},
            onEdit = {}
        )
    }
}
