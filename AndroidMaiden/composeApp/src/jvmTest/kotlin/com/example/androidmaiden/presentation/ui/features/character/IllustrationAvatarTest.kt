package com.example.androidmaiden.presentation.ui.features.character

import androidmaiden.composeapp.generated.resources.Res
import com.example.androidmaiden.domain.character.ActionId
import com.example.androidmaiden.domain.character.CharacterBackend
import com.example.androidmaiden.domain.character.RendererBinding
import com.example.androidmaiden.domain.character.characterBackend
import com.example.androidmaiden.domain.model.AvatarArtStyle
import java.nio.ByteBuffer
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.jetbrains.compose.resources.ExperimentalResourceApi

class IllustrationAvatarTest {
    @OptIn(ExperimentalResourceApi::class)
    @Test
    fun inspectedClipsUseRegisteredFramesAndUninspectedClipsStayPlanned() = runTest {
        val style = AvatarArtStyle.fromPreference("illustration_2d")
        assertEquals(AvatarArtStyle.ILLUSTRATION, style)
        assertEquals(CharacterBackend.ILLUSTRATION_FRAMES, style.characterBackend)
        val registry = requireNotNull(BundledCharacterActionCatalog().load())
        val actions = registry.actions(style.characterBackend)
        val planned = registry.plannedActions(style.characterBackend)
        assertEquals(23, actions.size)
        assertEquals(11, planned.size)
        planned.forEach { assertNull(registry[style.characterBackend, it.id]) }
        assertEquals(85, actions.sumOf { (it.binding as RendererBinding.IllustrationFrames).timeline.frameCount })

        for (action in actions) {
            val binding = action.binding as RendererBinding.IllustrationFrames
            assertEquals(binding.frameDurationsMs.sum(), binding.timing.durationMs)
            repeat(binding.timeline.frameCount) { index ->
                val header = ByteBuffer.wrap(Res.readBytes(binding.framePath(index)))
                assertEquals(0x89504E47.toInt(), header.getInt(0))
                assertEquals(1024, header.getInt(16))
                assertEquals(1536, header.getInt(20))
            }
        }
        val neutral = registry[style.characterBackend, ActionId.Idle]?.binding as RendererBinding.IllustrationFrames
        assertEquals(NeutralIllustrationFrame, neutral.framePath(0))
        val image = ImageIO.read(Res.readBytes(NeutralIllustrationFrame).inputStream())
        assertTrue(image.colorModel.hasAlpha())
        assertEquals(0, image.getRGB(0, 0) ushr 24)
        val wave = registry[style.characterBackend, ActionId.Wave]?.binding as RendererBinding.IllustrationFrames
        assertEquals(listOf(180, 120, 110, 110, 110, 220), wave.frameDurationsMs)
        assertEquals(0, wave.timeline.frameIndexAt(179.999))
        assertEquals(1, wave.timeline.frameIndexAt(180.0))
        assertEquals(5, wave.timeline.frameIndexAt(630.0))
    }
}
