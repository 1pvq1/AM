package com.example.androidmaiden.presentation.ui.screens.settings.llm.components

import com.example.androidmaiden.presentation.ui.screens.settings.general.ProbeResult
import com.example.androidmaiden.presentation.ui.screens.settings.llm.ProbeState
import androidx.compose.foundation.layout.*
import com.example.androidmaiden.presentation.ui.screens.settings.llm.FieldGrid
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import com.example.androidmaiden.platform.stringResource
import org.jetbrains.compose.ui.tooling.preview.Preview

/**
 * Fields for configuring local LLM providers, split into Local Device and LAN sections.
 */
@Composable
fun LocalProviderFields(
    address: String,
    apiKey: String,
    probe: ProbeState,
    refreshing: Boolean,
    refreshFailed: Boolean,
    onAddressChange: (String) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onConnect: () -> Unit,
    onManageModels: () -> Unit
) {
    val isConnecting = probe == ProbeState.Checking
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.large)) {
        FieldGrid { field ->
            OutlinedTextField(
                value = address,
                onValueChange = onAddressChange,
                label = { Text(stringResource(id = "settings_advanced_llm_local_address_label")) },
                modifier = field,
                singleLine = true
            )

            OutlinedTextField(
                value = apiKey,
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                onValueChange = onApiKeyChange,
                label = { Text(stringResource("llm_optional_key")) },
                placeholder = { Text("sk-...") },
                modifier = field,
                singleLine = true,
                trailingIcon = {
                    Icon(Icons.Default.VpnKey, contentDescription = null, modifier = Modifier.size(20.dp))
                }
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.small), verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = onConnect,
                enabled = !isConnecting,
                modifier = Modifier.weight(1f)
            ) {
                if (isConnecting) {
                    CircularProgressIndicator(modifier = Modifier.size(AppSpacing.section), strokeWidth = AppSpacing.tiny / 2)
                } else {
                    Text(stringResource(id = "settings_advanced_llm_local_connect_button"))
                }
            }
            
            OutlinedButton(
                onClick = onManageModels,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.AutoMirrored.Filled.List, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(AppSpacing.small))
                Text("Manage Models")
            }
        }

        if (probe != ProbeState.Idle) ProbeResult(probe)
        if (refreshing) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (refreshFailed) {
            Text("Model list could not be refreshed. Connect again to retry.", color = MaterialTheme.colorScheme.error)
        }
    }
}
