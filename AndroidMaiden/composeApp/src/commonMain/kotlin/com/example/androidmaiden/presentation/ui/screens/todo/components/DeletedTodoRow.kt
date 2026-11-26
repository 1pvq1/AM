package com.example.androidmaiden.presentation.ui.screens.todo.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.*

/** Provides restore and confirmed permanent deletion for a trashed task. */
@Composable
internal fun DeletedTodoRow(item: TodoItem, onRestore: () -> Unit, onPurge: () -> Unit) {
    var confirm by remember(item.id) { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(item.text, style = MaterialTheme.typography.titleMedium)
            Row {
                TextButton(onClick = onRestore) { Text("Restore") }
                TextButton(onClick = { confirm = true }) { Text("Delete permanently") }
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Delete task permanently?") },
            text = { Text(item.text) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    onPurge()
                }) { Text("Delete permanently") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
        )
    }
}
