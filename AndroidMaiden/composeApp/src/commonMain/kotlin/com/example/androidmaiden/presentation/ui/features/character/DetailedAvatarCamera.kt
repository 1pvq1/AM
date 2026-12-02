package com.example.androidmaiden.presentation.ui.features.character

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.character.CharacterPointer

internal val DetailedAvatarMargin = 8.dp

// Rig coordinates include space for the moving hair and lifted hand.
private val fullBodyBounds = Rect(16f, 10f, 504f, 1006f)
private val waistUpBounds = Rect(100f, 10f, 475f, 398f)
private val eyeLine = Offset(270f, 154f)

internal data class DetailedAvatarCamera(val viewport: Rect, val origin: Offset, val scale: Float)

internal fun detailedAvatarPointer(position: Offset, camera: DetailedAvatarCamera): CharacterPointer {
    val eyes = camera.origin + eyeLine * camera.scale
    return CharacterPointer(position.x, position.y, camera.viewport.width, camera.viewport.height, eyes.x, eyes.y)
}

internal fun detailedAvatarCamera(stage: Size, zoom: Float, margin: Float): DetailedAvatarCamera {
    val fraction = zoom.coerceIn(0f, 1f)
    fun blend(full: Float, close: Float) = full + (close - full) * fraction
    val crop = Rect(
        blend(fullBodyBounds.left, waistUpBounds.left),
        blend(fullBodyBounds.top, waistUpBounds.top),
        blend(fullBodyBounds.right, waistUpBounds.right),
        blend(fullBodyBounds.bottom, waistUpBounds.bottom)
    )
    val inset = margin.coerceAtMost(minOf(stage.width, stage.height) * 0.1f)
    val scale = minOf((stage.width - inset * 2f) / crop.width, (stage.height - inset * 2f) / crop.height)
    val fitted = Size(crop.width * scale, crop.height * scale)
    val topLeft = Offset((stage.width - fitted.width) * 0.5f, (stage.height - fitted.height) * 0.5f)
    return DetailedAvatarCamera(Rect(topLeft, fitted), topLeft - crop.topLeft * scale, scale)
}
