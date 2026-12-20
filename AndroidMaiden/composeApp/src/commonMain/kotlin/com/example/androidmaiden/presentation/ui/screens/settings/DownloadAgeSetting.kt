package com.example.androidmaiden.presentation.ui.screens.settings

import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.platform.stringResource

@Composable
internal fun DownloadAgeSetting(days: Int, save: (Int) -> Unit) {
    var edit by rememberSaveable { mutableStateOf<String?>(null) }
    SettingRow(SettingTarget.DOWNLOAD_AGE) {
        Surface(onClick = { edit = days.toString() }, shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.fillMaxWidth().padding(AppSpacing.large), verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                Text(stringResource("settings_download_age"), style = MaterialTheme.typography.titleMedium)
                Text(stringResource("settings_download_age_summary", days), color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum", textDirection = TextDirection.ContentOrLtr))
                Text(stringResource("settings_download_help"), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    edit?.let { value ->
        val valid = value.toIntOrNull()?.takeIf { it in 1..36500 }
        AlertDialog(onDismissRequest = { edit = null }, title = { Text(stringResource("settings_download_age")) },
            text = {
                OutlinedTextField(value, { if (it.length <= 5 && it.all(Char::isDigit)) edit = it },
                    singleLine = true, label = { Text(stringResource("settings_download_days")) },
                    isError = valid == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            },
            confirmButton = { TextButton({ valid?.let(save); edit = null }, enabled = valid != null) {
                Text(stringResource("settings_download_save"))
            } },
            dismissButton = { TextButton({ edit = null }) { Text(stringResource("settings_download_cancel")) } })
    }
}
