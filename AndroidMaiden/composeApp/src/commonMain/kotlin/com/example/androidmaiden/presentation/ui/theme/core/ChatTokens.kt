package com.example.androidmaiden.presentation.ui.theme.core

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal typealias ChatSpacing = AppSpacing

internal object ChatMotion {
    const val emphasisMillis = 180
    const val contextRevealMillis = 1500L
    const val contextBreathHalfMillis = 1100
    const val contextPulseHalfMillis = 380
}

internal object ChatLayout {
    val segmentHeight = 184.dp
    val segmentTime = 60.dp
    val readingWidth = 840.dp
    val bubbleWidth = 672.dp
    val promptBubbleWidth = 440.dp
    val historyWidth = 288.dp
    val historyDrawerWidth = 320.dp
    val labelledDockWidth = 560.dp
    val modelIconThreshold = 112.dp
    val modelPillWidth = 320.dp
    val pickerListHeight = 304.dp
    val headerHeight = 56.dp
    val detailWidth = 620.dp
    val detailGridWidth = 500.dp
    val avatarSize = 32.dp
    val iconSize = 20.dp
    val compactDockWidth = 380.dp
    val compactControl = 40.dp
    val dockHeight = 48.dp
    val contextSize = 36.dp
    val contextReadoutWidth = 26.dp
    val contextGlyphSize = 14.dp
    val messageIndent = avatarSize + ChatSpacing.small
}

internal object ChatOpacity {
    const val gaugeGlow = 0.22f
    const val overlay = 0.94f
    const val selected = 0.38f
    const val outline = 0.75f
}

internal val ColorScheme.chatIncoming get() = lerp(surface, onSurface, 0.035f)
internal val ColorScheme.chatOutgoing get() = lerp(surface, onSurface, 0.075f)
internal val ColorScheme.chatPanel get() = lerp(surface, onSurface, 0.05f)
internal val ColorScheme.chatOutline get() = outlineVariant.copy(alpha = ChatOpacity.outline)

internal fun TextStyle.compactFigures() = copy(fontFeatureSettings = "tnum", letterSpacing = 0.sp)

internal fun TextStyle.withTabularFigures() = copy(fontFeatureSettings = "tnum")


internal val ColorScheme.chatReady get() =
    if (surface.luminance() > 0.5f) Color(0xFF16744B) else Color(0xFF71DBA3)


internal val ColorScheme.contextWarning get() =
    if (surface.luminance() > 0.5f) Color(0xFFA55B00) else Color(0xFFFFBD60)
