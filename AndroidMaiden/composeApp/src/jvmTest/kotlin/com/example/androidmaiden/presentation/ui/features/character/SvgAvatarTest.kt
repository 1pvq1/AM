package com.example.androidmaiden.presentation.ui.features.character

import androidmaiden.composeapp.generated.resources.Res
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.jetbrains.skia.EncodedImageFormat
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import org.jetbrains.compose.resources.ExperimentalResourceApi
import kotlinx.serialization.json.Json

class SvgAvatarTest {
    @OptIn(ExperimentalResourceApi::class)
    @Test
    fun bundledSvgLoadsAsRegisteredVectorLayers() = runTest {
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
        assertEquals(registry.plannedActions(raster.characterBackend), registry.plannedActions(svg.characterBackend))
        val bindings = registry.actions(CharacterBackend.PIXEL_ATLAS).map { it.binding as RendererBinding.PixelAtlas }
        assertEquals(CharacterAction.entries, bindings.map { it.atlas })
        bindings.forEach { assertEquals(PixelArtClips[it.atlas].durationMs, it.timing.durationMs) }
        assertEquals(raster, AvatarArtStyle.fromPreference("detailed_25d"))
        assertEquals(svg, AvatarArtStyle.fromPreference("detailed_svg"))
    }

    @Test
    fun bundledRoadmapEntriesStayOutOfPlaybackAndToolOffers() = runTest {
        val registry = requireNotNull(BundledCharacterActionCatalog().load())
        val layered = registry.actions(CharacterBackend.LAYERED)
        val waves = layered.filter { (it.binding as RendererBinding.Layered).pose.isWave }
        assertEquals(listOf("Standard", "RightHand", "BothHands"), waves.map { it.id.variant })
        assertEquals(listOf(ActionId.Idle, ActionId.ShyTap), (layered - waves.toSet()).map { it.id })
        assertTrue(waves.all { it.binding.timing == MotionTiming(300, 640, 300) })
        for (backend in listOf(CharacterBackend.PIXEL_ATLAS, CharacterBackend.ILLUSTRATION_FRAMES)) {
            assertEquals(listOf(ActionId.Wave), registry.actions(backend).filter { ActionTag.WAVE in it.variant.tags }.map { it.id })
        }
        assertEquals(setOf(CharacterIntent.GREET, CharacterIntent.WAVE, CharacterIntent.REACT),
            CharacterAgentTools.supportedIntents(layered))
        assertEquals(setOf(CharacterIntent.GREET, CharacterIntent.WAVE),
            CharacterAgentTools.supportedIntents(registry.actions(CharacterBackend.PIXEL_ATLAS)))
        val retired = setOf(
            ActionId(ActionCategory.IDLE_ACTIVITY, "ShiftWeight", "Left"),
            ActionId(ActionCategory.IDLE_ACTIVITY, "ShiftWeight", "Right"),
            ActionId(ActionCategory.ETIQUETTE, "Bow", "HalfBow_15deg")
        )
        for (backend in listOf(CharacterBackend.PIXEL_ATLAS, CharacterBackend.LAYERED)) {
            val planned = registry.plannedActions(backend).map { it.id }
            if (backend == CharacterBackend.PIXEL_ATLAS) assertEquals(34, planned.size + registry.actions(backend).size)
            else {
                val preview = registry.forPreview().actions(backend)
                assertEquals(14, preview.size)
                assertEquals(16, planned.size)
                assertTrue(preview.containsAll(layered))
                assertTrue(planned.none { it.category == ActionCategory.LOCOMOTION })
                (preview - layered.toSet()).forEach {
                    assertTrue((it.binding as RendererBinding.Layered).previewOnly)
                    assertNull(registry[backend, it.id])
                }
            }
            assertTrue(planned.containsAll(retired))
            planned.forEach { assertNull(registry[backend, it]) }
        }
    }

    @Test
    fun articulatedWaveReturnsToNeutralAndExitsFromTheCurrentSample() = runTest {
        val registry = requireNotNull(BundledCharacterActionCatalog().load())
        for (action in registry.actions(CharacterBackend.LAYERED).filter { (it.binding as RendererBinding.Layered).pose.isWave }) {
            val timing = action.binding.timing
            val track = BodyTrack(action.id, durationMs = timing.durationMs)
            val first = requireNotNull(sampleLayeredWave(action, track))
            val last = sampleLayeredWave(action, track.copy(positionMs = timing.durationMs.toDouble()))
            assertEquals(first, last)
            assertEquals(0f, first.lift)
            for (ms in listOf(150.0, timing.enterMs + timing.loopMs * 0.3, 1090.0)) {
                val playing = track.copy(positionMs = ms)
                val beforeExit = requireNotNull(sampleLayeredWave(action, playing))
                assertTrue(beforeExit.lift > 0f)
                assertEquals(beforeExit, sampleLayeredWave(action, playing.copy(stage = MotionStage.EXIT)))
                val reduced = requireNotNull(sampleLayeredWave(action, playing.copy(poseWeight = 0.5f)))
                assertEquals(beforeExit.lift * 0.5f, reduced.lift)
                assertEquals(0f, requireNotNull(sampleLayeredWave(action, playing.copy(poseWeight = 0f))).lift)
            }
            assertNull(sampleLayeredWave(action, track.copy(action = ActionId.ShyTap)))
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun bothRenderersShowTheSelectedHandsAtFullBodyAndWaistUpZoom() = runBlocking {
        val registry = requireNotNull(BundledCharacterActionCatalog().load())
        val waves = registry.actions(CharacterBackend.LAYERED).filter { (it.binding as RendererBinding.Layered).pose.isWave }
        val bound = mutableStateOf(waves.first())
        val frame = mutableStateOf(CharacterRenderState())
        val zoom = mutableStateOf(0f)
        val stage = Size(520f, 640f)
        for (vector in listOf(false, true)) {
            // Readiness is checked against the full-body camera for each renderer.
            zoom.value = 0f
            frame.value = CharacterRenderState()
            val scene = ImageComposeScene(stage.width.toInt(), stage.height.toInt(), density = Density(1f)) {
                val modifier = Modifier.fillMaxSize()
                if (vector) SvgAvatar(bound.value, { frame.value }, zoom.value, modifier)
                else DetailedAvatar(bound.value, { frame.value }, zoom.value, modifier)
            }
            try {
                fun capture(): BufferedImage {
                    Snapshot.sendApplyNotifications()
                    scene.render().close()
                    return scene.render().use { snapshot ->
                        requireNotNull(snapshot.encodeToData(EncodedImageFormat.PNG)).use { data ->
                            ImageIO.read(data.bytes.inputStream())
                        }
                    }
                }
                val normal = avatarCamera(AvatarArtStyle.DETAILED_25D, stage, 0f, 8f)
                withTimeout(7000) {
                    // SVG loading is asynchronous. Wait until the neutral face is on screen.
                    while (skinPixels(capture(), normal, 222, 315, 141, 205) < 50) delay(20)
                }
                for (level in listOf(0f, 0.5f)) {
                    zoom.value = level
                    val camera = avatarCamera(AvatarArtStyle.DETAILED_25D, stage, level, 8f)
                    frame.value = CharacterRenderState()
                    val still = capture()
                    val rightRest = skinPixels(still, camera, 100, 198, 135, 229)
                    val leftRest = skinPixels(still, camera, 345, 452, 135, 229)
                    for (action in waves) {
                        bound.value = action
                        frame.value = CharacterRenderState(body = BodyTrack(action.id, positionMs = 320.0, durationMs = 1240))
                        val wave = capture()
                        val rightDelta = skinPixels(wave, camera, 100, 198, 135, 229) - rightRest
                        val leftDelta = skinPixels(wave, camera, 345, 452, 135, 229) - leftRest
                        val expected = (action.binding as RendererBinding.Layered).pose
                        val context = "vector=$vector zoom=$level motion=${action.id} right=$rightDelta left=$leftDelta"
                        assertEquals(expected != LayeredPose.WAVE, rightDelta > 100, context)
                        assertEquals(expected != LayeredPose.WAVE_RIGHT, leftDelta > 100, context)
                    }
                }
            } finally {
                scene.close()
            }
        }
    }

    private fun skinPixels(image: BufferedImage, camera: AvatarCamera, x0: Int, x1: Int, y0: Int, y1: Int): Int {
        val topLeft = camera.origin + Offset(x0.toFloat(), y0.toFloat()) * camera.scale
        val bottomRight = camera.origin + Offset(x1.toFloat(), y1.toFloat()) * camera.scale
        var count = 0
        for (y in topLeft.y.toInt() until bottomRight.y.toInt()) {
            for (x in topLeft.x.toInt() until bottomRight.x.toInt()) {
                val color = image.getRGB(x, y)
                val r = color ushr 16 and 255
                val g = color ushr 8 and 255
                val b = color and 255
                if (color ushr 24 >= 200 && r > 190 && r - g > 22 && g - b > 17) count++
            }
        }
        return count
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
