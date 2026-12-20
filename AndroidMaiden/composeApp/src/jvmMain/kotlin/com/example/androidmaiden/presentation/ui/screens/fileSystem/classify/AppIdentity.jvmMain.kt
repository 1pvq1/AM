package com.example.androidmaiden.presentation.ui.screens.fileSystem.classify

import com.example.androidmaiden.domain.model.FileItem
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.ImageBitmap

@Composable
internal actual fun packageLogo(packageName: String, revision: Long): Logo = Logo.Missing("Package access unavailable")

@Composable
internal actual fun packageKinds(packages: List<String>, revision: Long): Map<String, AppKind>? = emptyMap()

@Composable
internal actual fun archiveMetadataResolved(file: FileItem): Boolean = false
