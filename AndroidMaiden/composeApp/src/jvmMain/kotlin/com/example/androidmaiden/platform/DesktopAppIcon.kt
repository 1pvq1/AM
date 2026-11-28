package com.example.androidmaiden.platform

import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.painter.*
import androidx.compose.ui.unit.*
import java.awt.Taskbar
import java.awt.image.*
import kotlinx.coroutines.*
import kotlinx.coroutines.swing.*

/** Updates the running Dock tile using the same Compose artwork as the window and picker. */
internal suspend fun applyDockIcon(painter: Painter) {
    try {
        withContext(Dispatchers.Swing) {
            if (Taskbar.isTaskbarSupported()) {
                val taskbar = Taskbar.getTaskbar()
                if (taskbar.isSupported(Taskbar.Feature.ICON_IMAGE)) taskbar.iconImage = painter.toDockImage()
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        System.getLogger("AndroidMaiden").log(System.Logger.Level.WARNING, "Could not update the Dock icon", error)
    }
}

/** Renders raster and vector icons on a transparent square for AWT. */
private fun Painter.toDockImage(): BufferedImage {
    val dimension = 512
    val bitmap = ImageBitmap(dimension, dimension)
    val iconSize = Size(dimension.toFloat(), dimension.toFloat())
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), iconSize) {
        with(this@toDockImage) { draw(iconSize) }
    }
    val pixels = IntArray(dimension * dimension)
    bitmap.readPixels(pixels)
    return BufferedImage(dimension, dimension, BufferedImage.TYPE_INT_ARGB).apply {
        setRGB(0, 0, dimension, dimension, pixels, 0, dimension)
    }
}

