package com.example.androidmaiden.presentation.ui.features.character

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect

/**
 * Cover the original upper lashes as the lids travel. Each aperture retains its own corner line.
 * The iris stays at full contrast until covered, then the painted closed plate takes over.
 */
internal fun DrawScope.drawMovingLids(
    atlas: ImageBitmap,
    closure: Float,
    sleepy: Boolean,
    drawClosed: DrawScope.() -> Unit
) {
    if (closure < 0.035f) return
    if (closure >= 0.91f) {
        if (sleepy) {
            clipRect(218f, 142f, 266f, 176f) { drawClosed() }
            clipRect(274f, 137f, 319f, 170f) { drawClosed() }
        } else drawClosed()
        return
    }
    val t = closure / 0.91f
    val shield = Path()
    val lashes = Path()
    fun lid(outer: Float, inner: Float, baseline: Float, side: Float) {
        val x = outer + side * 2.1f * t
        val middle = (outer + inner) * 0.5f
        val start = baseline + t * 4f
        val end = baseline - 3f + t * 5f
        val bend = if (sleepy) baseline - 4f else baseline - 18.5f
        val control = bend + (baseline + 9f - bend) * t
        shield.apply {
            moveTo(outer - 3f * side, baseline - 8f)
            quadraticTo(middle, baseline - 19f, inner + side * 3f, baseline - 12f)
            lineTo(inner + side * 3f, end)
            lineTo(inner, end)
            quadraticTo(middle, control, x, start)
            lineTo(outer - 3f * side, start)
            close()
        }
        val thickness = 4.6f - 1.7f * t
        lashes.apply {
            moveTo(x - 3.8f * side, start - 1.6f)
            lineTo(x + 1.4f * side, start - thickness)
            quadraticTo(middle, control - thickness, inner, end - 0.6f)
            quadraticTo(middle, control + 1f, x + 2f * side, start + 0.8f)
            lineTo(x - side, start + 1.2f)
            lineTo(x + 0.4f * side, start)
            close()
        }
    }
    lid(229f, 256f, 159f, 1f)
    lid(308f, 281f, 153.5f, -1f)
    clipPath(shield) { drawTile(atlas, MotionTile.LID_SKIN) }
    drawPath(lashes, Color(0xFF341C15))
}
