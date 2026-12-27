package com.example.androidmaiden.presentation.ui.features.character

import androidmaiden.composeapp.generated.resources.Res
import androidmaiden.composeapp.generated.resources.am_detailed_motion_v1
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import com.example.androidmaiden.domain.character.ActionId
import com.example.androidmaiden.domain.character.AnimationDirector
import com.example.androidmaiden.domain.character.BaseLayer
import com.example.androidmaiden.domain.character.BodyTrack
import com.example.androidmaiden.domain.character.BoundAction
import com.example.androidmaiden.domain.character.CharacterBackend
import com.example.androidmaiden.domain.character.CharacterInput
import com.example.androidmaiden.domain.character.CharacterInputResult
import com.example.androidmaiden.domain.character.CharacterRenderState
import com.example.androidmaiden.domain.character.LayeredMotion
import com.example.androidmaiden.domain.character.LayeredPose
import com.example.androidmaiden.domain.character.MotionStage
import com.example.androidmaiden.domain.character.RendererBinding
import com.example.androidmaiden.domain.character.sampleLayeredMotion
import com.example.androidmaiden.domain.model.AvatarArtStyle
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.getDrawableResourceBytes
import org.jetbrains.compose.resources.getSystemResourceEnvironment
import org.jetbrains.skia.EncodedImageFormat

class LayeredMotionTest {
    private val backend = CharacterBackend.LAYERED
    private val BoundAction.pose get() = (binding as RendererBinding.Layered).pose

    @OptIn(ExperimentalResourceApi::class)
    @Test
    fun registeredTilesAreDisjointAndJointsCoverTheirPivots() = runBlocking {
        val bytes = getDrawableResourceBytes(getSystemResourceEnvironment(), Res.drawable.am_detailed_motion_v1)
        val atlas = ImageIO.read(bytes.inputStream())
        assertEquals(512, atlas.width)
        assertEquals(512, atlas.height)
        assertTrue(atlas.colorModel.hasAlpha())
        val occupied = BooleanArray(atlas.width * atlas.height)
        for (tile in MotionTile.entries) {
            val rect = atlas.getSubimage(tile.src.x, tile.src.y, tile.size.width, tile.size.height)
            for (y in tile.src.y until tile.src.y + rect.height) for (x in tile.src.x until tile.src.x + rect.width) {
                val i = y * atlas.width + x
                check(!occupied[i]) { "Overlapping atlas slot $tile" }
                occupied[i] = true
            }
            assertTrue(rect.pixels().count { it ushr 24 > 230 } > 100, tile.name)
            fun covered(x: Int, y: Int, radius: Int) {
                for (dy in -radius..radius) for (dx in -radius..radius) {
                    if (dx * dx + dy * dy > radius * radius) continue
                    val alpha = rect.getRGB(x - tile.dst.x + dx, y - tile.dst.y + dy) ushr 24
                    assertTrue(alpha >= 220, "$tile uncovered at ${x+dx},${y+dy}")
                }
            }
            when (tile) {
                MotionTile.RIGHT_REST, MotionTile.LEFT_REST, MotionTile.RIGHT_UP, MotionTile.LEFT_UP -> covered(256, 360, 7)
                MotionTile.WRIST -> covered(256, 240, 4)
                MotionTile.SHOULDER_L -> covered(350, 243, 8)
                MotionTile.SHOULDER_R -> covered(198, 243, 8)
                MotionTile.PORCELAIN -> covered(270, 298, 6)
                else -> Unit
            }
        }
    }

    @Test
    fun previewInterruptsFromTheFrozenSampleAndReleasesTheCupBeforeSwitching() = runTest {
        val catalog = requireNotNull(BundledCharacterActionCatalog().load())
        val director = AnimationDirector(backgroundScope, preview = true)
        director.submit(CharacterInput.SetRegistry(catalog))
        director.submit(CharacterInput.UseBackend(backend))
        director.submit(CharacterInput.Visibility(true))
        val actions = director.registry.value!!.actions(backend)
        val tea = actions.single { it.pose == LayeredPose.INSPECT_TEA }
        assertEquals(5, catalog.actions(backend).size)
        assertEquals(14, actions.size)
        var time = 0L
        suspend fun step(ms: Long) {
            time += ms * 1_000_000
            director.frame(time)
        }
        step(0)
        for (ms in listOf(500L, 1770L, 3490L)) {
            assertEquals(CharacterInputResult.ACCEPTED, director.submit(CharacterInput.Select(tea.id, loop = true)))
            step(ms)
            val first = director.state.value.body
            val sample = tea.sampleLayeredMotion(first)
            assertTrue(sample.cupLift > 0f)
            if (ms == 1770L) director.submit(CharacterInput.Playing(false))
            director.submit(CharacterInput.Select(ActionId.Wave, loop = true))
            assertEquals(tea.id, director.state.value.body.action)
            assertEquals(sample, tea.sampleLayeredMotion(director.state.value.body))
            director.submit(CharacterInput.Playing(false))
            val paused = director.state.value
            step(2000)
            assertEquals(paused, director.state.value)
            director.submit(CharacterInput.Playing(true))
            step(0)
            director.submit(CharacterInput.Speed(2f))
            step(250)
            val lowering = director.state.value.body
            assertEquals(MotionStage.EXIT, lowering.stage)
            assertEquals(first.positionMs, lowering.positionMs)
            assertTrue(tea.sampleLayeredMotion(lowering).cupLift < sample.cupLift)
            step(249)
            assertTrue(tea.sampleLayeredMotion(director.state.value.body).cupGrip < 0.001f)
            step(1)
            assertEquals(ActionId.Wave, director.state.value.body.action)
            step(640)
            assertEquals(40.0, director.state.value.body.positionMs)
            director.submit(CharacterInput.StopAction)
            step(300)
            assertEquals(ActionId.Idle, director.state.value.body.action)
            director.submit(CharacterInput.Speed(1f))
        }
    }

    @Test
    fun jointTravelStaysBoundedAndBothGripSocketsRemainRegistered() = runTest {
        val registry = requireNotNull(BundledCharacterActionCatalog().load()).forPreview()
        for (action in registry.actions(backend)) {
            val duration = action.binding.timing.durationMs
            val initial = BodyTrack(action.id, durationMs = duration)
            assertEquals(LayeredMotion.Neutral, action.sampleLayeredMotion(initial))
            assertEquals(LayeredMotion.Neutral, action.sampleLayeredMotion(initial.copy(positionMs = duration.toDouble())))
            for (t in 0..duration step 4) {
                val frame = initial.copy(positionMs = t.toDouble())
                val m = action.sampleLayeredMotion(frame)
                assertEquals(LayeredMotion.Neutral, action.sampleLayeredMotion(frame.copy(poseWeight = 0f)))
                assertTrue(m.rollDegrees in -4f..4f && m.nod in -1f..1f && m.lean in -1f..1f)
                assertTrue(m.closeEyes in 0f..1f && m.expressionWeight in 0f..1f)
                if (m.cupGrip > 0f) {
                    val tea = TeaPose(m)
                    if (m.cupLift > 0f) assertEquals(1f, tea.contact)
                    for (arm in WaveArm.entries) {
                        val pose = tea.armPose(arm)
                        assertTrue(pose.forearmLength in 68f..143f, "reach at $t = ${pose.forearmLength}")
                        if (tea.contact == 1f) {
                            val angle = pose.forearmAngle * PI / 180
                            val wrist = pose.elbow + Offset(sin(angle).toFloat(), -cos(angle).toFloat()) * pose.forearmLength
                            assertTrue((wrist - tea.offset - Offset(270f + arm.side * 58f, 334f)).getDistance() < 0.001f)
                        }
                    }
                }
            }
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun rendersEveryPerformanceWithPlantedFeetAndNeutralSeams() = runBlocking {
        val actions = requireNotNull(BundledCharacterActionCatalog().load()).forPreview().actions(backend)
        val report = Files.createDirectories(Path.of("build", "reports", "layered-motion"))
        val stage = Size(600f, 760f)
        val zoom = mutableStateOf(0f)
        val current = mutableStateOf(actions.first())
        val frame = mutableStateOf(CharacterRenderState())
        val held = loadExpressionPreview(PreviewExpression.GENTLE_SMILE)
        val expression = mutableStateOf<ExpressionPreviewLayers?>(null)
        for (vector in listOf(false, true)) {
            val style = if (vector) "svg" else "png"
            zoom.value = 0f
            frame.value = CharacterRenderState()
            val scene = ImageComposeScene(stage.width.toInt(), stage.height.toInt(), density = Density(1f)) {
                if (vector) SvgAvatar(current.value, { frame.value }, zoom.value, Modifier.fillMaxSize(), expression.value)
                else DetailedAvatar(current.value, { frame.value }, zoom.value, Modifier.fillMaxSize(), expression.value)
            }
            try {
                fun capture(name: String? = null): BufferedImage {
                    Snapshot.sendApplyNotifications()
                    scene.render().close()
                    return scene.render().use { im ->
                        requireNotNull(im.encodeToData(EncodedImageFormat.PNG)).use { data ->
                            if (name != null) Files.write(report.resolve("$style-$name.png"), data.bytes)
                            ImageIO.read(data.bytes.inputStream())
                        }
                    }
                }
                val full = avatarCamera(AvatarArtStyle.DETAILED_25D, stage, 0f, 8f)
                val neck = full.project(Offset(275f, 214f))
                withTimeout(12_000) {
                    while (capture().getRGB(neck.x.toInt(), neck.y.toInt()) ushr 24 == 0) delay(20)
                }
                for (level in listOf(0f, 0.5f)) {
                    zoom.value = level
                    val view = if (level == 0f) "full" else "waist"
                    frame.value = CharacterRenderState()
                    val still = capture("$view-neutral")
                    val neutral = still.pixels()
                    val leg = full.project(Offset(0f, 812f)).y.toInt() * still.width
                    for (action in actions) {
                        current.value = action
                        val timing = action.binding.timing
                        val body = BodyTrack(action.id, durationMs = timing.durationMs)
                        fun sample(ms: Double) = CharacterRenderState(body = body.copy(positionMs = ms))
                        frame.value = sample(0.0)
                        assertTrue(neutral.contentEquals(capture().pixels()), "$style ${action.pose} entry")
                        frame.value = sample(timing.enterMs + timing.loopMs * 0.38).let {
                            if (action.pose == LayeredPose.NEUTRAL) it.copy(base = BaseLayer(1f, 1f, 1f, 1f, 1f))
                            else if (action.pose == LayeredPose.SHY) it.copy(
                                face = it.face.copy(expression = action.variant.expression, expressionWeight = 1f)
                            ) else it
                        }
                        val peak = capture("$view-${action.pose}").pixels()
                        assertTrue(peak.indices.count { neutral[it] != peak[it] } > 55, "$style ${action.pose} visible")
                        if (level == 0f) {
                            assertTrue((leg until peak.size).all { neutral[it] == peak[it] }, "feet ${action.id}")
                            for (join in listOf(550f, 758f)) {
                                val center = full.project(Offset(263f, join))
                                for (y in center.y.toInt() - 2..center.y.toInt() + 2) {
                                    for (x in center.x.toInt() - 45..center.x.toInt() + 45) {
                                        assertTrue(peak[y * still.width + x] ushr 24 >= 248,
                                            "$style ${action.pose} fabric gap at $x, $y")
                                    }
                                }
                            }
                        }
                        if (action.pose == LayeredPose.INSPECT_TEA || action.pose == LayeredPose.WAVE_BOTH) {
                            expression.value = held
                            for (t in listOf(0.04, 0.15, 0.21, 0.24, 0.28, 0.32, 0.45, 0.47, 0.52, 0.72, 0.88)) {
                                frame.value = sample(t * timing.enterMs)
                                val image = capture("$view-${action.pose}-${(t*100).toInt()}")
                                val viewport = avatarCamera(AvatarArtStyle.DETAILED_25D, stage, level, 8f).viewport
                                for (x in listOf(viewport.left.toInt() + 1, viewport.right.toInt() - 2)) {
                                    assertTrue((0 until image.height).none { y -> image.getRGB(x, y) ushr 24 > 24 },
                                        "$style $view ${action.pose} clipped at $x, t=$t")
                                }
                            }
                            expression.value = null
                        }
                        frame.value = sample(timing.durationMs.toDouble())
                        assertTrue(neutral.contentEquals(capture().pixels()), "$style ${action.pose} exit")
                    }
                }
                zoom.value = 1f
                val phases = mutableSetOf<Int>()
                for (step in listOf(0, 25, 50, 75, 100)) {
                    frame.value = CharacterRenderState().let { it.copy(face = it.face.copy(blink = step / 100f)) }
                    val eye = capture("blink-$step")
                    assertTrue(phases.add(eye.pixels().contentHashCode()))
                }
                // Optional timed proofs of the real director, including blink, secondary motion and handoff.
                if (System.getenv("AM_MOTION_PROOF") == "1") {
                    val frames = Files.createDirectories(report.resolve("$style-film"))
                    zoom.value = 0.5f
                    val proofScope = CoroutineScope(coroutineContext + Job())
                    val director = AnimationDirector(proofScope, preview = true)
                    try {
                        director.submit(CharacterInput.SetRegistry(BundledCharacterActionCatalog().load()))
                        director.submit(CharacterInput.UseBackend(backend))
                        director.submit(CharacterInput.Visibility(true))
                        var t = 0L
                        director.frame(0)
                        val reel = listOf(LayeredPose.INSPECT_TEA, LayeredPose.WAVE_BOTH, LayeredPose.CURIOUS,
                            LayeredPose.HEAD_PAT, LayeredPose.SPARKLE, LayeredPose.DAYDREAM)
                        for (pose in reel) {
                            val action = actions.single { it.pose == pose }
                            current.value = action
                            director.submit(CharacterInput.Select(action.id))
                            var remaining = action.binding.timing.durationMs
                            while (remaining > 0) {
                                frame.value = director.state.value
                                Snapshot.sendApplyNotifications()
                                scene.render().close()
                                scene.render().use { im ->
                                    im.encodeToData(EncodedImageFormat.PNG)!!.use { data ->
                                        Files.write(frames.resolve("${t.toString().padStart(6, '0')}.png"), data.bytes)
                                    }
                                }
                                val delta = minOf(40, remaining)
                                remaining -= delta
                                t += delta
                                director.frame(t * 1_000_000)
                            }
                        }
                    } finally {
                        proofScope.cancel()
                    }
                }
            } finally {
                scene.close()
            }
        }
    }

    private fun BufferedImage.pixels() = getRGB(0, 0, width, height, null, 0, width)
}
