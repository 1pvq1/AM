package com.example.androidmaiden.presentation.ui.screens.fileSystem

import androidx.compose.runtime.Composable
import java.text.NumberFormat

@Composable
internal actual fun formatFileNumber(value: Number, decimals: Int): String =
    NumberFormat.getNumberInstance().apply { maximumFractionDigits = decimals }.format(value)
