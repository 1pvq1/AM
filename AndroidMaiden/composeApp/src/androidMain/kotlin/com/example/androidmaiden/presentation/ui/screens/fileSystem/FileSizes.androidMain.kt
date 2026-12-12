package com.example.androidmaiden.presentation.ui.screens.fileSystem

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import java.text.NumberFormat

@Composable
internal actual fun formatFileNumber(value: Number, decimals: Int): String =
    NumberFormat.getNumberInstance(LocalConfiguration.current.locales[0]).apply {
        maximumFractionDigits = decimals
    }.format(value)
