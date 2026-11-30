package com.example.androidmaiden.presentation.ui.screens.todo.components

import androidx.compose.animation.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.TodoGroup
import com.example.androidmaiden.domain.model.TodoSubTopic
import org.jetbrains.compose.ui.tooling.preview.Preview

/**
 * Collapsible Folder Card component displaying a top-level Group (e.g., "Learn AI") with interactive sub-topics (e.g., ML, DL, CV, NLP, LLM).
 * Groups act as organizational folders without checkboxes, while topics contain checkboxes to batch complete all items inside.
 *
 * @param group Domain model representing the group and its sub-topics.
 * @param onSelectSubTopic Callback when a sub-topic row is tapped to navigate to its dedicated detail view page.
 * @param onToggleTopicCompleted Callback to batch set completion state for all tasks under a sub-topic.
 */
@Composable
fun TodoGroupCard(
    group: TodoGroup,
    onSelectSubTopic: (groupName: String, subTopicName: String) -> Unit,
    onToggleTopicCompleted: (groupName: String, subTopicName: String, isCompleted: Boolean) -> Unit = { _, _, _ -> }
) {
    var isExpanded by remember { mutableStateOf(false) }
    var pendingTopicToToggle by remember { mutableStateOf<Pair<TodoSubTopic, Boolean>?>(null) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            // Group Header Row (Folder view without checkbox)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { isExpanded = !isExpanded }
                    .padding(vertical = 4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = "Folder Group",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = group.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${group.subTopics.size} topics • ${group.completedCount}/${group.totalCount} tasks completed",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(onClick = { isExpanded = !isExpanded }) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (isExpanded) "Collapse topics" else "Expand topics"
                    )
                }
            }

            // Collapsible Topics List
            AnimatedVisibility(
                visible = isExpanded,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, start = 8.dp, end = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    HorizontalDivider()

                    group.subTopics.forEach { subTopic ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectSubTopic(group.name, subTopic.name) }
                                .padding(vertical = 4.dp, horizontal = 4.dp)
                        ) {
                            // Left: Checkbox for Topic Batch Completion
                            Checkbox(
                                checked = subTopic.isCompleted,
                                onCheckedChange = { checked ->
                                    pendingTopicToToggle = subTopic to checked
                                }
                            )

                            Spacer(Modifier.width(4.dp))

                            // Center: Topic Name
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = subTopic.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    textDecoration = if (subTopic.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                                    color = if (subTopic.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f) else MaterialTheme.colorScheme.onSurface
                                )
                            }

                            // Right: Counter Badge + Arrow Icon
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AssistChip(
                                    onClick = { onSelectSubTopic(group.name, subTopic.name) },
                                    label = {
                                        Text(
                                            text = "${subTopic.completedCount}/${subTopic.totalCount} tasks",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = "Open topic tasks",
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.outline
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Batch Completion Confirmation Dialog
    pendingTopicToToggle?.let { (subTopic, targetState) ->
        AlertDialog(
            onDismissRequest = { pendingTopicToToggle = null },
            title = { Text(if (targetState) "Complete Topic?" else "Reopen Topic?") },
            text = {
                Text(
                    text = if (targetState) {
                        "Mark all ${subTopic.totalCount} tasks under '${subTopic.name}' as complete?"
                    } else {
                        "Mark all ${subTopic.totalCount} tasks under '${subTopic.name}' as incomplete?"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onToggleTopicCompleted(group.name, subTopic.name, targetState)
                        pendingTopicToToggle = null
                    }
                ) {
                    Text("Confirm")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingTopicToToggle = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

/**
 * Preview for [TodoGroupCard].
 */
@Preview
@Composable
fun TodoGroupCardPreview() {
    MaterialTheme {
        TodoGroupCard(
            group = TodoGroup(
                name = "Learn AI",
                subTopics = listOf(
                    TodoSubTopic(name = "ML", groupName = "Learn AI", totalCount = 4, completedCount = 4),
                    TodoSubTopic(name = "DL", groupName = "Learn AI", totalCount = 5, completedCount = 1),
                    TodoSubTopic(name = "CV", groupName = "Learn AI", totalCount = 3, completedCount = 3),
                    TodoSubTopic(name = "NLP", groupName = "Learn AI", totalCount = 2, completedCount = 0),
                    TodoSubTopic(name = "LLM", groupName = "Learn AI", totalCount = 6, completedCount = 4)
                )
            ),
            onSelectSubTopic = { _, _ -> }
        )
    }
}
