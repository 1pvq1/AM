package com.example.androidmaiden.presentation.ui.features.character

import androidmaiden.composeapp.generated.resources.Res
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import com.example.androidmaiden.domain.model.AvatarArtStyle
import com.example.androidmaiden.domain.character.CharacterRenderState
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.skia.EncodedImageFormat

class ExpressionPreviewAvatarTest {
    @OptIn(ExperimentalResourceApi::class)
    @Test
    fun bundledExpressionsHaveAlphaAndOnlyCoverTheFace() = runBlocking {
        for (filename in PreviewExpression.entries.map { it.filename } + "skin.png") {
            val image = ImageIO.read(Res.readBytes("$ExpressionPreviewDirectory/$filename").inputStream())
            assertEquals(RigWidth, image.width, filename)
            assertEquals(RigHeight, image.height, filename)
            assertTrue(image.colorModel.hasAlpha(), filename)
            val nontransparent = image.pixels().withIndex().filter { (_, color) -> color ushr 24 != 0 }
            assertTrue(nontransparent.size > 150, filename)
            assertTrue(nontransparent.any { (_, color) -> color ushr 24 == 255 }, filename)
            assertTrue(nontransparent.all { (index, _) ->
                index % RigWidth in 215..325 && index / RigWidth in 115..205
            }, filename)
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun bothRenderersApplyEveryExpressionAndRestoreTheOriginalBlink() = runBlocking {
        val expressions = PreviewExpression.entries.associateWith { loadExpressionPreview(it) }
        val stage = Size(520f, 640f)
        val selected = mutableStateOf<ExpressionPreviewLayers?>(null)
        val zoom = mutableStateOf(0f)
        val neutral = CharacterRenderState()
        val frame = mutableStateOf(neutral)
        val report = Path.of("build", "reports", "expression-preview")
        Files.createDirectories(report)
        for (vector in listOf(false, true)) {
            val style = if (vector) "svg" else "detailed"
            selected.value = null
            zoom.value = 0f
            val scene = ImageComposeScene(stage.width.toInt(), stage.height.toInt(), density = Density(1f)) {
                val modifier = Modifier.fillMaxSize()
                if (vector) SvgAvatar(null, { frame.value }, zoom.value, modifier, selected.value)
                else DetailedAvatar(null, { frame.value }, zoom.value, modifier, selected.value)
            }
            try {
                withTimeout(7_000) {
                    val face = avatarCamera(AvatarArtStyle.DETAILED_25D, stage, 0f, 8f).let { it.origin + Offset(273f, 178f) * it.scale }
                    while (scene.capture().getRGB(face.x.toInt(), face.y.toInt()) ushr 24 == 0) delay(20)
                }
                for (level in listOf(0f, 1f)) {
                    val size = if (level == 0f) "full-body" else "waist-up"
                    zoom.value = level
                    val camera = avatarCamera(AvatarArtStyle.DETAILED_25D, stage, level, 8f)
                    val topLeft = camera.origin + Offset(211f, 111f) * camera.scale
                    val bottomRight = camera.origin + Offset(329f, 210f) * camera.scale
                    val original = scene.capture()
                    val originalPixels = original.pixels()
                    ImageIO.write(original, "png", report.resolve("$style-$size-original.png").toFile())
                    val uniqueFaces = mutableSetOf<Int>()
                    for ((expression, layers) in expressions) {
                        selected.value = layers
                        val image = scene.capture()
                        val pixels = image.pixels()
                        val changed = originalPixels.indices.filter { originalPixels[it] != pixels[it] }
                        val context = "$style $size ${expression.filename}"
                        assertTrue(changed.size > 20, context)
                        assertTrue(changed.all {
                            it % image.width in topLeft.x.toInt()..bottomRight.x.toInt() &&
                                it / image.width in topLeft.y.toInt()..bottomRight.y.toInt()
                        }, context)
                        assertTrue(uniqueFaces.add(pixels.contentHashCode()), context)
                        ImageIO.write(image, "png", report.resolve("$style-$size-${expression.filename}").toFile())
                    }
                    val held = scene.capture().pixels()
                    frame.value = neutral.copy(face = neutral.face.copy(blink = 1f))
                    assertTrue(held.contentEquals(scene.capture().pixels()), "$style holds the painted eyelids")
                    selected.value = null
                    assertTrue(!originalPixels.contentEquals(scene.capture().pixels()), "$style resumes blinking")
                    frame.value = neutral
                    assertTrue(originalPixels.contentEquals(scene.capture().pixels()), "$style restores the original face")
                }
            } finally {
                scene.close()
            }
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun ImageComposeScene.capture(): BufferedImage {
        Snapshot.sendApplyNotifications()
        render().close()
        return render().use { snapshot ->
            requireNotNull(snapshot.encodeToData(EncodedImageFormat.PNG)).use { data ->
                ImageIO.read(data.bytes.inputStream())
            }
        }
    }

    private fun BufferedImage.pixels(): IntArray = getRGB(0, 0, width, height, null, 0, width)
}
