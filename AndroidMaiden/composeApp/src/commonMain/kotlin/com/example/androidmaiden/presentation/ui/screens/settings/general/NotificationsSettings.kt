package com.example.androidmaiden.presentation.ui.screens.settings.general

import com.example.androidmaiden.presentation.ui.screens.settings.SettingRow
import com.example.androidmaiden.presentation.ui.screens.settings.SettingTarget
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.service.TodoReminderDelivery
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.components.SettingsGroup

/** Notification delivery is controlled by the host, independently of individual task reminders. */
@Composable
fun NotificationsSettingsGroup(
    delivery: TodoReminderDelivery = TodoReminderDelivery.UNSUPPORTED,
    onManage: () -> Unit = {}
) {
    val status = when (delivery) {
        TodoReminderDelivery.AVAILABLE -> "settings_reminders_available"
        TodoReminderDelivery.BLOCKED -> "settings_reminders_blocked"
        TodoReminderDelivery.UNSUPPORTED -> "settings_reminders_unsupported"
    }
    SettingsGroup(stringResource("settings_notifications_title")) {
        SettingRow(SettingTarget.REMINDERS) {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Icon(Icons.Default.Notifications, null)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource("settings_reminders"), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(status), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (delivery != TodoReminderDelivery.UNSUPPORTED) {
                        OutlinedButton(onClick = onManage) { Text(stringResource("settings_manage_notifications")) }
                    }
                }
            }
        }
    }
}
