@file:OptIn(ExperimentalTime::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
package com.example.androidmaiden.presentation.ui.screens.todo.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.datetime.*
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Offers calendar-date shortcuts independently of notification time. */
@Composable
fun TodoDateField(date: LocalDate?, today: LocalDate, onChange: (LocalDate?) -> Unit) {
    var showPicker by remember { mutableStateOf(false) }
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        FilterChip(date == today, { onChange(today) }, { Text("Today") })
        val tomorrow = today.plus(1, DateTimeUnit.DAY)
        FilterChip(date == tomorrow, { onChange(tomorrow) }, { Text("Tomorrow") })
        AssistChip({ showPicker = true }, { Text(date?.let { "Due $it" } ?: "Pick due date") })
        if (date != null) TextButton(onClick = { onChange(null) }) { Text("Clear date") }
    }
    if (showPicker) {
        TodoCalendarPicker(date ?: today, onDismiss = { showPicker = false }, onPick = {
            onChange(it)
            showPicker = false
        })
    }
}

/** Converts Material's UTC-based picker value to a calendar date without a zone shift. */
@Composable
internal fun TodoCalendarPicker(initial: LocalDate, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    val picker = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = picker.selectedDateMillis != null,
                onClick = {
                    picker.selectedDateMillis?.let { onPick(Instant.fromEpochMilliseconds(it).toLocalDateTime(TimeZone.UTC).date) }
                }
            ) { Text("Select date") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    ) {
        DatePicker(picker)
    }
}
