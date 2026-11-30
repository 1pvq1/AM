package com.example.androidmaiden.presentation.ui.screens.todo.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.TodoItem
import org.jetbrains.compose.ui.tooling.preview.Preview

/**
 * Dedicated Detail Page component for displaying all granular to-do items under a specific group and sub-topic.
 *
 * @param groupName Parent group name (e.g., "Learn AI").
 * @param subTopicName Target sub-topic name (e.g., "ML").
 * @param items List of granular tasks under this sub-topic.
 * @param onBack Callback when back navigation is pressed to return to group overview.
 * @param onToggleChecked Callback when task check status is toggled.
 * @param onDeleteItem Callback when task is deleted.
 * @param onStartEdit Callback when task is clicked for editing.
 * @param onToggleSubtask Callback when subtask item is toggled.
 */
@Composable
fun TodoSubTopicDetailPage(
    groupName: String,
    subTopicName: String,
    items: List<TodoItem>,
    onBack: () -> Unit,
    onToggleChecked: (TodoItem, Boolean) -> Unit,
    onDeleteItem: (TodoItem) -> Unit,
    onStartEdit: (TodoItem) -> Unit,
    onToggleSubtask: (TodoItem, String, Boolean) -> Unit
) {
    val completedCount = items.count { it.isChecked }
    val totalCount = items.size

    Column(modifier = Modifier.fillMaxWidth()) {
        // Navigation Header Bar
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(12.dp)
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to groups"
                    )
                }

                Spacer(Modifier.width(8.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$groupName  ›  $subTopicName",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "$completedCount of $totalCount tasks completed",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                AssistChip(
                    onClick = {},
                    label = { Text("$totalCount tasks") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Topic,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }
        }

        if (totalCount > 0) {
            LinearProgressIndicator(
                progress = { completedCount.toFloat() / totalCount.toFloat() },
                modifier = Modifier.fillMaxWidth().height(6.dp).padding(bottom = 12.dp)
            )
        }

        // Granular Tasks List
        if (items.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No tasks under $subTopicName yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items.forEach { item ->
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
}

/**
 * Preview for [TodoSubTopicDetailPage].
 */
@Preview
@Composable
fun TodoSubTopicDetailPagePreview() {
    MaterialTheme {
        TodoSubTopicDetailPage(
            groupName = "Learn AI",
            subTopicName = "ML",
            items = emptyList(),
            onBack = {},
            onToggleChecked = { _, _ -> },
            onDeleteItem = {},
            onStartEdit = {},
            onToggleSubtask = { _, _, _ -> }
        )
    }
}
