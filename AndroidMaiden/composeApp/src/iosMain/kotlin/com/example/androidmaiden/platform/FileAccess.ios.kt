package com.example.androidmaiden.platform

import androidx.compose.runtime.Composable

@Composable
actual fun RequestStoragePermission() = Unit

@Composable
actual fun rememberFolderPicker(onFolderSelected: (String) -> Unit): () -> Unit = {}
