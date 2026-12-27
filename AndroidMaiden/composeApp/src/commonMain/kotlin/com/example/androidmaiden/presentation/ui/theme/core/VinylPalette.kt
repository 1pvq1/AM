package com.example.androidmaiden.presentation.ui.theme.core

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color

/** Warm paper, walnut and brushed aluminium for the turntable and its controls. */
internal object VinylPalette {
    val paper = Color(0xFFF8EBD4)
    val gold = Color(0xFFFFC37C)
    val brass = Color(0xFF976536)
    val light = Color(0xFFFF9747)
    val lamp = Color(0xFFFB5321)
    val label = Color(0xFFB34628)
    val base = Color(0xFF1C1917)
    val panel = Color(0xFF322C27)
    val wood = listOf(Color(0xFF4F291C), Color(0xFF9C5B32), Color(0xFF724126), Color(0xFF472319))
    val metal = listOf(Color(0xFF504E4C), Color(0xFFE7DDC7), Color(0xFF98948C),
        Color(0xFFF6F0DE), Color(0xFF777673), Color(0xFF343536))
    val steel = Color(0xFFA7A59D)
    val darkSteel = Color(0xFF454446)
    val rubber = Color(0xFF282727)
    val black = Color(0xFF0D0D0F)
    val gloss = Color(0xFF46464B)
    val scheme = darkColorScheme(primary = gold, onPrimary = base, secondary = paper,
        secondaryContainer = darkSteel, onSecondaryContainer = paper,
        surface = base, background = base, surfaceContainer = panel, surfaceContainerHigh = panel,
        onBackground = paper, onSurface = paper, onSurfaceVariant = Color(0xFFCCBBA9),
        outlineVariant = Color(0xFF66584B))
}
