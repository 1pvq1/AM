package com.example.androidmaiden.presentation.ui.features.character

import androidmaiden.composeapp.generated.resources.Res
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.androidmaiden.domain.character.*
import com.example.androidmaiden.domain.model.AvatarArtStyle
import com.example.androidmaiden.domain.model.CharacterAction
import com.example.androidmaiden.domain.model.PixelArtClips
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.jetbrains.compose.resources.ExperimentalResourceApi
import kotlinx.serialization.json.Json

class SvgAvatarTest {
    @OptIn(ExperimentalResourceApi::class)
    @Test
    fun bundledSvgLoadsAsNineRegisteredVectorLayers() = runTest {
        val svg = Res.readBytes(AvatarSvgResource).decodeToString()
        assertFalse("<image" in svg)
        assertTrue("""viewBox="0 0 512 1024"""" in svg)
        val layers = parseAvatarSvg(svg)
        assertEquals(IllustrationLayer.entries.toSet(), layers.keys)
        layers.values.forEach { layer ->
            assertEquals(512f, layer.viewportWidth)
            assertEquals(1024f, layer.viewportHeight)
            assertTrue(layer.root.size > 0)
        }
    }

    @Test
    fun svgAndBitmapStylesShareActionsAndHaveDistinctPreferences() = runTest {
        val raster = AvatarArtStyle.DETAILED_25D
        val svg = AvatarArtStyle.DETAILED_SVG
        val catalog = BundledCharacterActionCatalog()
        val registry = requireNotNull(catalog.load())
        assertSame(registry, catalog.load())
        assertEquals(registry.actions(raster.characterBackend), registry.actions(svg.characterBackend))
        val bindings = registry.actions(CharacterBackend.PIXEL_ATLAS).map { it.binding as RendererBinding.PixelAtlas }
        assertEquals(CharacterAction.entries, bindings.map { it.atlas })
        bindings.forEach { assertEquals(PixelArtClips[it.atlas].durationMs, it.timing.durationMs) }
        assertEquals(raster, AvatarArtStyle.fromPreference("detailed_25d"))
        assertEquals(svg, AvatarArtStyle.fromPreference("detailed_svg"))
    }

    @Test
    fun layeredMotionsReturnToNeutralAndExitFromTheCurrentSample() = runTest {
        val registry = requireNotNull(BundledCharacterActionCatalog().load())
        registry.actions(CharacterBackend.LAYERED).filter { it.id != ActionId.Idle }.forEach { action ->
            val timing = action.binding.timing
            val track = BodyTrack(action.id, durationMs = timing.durationMs)
            val first = sampleLayeredPose(action, track)
            val last = sampleLayeredPose(action, track.copy(positionMs = timing.durationMs.toDouble()))
            assertEquals(first, last, action.id.toString())
            val playing = track.copy(positionMs = timing.enterMs + timing.loopMs * 0.3)
            val beforeExit = sampleLayeredPose(action, playing)
            assertEquals(beforeExit, sampleLayeredPose(action, playing.copy(stage = MotionStage.EXIT)))
            val afterExit = sampleLayeredPose(action, playing.copy(stage = MotionStage.EXIT, poseWeight = 0f))
            assertEquals(0f, afterExit.rollDegrees, absoluteTolerance = 0.0001f)
            assertEquals(1f, afterExit.verticalScale)
            assertEquals(0f, afterExit.wave?.blend ?: 0f)
        }
    }

    @OptIn(ExperimentalResourceApi::class)
    @Test
    fun optionalNativeRendererNeedsBothRuntimeAndRigBindings() = runTest {
        val manifest = Json.decodeFromString<ActionManifest>(Res.readBytes(CharacterManifestResource).decodeToString())
        val idle = manifest.actions.first()
        val native = RendererBinding.Rive(
            "avatar.riv", "Avatar", "Main", MotionParts("enter", "loop", "exit"),
            timing = MotionTiming(200, 800, 200), entryPose = manifest.neutralPose, exitPose = manifest.neutralPose
        )
        val registry = ActionRegistry(manifest.copy(actions = listOf(idle.copy(bindings = idle.bindings + native)) + manifest.actions.drop(1)))
        val fake = object : NativeCharacterRenderer {
            @Composable
            override fun Render(
                readFrame: () -> CharacterRenderState, bindingFor: (ActionId) -> RendererBinding?,
                zoom: Float, modifier: Modifier
            ) = Unit
        }
        val factory = NativeCharacterRendererFactory { fake }
        assertNull(resolveCharacterRenderer(CharacterBackend.LAYERED, CharacterBackend.RIVE, ActionRegistry(manifest), factory).native)
        assertNull(resolveCharacterRenderer(CharacterBackend.LAYERED, CharacterBackend.RIVE, registry, platformCharacterRenderers()).native)
        val selected = resolveCharacterRenderer(CharacterBackend.LAYERED, CharacterBackend.RIVE, registry, factory)
        assertEquals(CharacterBackend.RIVE, selected.backend)
        assertSame(fake, selected.native)
    }
}
