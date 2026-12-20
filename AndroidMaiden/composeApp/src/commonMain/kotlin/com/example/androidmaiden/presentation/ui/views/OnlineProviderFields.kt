package com.example.androidmaiden.presentation.ui.views

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing

/**
 * Common fields for online LLM providers (API key inputs).
 */
@Composable
fun OnlineProviderFields(
    apiKey: String,
    onKeyChange: (String) -> Unit,
    apiKeyLabel: String,
    placeholder: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
        OutlinedTextField(
            value = apiKey,
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
            onValueChange = onKeyChange,
            label = { Text(apiKeyLabel) },
            placeholder = { Text(placeholder) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            trailingIcon = {
                Icon(Icons.Default.VpnKey, contentDescription = null, modifier = Modifier.size(20.dp))
            }
        )
        
        Text(
            text = "Use a key issued by this provider.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
