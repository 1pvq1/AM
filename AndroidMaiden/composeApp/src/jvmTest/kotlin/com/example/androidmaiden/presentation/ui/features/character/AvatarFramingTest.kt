package com.example.androidmaiden.presentation.ui.features.character

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import com.example.androidmaiden.domain.character.CharacterRenderState
import com.example.androidmaiden.domain.model.AvatarArtStyle
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.jetbrains.skia.EncodedImageFormat

class AvatarFramingTest {
    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun rendersAllPresetsInCompactAndWideStages() = runBlocking {
        val report = Path.of("build", "reports", "avatar-framing")
        Files.createDirectories(report)
        for (style in AvatarArtStyle.entries) {
            for ((name, stage) in listOf("compact" to Size(290f, 310f), "wide" to Size(620f, 470f))) {
                val zoom = mutableStateOf(0f)
                val scene = ImageComposeScene(stage.width.toInt(), stage.height.toInt(), density = Density(1f)) {
                    val modifier = Modifier.fillMaxSize()
                    val frame = { CharacterRenderState() }
                    when (style) {
                        AvatarArtStyle.PIXEL_ART -> CharacterSprite(null, frame, zoom.value, modifier)
                        AvatarArtStyle.ILLUSTRATION ->
                            IllustrationAvatar(rememberIllustrationImages(null), null, frame, zoom.value, modifier)
                        AvatarArtStyle.DETAILED_25D -> DetailedAvatar(null, frame, zoom.value, modifier)
                        AvatarArtStyle.DETAILED_SVG -> SvgAvatar(null, frame, zoom.value, modifier)
                    }
                }
                try {
                    withTimeout(7_000) {
                        while (!scene.capture().hasPortrait()) delay(20)
                    }
                    for (preset in AvatarFraming.entries) {
                        zoom.value = preset.zoom
                        val image = scene.capture()
                        val margin = if (style.usesIllustrationRig) 8f else 0f
                        val view = avatarCamera(style, stage, zoom.value, margin).viewport
                        val context = "$style $name $preset"
                        assertTrue(image.hasPortrait(), context)
                        for (y in 0 until image.height) for (x in 0 until image.width) {
                            if (x < view.left - 1 || x > view.right + 1 || y < view.top - 1 || y > view.bottom + 1) {
                                assertTrue(image.getRGB(x, y) ushr 24 == 0, context)
                            }
                        }
                        ImageIO.write(image, "png", report.resolve("$style-$name-$preset.png").toFile())
                    }
                } finally {
                    scene.close()
                }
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

    private fun BufferedImage.hasPortrait(): Boolean = getRGB(0, 0, width, height, null, 0, width)
        .count { pixel ->
            val red = pixel ushr 16 and 255
            val green = pixel ushr 8 and 255
            val blue = pixel and 255
            pixel ushr 24 > 128 && green - red >= 8 && green - blue >= 8
        } > 200
}
