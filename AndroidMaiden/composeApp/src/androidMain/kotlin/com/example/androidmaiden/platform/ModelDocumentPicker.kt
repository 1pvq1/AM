package com.example.androidmaiden.platform

import androidx.compose.runtime.*
import androidx.activity.compose.*
import androidx.activity.result.contract.*

/** Imports a single document without requesting broad storage access. */
@Composable
internal actual fun modelDocumentPicker(selected: (String) -> Unit): (() -> Unit)? {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) selected(it.toString())
    }
    return { picker.launch(arrayOf("*/*")) }
}
