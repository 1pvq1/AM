package com.example.androidmaiden.platform

import androidx.compose.runtime.Composable
import com.example.androidmaiden.domain.model.FileSysNode

// Device-wide file management and on-device model scanning are unavailable on this target.
actual fun listFiles(path: String): List<FileSysNode> = emptyList()

@Composable
actual fun RequestStoragePermission() = Unit

@Composable
actual fun rememberFolderPicker(onFolderSelected: (String) -> Unit): () -> Unit = {}
