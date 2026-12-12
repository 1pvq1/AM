package com.example.androidmaiden.presentation.ui.screens.fileSystem

import androidx.compose.runtime.Composable

internal data class FileSizeUnit(val divisor: Long, val label: String)

internal fun fileSizeUnit(bytes: Long): FileSizeUnit = when {
    bytes >= 1_000_000_000_000L -> FileSizeUnit(1_000_000_000_000L, "TB")
    bytes >= 1_000_000_000L -> FileSizeUnit(1_000_000_000L, "GB")
    bytes >= 1_000_000L -> FileSizeUnit(1_000_000L, "MB")
    bytes >= 1_000L -> FileSizeUnit(1_000L, "KB")
    else -> FileSizeUnit(1L, "B")
}

@Composable
internal fun formatWorkspaceSize(bytes: Long): String {
    val unit = fileSizeUnit(bytes)
    // Round the presentation and promote at the next unit boundary.
    val rounded = if (unit.divisor == 1L) bytes.toDouble()
        else kotlin.math.round(bytes.toDouble() * 10 / unit.divisor) / 10
    val displayUnit = if (rounded >= 1000 && unit.label != "TB") fileSizeUnit(unit.divisor * 1000) else unit
    val value = if (displayUnit == unit) rounded else bytes.toDouble() / displayUnit.divisor
    return "\u2066${formatFileNumber(value, if (displayUnit.divisor == 1L) 0 else 1)} ${displayUnit.label}\u2069"
}

@Composable
internal fun formatFileCount(count: Number, label: String): String = "\u2066${formatFileNumber(count)} $label\u2069"

@Composable
internal expect fun formatFileNumber(value: Number, decimals: Int = 0): String
