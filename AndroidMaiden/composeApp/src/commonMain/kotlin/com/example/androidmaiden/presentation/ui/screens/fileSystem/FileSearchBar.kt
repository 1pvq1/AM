package com.example.androidmaiden.presentation.ui.screens.fileSystem

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import com.example.androidmaiden.platform.stringResource
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.example.androidmaiden.presentation.privacy.LocalPrivacy

@Composable
internal fun FileSearchField(value: String, hint: String, change: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    TextField(value, change, Modifier.fillMaxWidth().focusRequester(focus),
        singleLine = true, placeholder = { Text(hint) },
        visualTransformation = LocalPrivacy.current.queryTransformation,
        trailingIcon = {
            if (value.isNotEmpty()) IconButton({ change("") }) { Icon(Icons.Default.Close, stringResource("fm_clear_search")) }
        })
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
internal expect fun FileBackHandler(enabled: Boolean, onBack: () -> Unit)

@Composable
internal fun FilePageControls(previous: (() -> Unit)?, next: (() -> Unit)?) {
    if (previous == null && next == null) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        if (previous != null) TextButton(previous) { Text(stringResource("fm_page_previous")) }
        if (next != null) TextButton(next) { Text(stringResource("fm_page_next")) }
    }
}
