@file:OptIn(ExperimentalUuidApi::class)
package com.example.androidmaiden.presentation.ui.screens.todo.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.*
import org.jetbrains.compose.ui.tooling.preview.Preview
import kotlin.uuid.*

/** Edits one level of ordered checklist steps without changing the parent status. */
@Composable
fun TodoChecklistEditor(steps: List<Subtask>, onChange: (List<Subtask>) -> Unit) {
    var title by rememberSaveable { mutableStateOf("") }
    Text("Checklist (${steps.count { it.isCompleted }}/${steps.size})", style = MaterialTheme.typography.labelMedium)
    steps.forEachIndexed { index, step ->
        key(step.id) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(step.isCompleted, onCheckedChange = {
                        onChange(steps.toMutableList().apply { this[index] = step.copy(isCompleted = it) })
                    })
                    OutlinedTextField(
                        value = step.title,
                        onValueChange = { name ->
                            onChange(steps.toMutableList().apply { this[index] = step.copy(title = name) })
                        },
                        label = { Text("Step ${index + 1}") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { onChange(steps.toMutableList().apply { removeAt(index) }) }) {
                        Icon(Icons.Default.Close, contentDescription = "Remove step ${index + 1}")
                    }
                }
                Row(modifier = Modifier.padding(start = 40.dp)) {
                    TextButton(
                        enabled = index > 0,
                        onClick = { onChange(steps.toMutableList().apply { add(index - 1, removeAt(index)) }) }
                    ) { Text("Move up") }
                    TextButton(
                        enabled = index < steps.lastIndex,
                        onClick = { onChange(steps.toMutableList().apply { add(index + 1, removeAt(index)) }) }
                    ) { Text("Move down") }
                }
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("New step") },
            modifier = Modifier.weight(1f),
            singleLine = true
        )
        IconButton(
            enabled = title.isNotBlank(),
            onClick = {
                onChange(steps + Subtask(Uuid.random().toString(), title.trim()))
                title = ""
            }
        ) { Icon(Icons.Default.Add, contentDescription = "Add step") }
    }
}

/** Preview with editable completed and open steps. */
@Preview
@Composable
private fun ChecklistPreview() {
    var steps by remember { mutableStateOf(listOf(Subtask("one", "Review notes", true), Subtask("two", "Send summary"))) }
    MaterialTheme { Column { TodoChecklistEditor(steps) { steps = it } } }
}
