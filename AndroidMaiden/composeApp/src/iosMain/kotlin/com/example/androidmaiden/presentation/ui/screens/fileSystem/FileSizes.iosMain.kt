package com.example.androidmaiden.presentation.ui.screens.fileSystem

import androidx.compose.runtime.Composable
import platform.Foundation.NSNumber
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterDecimalStyle

@Composable
internal actual fun formatFileNumber(value: Number, decimals: Int): String =
    NSNumberFormatter().apply {
        numberStyle = NSNumberFormatterDecimalStyle
        maximumFractionDigits = decimals.toULong()
    }.stringFromNumber(
        if (value is Long) NSNumber(longLong = value) else NSNumber(double = value.toDouble())
    ) ?: value.toString()
