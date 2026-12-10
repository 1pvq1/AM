package com.example.androidmaiden.presentation.ui.theme.core

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp

internal object ChatSpacing {
    val hairline = 1.dp
    val tiny = 4.dp
    val small = 8.dp
    val medium = 12.dp
    val large = 16.dp
    val section = 24.dp
    val ringStroke = 2.dp
}

internal object ChatLayout {
    val readingWidth = 840.dp
    val bubbleWidth = 672.dp
    val promptBubbleWidth = 440.dp
    val historyWidth = 288.dp
    val historyDrawerWidth = 320.dp
    val labelledDockWidth = 560.dp
    val headerHeight = 56.dp
    val detailWidth = 620.dp
    val detailGridWidth = 500.dp
    val avatarSize = 32.dp
    val iconSize = 20.dp
    val contextSize = 28.dp
    val contextGlyphSize = 14.dp
    val messageIndent = avatarSize + ChatSpacing.small
}

internal object ChatOpacity {
    const val overlay = 0.94f
    const val selected = 0.38f
    const val outline = 0.75f
}

internal val ColorScheme.chatIncoming get() = lerp(surface, onSurface, 0.035f)
internal val ColorScheme.chatOutgoing get() = lerp(surface, onSurface, 0.075f)
internal val ColorScheme.chatPanel get() = lerp(surface, onSurface, 0.05f)
internal val ColorScheme.chatOutline get() = outlineVariant.copy(alpha = ChatOpacity.outline)

internal fun TextStyle.withTabularFigures() = copy(fontFeatureSettings = "tnum")
