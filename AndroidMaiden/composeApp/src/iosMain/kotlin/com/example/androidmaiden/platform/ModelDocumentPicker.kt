package com.example.androidmaiden.platform

import androidx.compose.runtime.*

/** Leaves file picking to the injected platform service. */
@Composable
internal actual fun modelDocumentPicker(selected: (String) -> Unit): (() -> Unit)? = null
