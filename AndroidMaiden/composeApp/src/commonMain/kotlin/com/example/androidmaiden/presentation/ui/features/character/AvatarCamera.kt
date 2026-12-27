package com.example.androidmaiden.presentation.ui.features.character

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.character.CharacterPointer
import com.example.androidmaiden.domain.model.AvatarArtStyle

internal val AvatarCameraMargin = 8.dp

internal enum class AvatarFraming(val zoom: Float, val labelId: String) {
    FULL_BODY(0f, "avatar_zoom_full_body"),
    WAIST_UP(0.5f, "avatar_zoom_waist_up"),
    AVATAR(1f, "avatar_zoom_avatar")
}

private data class AvatarCrops(val full: Rect, val waist: Rect, val avatar: Rect)

// Coordinates refer to a sprite cell, a painted frame, or the shared PNG/SVG rig.
private val pixelCrops = AvatarCrops(
    Rect(0f, 0f, SPRITE_WIDTH.toFloat(), SPRITE_HEIGHT.toFloat()),
    Rect(20f, 40f, 300f, 318f),
    Rect(72f, 50f, 240f, 254f)
)
private val paintedCrops = AvatarCrops(
    Rect(0f, 0f, IllustrationWidth.toFloat(), IllustrationHeight.toFloat()),
    Rect(170f, 162f, 854f, 726f),
    Rect(325f, 170f, 716f, 557f)
)
private val layeredCrops = AvatarCrops(
    // Clearance includes the turning fingers halfway through a double wave, before the hands rise.
    Rect(0f, 1f, 540f, 1006f),
    Rect(10f, 1f, 530f, 476f),
    Rect(146f, 1f, 395f, 281f)
)
private val layeredEyeLine = Offset(270f, 154f)

internal data class AvatarCamera(val viewport: Rect, val origin: Offset, val scale: Float) {
    fun project(point: Offset): Offset = origin + point * scale
}

internal fun detailedAvatarPointer(position: Offset, camera: AvatarCamera): CharacterPointer {
    val eyes = camera.project(layeredEyeLine)
    return CharacterPointer(position.x, position.y, camera.viewport.width, camera.viewport.height, eyes.x, eyes.y)
}

internal fun avatarCamera(
    style: AvatarArtStyle,
    stage: Size,
    zoom: Float,
    margin: Float,
    backdrop: Boolean = false
): AvatarCamera {
    val crops = when (style) {
        AvatarArtStyle.PIXEL_ART -> pixelCrops
        AvatarArtStyle.ILLUSTRATION -> paintedCrops
        AvatarArtStyle.DETAILED_25D, AvatarArtStyle.DETAILED_SVG -> layeredCrops
    }
    val framing = zoom.coerceIn(0f, 1f)
    val progress = framing * 2f
    val from = if (progress <= 1f) crops.full else crops.waist
    val to = if (progress <= 1f) crops.waist else crops.avatar
    val fraction = if (progress <= 1f) progress else progress - 1f
    fun blend(start: Float, end: Float) = start + (end - start) * fraction
    val crop = Rect(
        blend(from.left, to.left), blend(from.top, to.top),
        blend(from.right, to.right), blend(from.bottom, to.bottom)
    )
    // Bias portrait close-ups upward in chat using window geometry alone.
    val cameraHeight = stage.height * if (backdrop) 1f - 0.27f * framing else 1f
    val inset = margin.coerceAtMost(minOf(stage.width, cameraHeight) * 0.1f)
    val scale = minOf((stage.width - inset * 2f) / crop.width, (cameraHeight - inset * 2f) / crop.height)
    val fitted = Size(crop.width * scale, crop.height * scale)
    val topLeft = Offset((stage.width - fitted.width) * 0.5f, (cameraHeight - fitted.height) * 0.5f)
    return AvatarCamera(Rect(topLeft, fitted), topLeft - crop.topLeft * scale, scale)
}
