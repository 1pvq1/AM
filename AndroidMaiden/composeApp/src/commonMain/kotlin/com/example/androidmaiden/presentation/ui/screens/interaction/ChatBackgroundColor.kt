package com.example.androidmaiden.presentation.ui.screens.interaction

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.example.androidmaiden.domain.model.ChatBackground

@Composable
internal fun ChatBackground.surfaceColor(): Color {
    val colors = MaterialTheme.colorScheme
    val tint = when (this) {
        ChatBackground.DEFAULT -> return colors.surface
        ChatBackground.MUTED -> return colors.surfaceContainer
        ChatBackground.COMPANION -> colors.secondaryContainer
        ChatBackground.ACCENT -> colors.tertiaryContainer
    }
    return tint.copy(alpha = 0.65f).compositeOver(colors.surface)
}

