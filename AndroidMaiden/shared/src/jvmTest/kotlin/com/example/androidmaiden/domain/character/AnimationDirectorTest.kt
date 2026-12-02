package com.example.androidmaiden.domain.character

import com.example.androidmaiden.domain.model.AvatarChatState
import com.example.androidmaiden.domain.model.AvatarGaze
import com.example.androidmaiden.domain.model.AvatarPhase
import com.example.androidmaiden.domain.model.CharacterAction
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json

class AnimationDirectorTest {
    @Test
    fun manifestRoundTripsAndEnforcesAnchorsAndAuthoredTiming() {
        assertEquals(testManifest, Json.decodeFromString<ActionManifest>(Json.encodeToString(testManifest)))
        assertFailsWith<IllegalArgumentException> { ActionRegistry(testManifest.copy(actions = testManifest.actions + testManifest.actions)) }
        val wave = testManifest.actions[1]
        val pixelWave = wave.bindings.first() as RendererBinding.PixelAtlas
        val invalid = listOf(
            pixelWave.copy(entryPose = PoseId("unregistered")),
            pixelWave.copy(timing = MotionTiming(191, 420, 199)), // duration matches but phase splits a cell
            pixelWave.copy(timing = MotionTiming(190, 420, 201))
        )
        invalid.forEach { binding ->
            assertFailsWith<IllegalArgumentException> {
                ActionRegistry(testManifest.copy(actions = listOf(testManifest.actions.first(), wave.copy(bindings = listOf(binding)))))
            }
        }
        assertFailsWith<IllegalArgumentException> {
            ActionRegistry(testManifest.copy(actions = listOf(wave)))
        }
    }

    @Test
    fun pauseAndHideSuspendClipTimeAndSpeedAppliesOnlyToFutureFrames() = runTest {
        val scene = Scene(backgroundScope, preview = true)
        scene.start()
        scene.director.submit(CharacterInput.Select(ActionId.Wave, loop = true))
        scene.advance(300)
        assertEquals(MotionStage.LOOP, scene.body.stage)
        assertEquals(300.0, scene.body.positionMs)
        scene.director.submit(CharacterInput.Speed(2f))
        assertEquals(300.0, scene.body.positionMs)
        scene.advance(50)
        assertEquals(400.0, scene.body.positionMs)
        scene.director.submit(CharacterInput.Playing(false))
        scene.advance(8_000)
        assertEquals(400.0, scene.body.positionMs)
        scene.director.submit(CharacterInput.Playing(true))
        scene.advance(4_000)
        assertEquals(400.0, scene.body.positionMs)
        scene.director.submit(CharacterInput.Visibility(false))
        scene.advance(12_000)
        scene.director.submit(CharacterInput.Visibility(true))
        scene.advance(12_000)
        assertEquals(400.0, scene.body.positionMs)
        scene.advance(205)
        assertEquals(0.0, scene.body.positionMs)
    }

    @Test
    fun seededIdleActivitiesAlternateAndTapExitsTheSampledPoseFirst() = runTest {
        val scene = Scene(backgroundScope)
        scene.start()
        scene.advance(6_999)
        assertEquals(ActionId.Idle, scene.body.action)
        scene.advance(5_001)
        val first = scene.body.action
        assertTrue(first in listOf(shiftLeft, shiftRight))
        scene.advance(1_000)
        assertEquals(first, scene.body.action)
        assertEquals(MotionStage.LOOP, scene.body.stage)
        val sampled = scene.body.positionMs
        assertEquals(CharacterInputResult.ACCEPTED, scene.director.submit(CharacterInput.Tap))
        assertEquals(MotionStage.EXIT, scene.body.stage)
        assertEquals(sampled, scene.body.positionMs)
        assertEquals(1f, scene.body.poseWeight)
        scene.advance(70)
        assertEquals(first, scene.body.action)
        assertEquals(0.5f, scene.body.poseWeight)
        scene.advance(70)
        assertEquals(ActionId.ShyTap, scene.body.action)
        assertEquals(0.0, scene.body.positionMs)
        scene.advance(900)
        assertEquals(ActionId.Idle, scene.body.action)
        scene.advance(12_000)
        assertNotEquals(first, scene.body.action)
        assertTrue(scene.body.action in listOf(shiftLeft, shiftRight))
    }

    @Test
    fun nodSurvivesACompletedSingleChunkAndRebindingDuringAGesture() = runTest {
        val scene = Scene(backgroundScope)
        scene.start()
        scene.director.submit(CharacterInput.Select(ActionId.Wave))
        scene.advance(250)
        scene.director.submit(CharacterInput.Chat(AvatarChatState(replyId = 1)))
        scene.advance(170)
        assertEquals(0f, scene.body.replyNod)
        scene.director.submit(CharacterInput.UseBackend(CharacterBackend.PIXEL_ATLAS))
        assertEquals(ActionId.Idle, scene.body.action)
        scene.advance(0)
        scene.advance(160)
        assertEquals(1f, scene.body.replyNod)
        scene.advance(160)
        scene.director.submit(CharacterInput.UseBackend(CharacterBackend.LAYERED))
        scene.advance(160)
        assertEquals(0f, scene.body.replyNod)
    }

    @Test
    fun stoppingClearsPendingNodAndExitsAgentAction() = runTest {
        val scene = Scene(backgroundScope)
        scene.start()
        scene.director.submit(CharacterInput.Chat(AvatarChatState(AvatarPhase.Thinking)))
        scene.advance(160)
        assertTrue(scene.body.headRollDegrees < 0f)
        assertEquals(CharacterInputResult.ACCEPTED, scene.director.submit(
            CharacterInput.Agent(CharacterBackend.LAYERED, ActionTag.WAVE, EmotionTag.WARM, 0.7f)
        ))
        scene.advance(340)
        assertEquals(ActionSource.AGENT, scene.body.source)
        scene.director.submit(CharacterInput.Chat(AvatarChatState(AvatarPhase.Responding, 5)))
        scene.director.submit(CharacterInput.StopReply)
        assertEquals(MotionStage.EXIT, scene.body.stage)
        scene.advance(140)
        scene.advance(160)
        assertEquals(ActionId.Idle, scene.body.action)
        assertEquals(0f, scene.body.replyNod)
    }

    @Test
    fun normalizesGazeAndSpringsToCenterWhileFaceTrackKeepsBlinkingDuringGestures() = runTest {
        val scene = Scene(backgroundScope)
        scene.start()
        assertEquals(AvatarGaze.Center, CharacterPointer(10f, 10f, 0f, 20f).normalized())
        val pointer = CharacterPointer(400f, 0f, 200f, 100f)
        assertEquals(AvatarGaze(1f, -1f), pointer.normalized())
        scene.director.updatePointer(pointer)
        scene.director.submit(CharacterInput.Select(ActionId.Wave))
        scene.advance(130)
        assertEquals(1f, scene.state.face.blink)
        assertEquals(ActionId.Wave, scene.body.action)
        assertTrue(scene.state.base.breathing in 0.01f..1f)
        val target = scene.state.face.gaze
        assertTrue(target.x in 0.4f..0.8f && target.y < 0f)
        scene.director.updatePointer(null)
        scene.advance(1_500)
        assertTrue(abs(scene.state.face.gaze.x) < 0.001f && abs(scene.state.face.gaze.y) < 0.001f)
    }

    @Test
    fun agentNeedsAVisibleCompatibleSceneAndManualActionsHavePriority() = runTest {
        val scene = Scene(backgroundScope)
        scene.start()
        val command = CharacterInput.Agent(CharacterBackend.LAYERED, ActionTag.WAVE, EmotionTag.WARM, 1f)
        scene.director.submit(CharacterInput.Select(ActionId.Wave))
        assertEquals(CharacterInputResult.BUSY, scene.director.submit(command))
        scene.director.submit(CharacterInput.Visibility(false))
        assertEquals(CharacterInputResult.INACTIVE, scene.director.submit(command))
        scene.director.submit(CharacterInput.Visibility(true))
        scene.director.submit(CharacterInput.Reset)
        scene.director.submit(CharacterInput.UseBackend(CharacterBackend.PIXEL_ATLAS))
        assertEquals(CharacterInputResult.INACTIVE, scene.director.submit(command))
    }

    private class Scene(scope: CoroutineScope, preview: Boolean = false) {
        private var timeNanos = 0L
        val director = AnimationDirector(scope, preview, Random(42), AnimationClock { timeNanos })
        val state get() = director.state.value
        val body get() = state.body

        suspend fun start() {
            director.submit(CharacterInput.SetRegistry(ActionRegistry(testManifest)))
            director.submit(CharacterInput.UseBackend(CharacterBackend.LAYERED))
            director.submit(CharacterInput.Visibility(true))
            director.frame()
        }

        suspend fun advance(ms: Long) {
            timeNanos += ms * 1_000_000
            director.frame()
        }
    }
}

private val neutral = PoseId("neutral")
private val shiftLeft = ActionId(ActionCategory.IDLE_ACTIVITY, "ShiftWeight", "Left")
private val shiftRight = ActionId(ActionCategory.IDLE_ACTIVITY, "ShiftWeight", "Right")

private fun layered(pose: LayeredPose, timing: MotionTiming) = RendererBinding.Layered(pose, timing, neutral, neutral)
private fun pixel(atlas: CharacterAction, timing: MotionTiming) = RendererBinding.PixelAtlas(atlas, timing, neutral, neutral)
private val testManifest = ActionManifest(1, neutral, listOf(
    ActionVariant(ActionId.Idle, "Idle", "Breathe", listOf(
        pixel(CharacterAction.IDLE, MotionTiming(0, 2440, 0)), layered(LayeredPose.NEUTRAL, MotionTiming(0, 2440, 0))
    )),
    ActionVariant(ActionId.Wave, "Wave", "Greet", listOf(
        pixel(CharacterAction.WAVING, MotionTiming(190, 420, 200)), layered(LayeredPose.WAVE, MotionTiming(210, 390, 210))
    ), tags = setOf(ActionTag.WAVE, ActionTag.GREETING)),
    ActionVariant(shiftLeft, "Left", "Shift", listOf(layered(LayeredPose.SHIFT_LEFT, MotionTiming(360, 1350, 360))),
        tags = setOf(ActionTag.AMBIENT), cooldownMs = 12_000),
    ActionVariant(shiftRight, "Right", "Shift", listOf(layered(LayeredPose.SHIFT_RIGHT, MotionTiming(360, 1350, 360))),
        tags = setOf(ActionTag.AMBIENT), cooldownMs = 12_000),
    ActionVariant(ActionId.ShyTap, "Shy", "React", listOf(layered(LayeredPose.SHY, MotionTiming(180, 440, 280))),
        expression = EmotionTag.SHY)
))
