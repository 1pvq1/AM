package com.example.androidmaiden.presentation.ui.screens.todo.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.ui.tooling.preview.Preview

/**
 * Task completion progress indicator bar featuring completed task counts and a batch "Clear Completed" button.
 *
 * @param completedCount Number of completed tasks.
 * @param totalCount Total number of visible non-deleted tasks.
 * @param onClearCompleted Action callback to clear/purge all completed tasks.
 */
@Composable
fun TodoQuickStatsBar(
    completedCount: Int,
    totalCount: Int,
    onClearCompleted: () -> Unit
) {
    if (totalCount > 0) {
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
                    text = "Completed: $completedCount / $totalCount",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (completedCount > 0) {
                    TextButton(
                        onClick = onClearCompleted,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Clear Completed Tasks",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Clear Completed", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

/**
 * Preview for [TodoQuickStatsBar].
 */
@Preview
@Composable
fun TodoQuickStatsBarPreview() {
    MaterialTheme {
        TodoQuickStatsBar(
            completedCount = 3,
            totalCount = 7,
            onClearCompleted = {}
        )
    }
}
