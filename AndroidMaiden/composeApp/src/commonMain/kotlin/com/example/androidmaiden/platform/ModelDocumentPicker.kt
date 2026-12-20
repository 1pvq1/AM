package com.example.androidmaiden.platform

import androidx.compose.runtime.*

/** Supplies an activity-bound document picker when the platform requires one. */
@Composable
internal expect fun modelDocumentPicker(selected: (String) -> Unit): (() -> Unit)?
