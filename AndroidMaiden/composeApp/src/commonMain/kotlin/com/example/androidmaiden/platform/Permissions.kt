package com.example.androidmaiden.platform

import androidx.compose.runtime.Composable

@Composable
expect fun rememberStoragePermissionRequest(onResult: () -> Unit): () -> Unit
