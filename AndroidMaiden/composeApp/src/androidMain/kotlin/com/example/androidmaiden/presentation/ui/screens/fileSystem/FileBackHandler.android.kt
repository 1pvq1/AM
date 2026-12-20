package com.example.androidmaiden.presentation.ui.screens.fileSystem

import androidx.compose.runtime.Composable

@Composable
internal actual fun FileBackHandler(enabled: Boolean, onBack: () -> Unit) = androidx.activity.compose.BackHandler(enabled, onBack)
