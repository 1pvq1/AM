package com.example.androidmaiden.presentation.ui.screens.interaction

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.components.AdaptiveActionButton

@Composable
internal fun ChatOptionsMenu(workspace: CharacterInteractionViewModel, regular: Boolean) {
    var open by remember { mutableStateOf(false) }
    Box {
        AdaptiveActionButton(
            Icons.Default.MoreVert, stringResource(id = "chat_action_options"), onClick = { open = true },
            tooltip = stringResource(id = "chat_options")
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val developer by workspace.developerMode.collectAsState()
            val display by workspace.displaySettings.collectAsState()
            val timeline by workspace.timeline.collectAsState()
            DropdownMenuItem(
                text = { Text(stringResource(id = "chat_start_context")) },
                leadingIcon = { Icon(Icons.Default.RestartAlt, contentDescription = null) },
                enabled = !workspace.isSending && timeline.isNotEmpty(),
                onClick = { open = false; workspace.startNewContext() }
            )
            if (regular) {
                DropdownMenuItem(
                    text = {
                        Text(stringResource(id = if (display.anchoredParagraphs) "chat_use_bubbles" else "chat_use_anchored"))
                    },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.FormatAlignLeft, contentDescription = null) },
                    onClick = { open = false; workspace.setAnchoredChat(!display.anchoredParagraphs) }
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(id = if (developer) "chat_disable_developer" else "chat_enable_developer")) },
                leadingIcon = { Icon(Icons.Default.BugReport, contentDescription = null) },
                onClick = { open = false; workspace.setDeveloperMode(!developer) }
            )
        }
    }
}

