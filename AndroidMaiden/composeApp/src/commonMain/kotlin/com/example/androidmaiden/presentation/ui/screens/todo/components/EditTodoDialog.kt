@file:OptIn(ExperimentalTime::class)
package com.example.androidmaiden.presentation.ui.screens.todo.components

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.service.*
import kotlinx.datetime.*
import org.jetbrains.compose.ui.tooling.preview.Preview
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.presentation.ui.screens.todo.TodoEditDraft
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Dialog for editing an existing task's parameters including text, description, group theme, sub-topic, tags, priority, subtasks, and reminders.
 *
 * @param item Original task used as the edit baseline.
 * @param draft Current unsaved editor values.
 * @param onDraftChanged Persists the next editor state in the ViewModel.
 * @param currentTimeMillis Current system time timestamp.
 * @param onDismiss Dismiss dialog callback.
 * @param onSave Callback returning the updated [TodoItem].
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditTodoDialog(
    item: TodoItem,
    draft: TodoEditDraft,
    onDraftChanged: (TodoEditDraft) -> Unit,
    currentTimeMillis: Long,
    onDismiss: () -> Unit,
    onSave: (TodoItem) -> Unit,
    isSaving: Boolean = false,
    saveError: String? = null,
    delivery: TodoReminderDelivery = TodoReminderDelivery.UNSUPPORTED,
    onEnableNotifications: () -> Unit = {}
) {
    val reminder = draft.reminder
    val dueDate = draft.dueDate
    val recurrence = draft.recurrence
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    val now = Instant.fromEpochMilliseconds(currentTimeMillis)
    val zone = TimeZone.currentSystemDefault()
    val today = now.toLocalDateTime(zone).date
    val reminderZone = reminder?.zoneId?.let { TimeZone.of(it) } ?: zone
    val reminderLocal = (reminder?.time ?: now).toLocalDateTime(reminderZone)
    val canSave = draft.text.isNotBlank() && draft.steps.none { it.title.isBlank() } && !isSaving

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text("Edit Task") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = draft.text,
                    onValueChange = { onDraftChanged(draft.copy(text = it)) },
                    label = { Text("Task Title") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                // Group & Sub-topic Section
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = draft.groupName,
                        onValueChange = { onDraftChanged(draft.copy(groupName = it)) },
                        label = { Text("Group (e.g. Learn AI)") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )

                    OutlinedTextField(
                        value = draft.subTopic,
                        onValueChange = { onDraftChanged(draft.copy(subTopic = it)) },
                        label = { Text("Sub-Topic (e.g. ML)") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                }

                OutlinedTextField(
                    value = draft.description,
                    onValueChange = { onDraftChanged(draft.copy(description = it)) },
                    label = { Text("Detailed Notes / Description") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = draft.category,
                        onValueChange = { onDraftChanged(draft.copy(category = it)) },
                        label = { Text("Category") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )

                    OutlinedTextField(
                        value = draft.tags,
                        onValueChange = { onDraftChanged(draft.copy(tags = it)) },
                        label = { Text("Tags") },
                        placeholder = { Text("work, urgent") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                }

                Text("Priority", style = MaterialTheme.typography.labelMedium)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TodoPriority.entries.forEach { p ->
                        FilterChip(
                            selected = draft.priority == p,
                            onClick = { onDraftChanged(draft.copy(priority = p)) },
                            label = { Text(p.name, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                HorizontalDivider()

                /* One-level checklist editor. */
                TodoChecklistEditor(draft.steps) { onDraftChanged(draft.copy(steps = it)) }

                HorizontalDivider()
                Text("Due date and repeat", style = MaterialTheme.typography.labelMedium)
                TodoDateField(dueDate, today) { date ->
                    onDraftChanged(draft.copy(dueDate = date, recurrence = if (date == null) TodoRecurrence.NONE else recurrence))
                }
                if (dueDate != null) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TodoRecurrence.entries.forEach { repeat ->
                            FilterChip(recurrence == repeat, { onDraftChanged(draft.copy(recurrence = repeat)) }, {
                                Text(when (repeat) {
                                    TodoRecurrence.NONE -> "Does not repeat"
                                    TodoRecurrence.DAILY -> "Daily task"
                                    TodoRecurrence.WEEKLY -> "Weekly task"
                                })
                            })
                        }
                    }
                }
                HorizontalDivider()

                /* Notification settings remain independent of task recurrence. */
                Text("Reminder", style = MaterialTheme.typography.labelMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = reminder != null,
                        onCheckedChange = { checked ->
                            val updated = if (checked) {
                                ReminderSettings(
                                    time = item.reminderSettings?.time ?: Instant.fromEpochMilliseconds(currentTimeMillis + 600_000),
                                    frequency = item.reminderSettings?.frequency ?: ReminderFrequency.ONCE
                                )
                            } else null
                            onDraftChanged(draft.copy(reminder = updated))
                        }
                    )
                    Text("Enable Reminder")
                }

                if (reminder != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showDatePicker = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(reminderLocal.date.toString())
                        }
                        OutlinedButton(
                            onClick = { showTimePicker = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(reminderLocal.time.toString().take(5))
                        }
                    }

                    if (delivery == TodoReminderDelivery.BLOCKED) {
                        Text("Notifications are disabled.", color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = onEnableNotifications) { Text("Notification settings") }
                    } else if (delivery == TodoReminderDelivery.UNSUPPORTED) {
                        Text("Background reminders are unavailable on this platform.")
                    }
                    if (recurrence != TodoRecurrence.NONE && reminder.frequency != ReminderFrequency.ONCE) {
                        Text("Only one-time reminders carry over to the next task.")
                    }
                    var freqExpanded by remember { mutableStateOf(false) }
                    Box {
                        TextButton(onClick = { freqExpanded = true }) {
                            Text("Frequency: ${reminder!!.frequency.name}")
                        }
                        DropdownMenu(expanded = freqExpanded, onDismissRequest = { freqExpanded = false }) {
                            ReminderFrequency.entries.forEach { freq ->
                                DropdownMenuItem(
                                    text = { Text(freq.name) },
                                    onClick = {
                                        onDraftChanged(draft.copy(reminder = reminder.copy(frequency = freq)))
                                        freqExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
                saveError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(
                enabled = canSave,
                onClick = { onSave(draft.applyTo(item)) }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(enabled = !isSaving, onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )

    if (showTimePicker && reminder != null) {
        val picker = rememberTimePickerState(reminderLocal.hour, reminderLocal.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Reminder time") },
            text = { TimeInput(picker) },
            confirmButton = {
                TextButton(onClick = {
                    val selectedTime = LocalTime(picker.hour, picker.minute)
                    onDraftChanged(draft.copy(reminder = reminder.copy(time = LocalDateTime(reminderLocal.date, selectedTime).toInstant(reminderZone))))
                    showTimePicker = false
                }) { Text("Set time") }
            },
            dismissButton = { TextButton(onClick = { showTimePicker = false }) { Text("Cancel") } }
        )
    }
    if (showDatePicker && reminder != null) {
        TodoCalendarPicker(reminderLocal.date, onDismiss = { showDatePicker = false }, onPick = { date ->
            onDraftChanged(draft.copy(reminder = reminder.copy(time = LocalDateTime(date, reminderLocal.time).toInstant(reminderZone))))
            showDatePicker = false
        })
    }
}

/** Preview for an existing task with a due date, checklist, and blocked notifications. */
@Preview
@Composable
private fun EditTodoPreview() {
    val now = Instant.parse("2026-11-26T09:00:00Z")
    MaterialTheme {
        val item = TodoItem(
            text = "Send weekly summary",
            createdAt = now,
            dueDate = LocalDate(2026, 11, 27),
            recurrence = TodoRecurrence.WEEKLY,
            reminderSettings = ReminderSettings(Instant.parse("2026-11-27T08:00:00Z"), ReminderFrequency.ONCE),
            subtasks = listOf(Subtask("draft", "Draft the summary", true))
        )
        var draft by remember { mutableStateOf(TodoEditDraft.from(item)) }
        EditTodoDialog(
            item = item,
            draft = draft,
            onDraftChanged = { draft = it },
            currentTimeMillis = now.toEpochMilliseconds(),
            onDismiss = {},
            onSave = {},
            delivery = TodoReminderDelivery.BLOCKED
        )
    }
}
