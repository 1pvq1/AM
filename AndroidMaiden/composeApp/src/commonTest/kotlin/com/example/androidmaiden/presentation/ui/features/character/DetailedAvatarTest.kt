package com.example.androidmaiden.presentation.ui.features.character

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.example.androidmaiden.domain.character.LayeredPose
import com.example.androidmaiden.domain.model.AvatarGaze
import com.example.androidmaiden.domain.model.AvatarArtStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DetailedAvatarTest {
    @Test
    fun cameraFitsTheFigureAndKeepsTheFaceAndRaisedHandInFrame() {
        val stages = listOf(Size(260f, 360f), Size(740f, 360f), Size(360f, 740f))
        for (stage in stages) {
            val fullBody = avatarCamera(AvatarArtStyle.DETAILED_25D, stage, zoom = 0f, margin = 8f)
            val midway = avatarCamera(AvatarArtStyle.DETAILED_25D, stage, zoom = 0.25f, margin = 8f)
            val waistUp = avatarCamera(AvatarArtStyle.DETAILED_25D, stage, zoom = 0.5f, margin = 8f)
            val shoes = Offset(263f, 995f)
            assertTrue(fullBody.viewport.contains(fullBody.project(shoes)))
            assertTrue(!waistUp.viewport.contains(waistUp.project(shoes)))
            assertTrue(fullBody.scale < midway.scale && midway.scale < waistUp.scale)

            for (camera in listOf(fullBody, midway, waistUp)) {
                assertEquals(stage.width / 2f, camera.viewport.center.x, 0.001f)
                assertEquals(stage.height / 2f, camera.viewport.center.y, 0.001f)
                assertTrue(camera.viewport.contains(camera.project(Offset(275f, 18f))))
                assertTrue(camera.viewport.contains(camera.project(Offset(457f, 144f))))
            }
        }
    }

    @Test
    fun waveReturnsToRestAndArticulatesTheWristDuringTheHold() {
        for (arm in WaveArm.entries) {
            val rest = WaveMotion(LayeredPose.WAVE_BOTH, 0f, 0f).armPose(arm)
            val out = WaveMotion(LayeredPose.WAVE_BOTH, 1f, 0.8f).armPose(arm)
            val inward = WaveMotion(LayeredPose.WAVE_BOTH, 1f, -0.8f).armPose(arm)
            assertEquals(arm.elbow, rest.elbow)
            assertEquals(0f, rest.wristAngle, 0.001f)
            assertTrue(out.wristAngle * arm.side > 9f)
            assertTrue(inward.wristAngle * arm.side < -9f)
            assertTrue(out.forearmAngle != inward.forearmAngle)
            assertEquals(out.forearmLength, inward.forearmLength)
        }
        assertEquals(0f, WaveMotion(LayeredPose.WAVE_RIGHT, 1f, 0.8f).armPose(WaveArm.LEFT).lift)
        assertEquals(0f, WaveMotion(LayeredPose.WAVE, 1f, 0.8f).armPose(WaveArm.RIGHT).lift)
    }

    @Test
    fun layeredChatCloseUpsKeepEyesInTheUpperHalfOfTheWindow() {
        for (style in listOf(AvatarArtStyle.DETAILED_25D, AvatarArtStyle.DETAILED_SVG)) {
            for (stage in listOf(Size(440f, 500f), Size(800f, 560f))) {
                val fullBody = avatarCamera(style, stage, 0f, 8f, backdrop = true)
                assertEquals(avatarCamera(style, stage, 0f, 8f), fullBody)
                val eyes = Offset(270f, 154f)
                for (zoom in listOf(0.5f, 0.75f, 1f)) {
                    val camera = avatarCamera(style, stage, zoom, 8f, backdrop = true)
                    val eyePosition = camera.project(eyes)
                    assertTrue(eyePosition.y < stage.height * 0.45f)
                    assertTrue(camera.viewport.contains(eyePosition))
                    assertEquals(AvatarGaze.Center, detailedAvatarPointer(eyePosition, camera).normalized())
                }
            }
        }
    }

    @Test
    fun gazeCoordinatesFollowTheEyeLineThroughAllFramingTiers() {
        for (zoom in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
            val camera = avatarCamera(AvatarArtStyle.DETAILED_25D, Size(520f, 210f), zoom, margin = 8f)
            val eyePosition = camera.project(Offset(270f, 154f))
            assertEquals(AvatarGaze.Center, detailedAvatarPointer(eyePosition, camera).normalized())
            assertTrue(detailedAvatarPointer(eyePosition + Offset(30f, -10f), camera).normalized().x > 0f)
            assertTrue(detailedAvatarPointer(eyePosition + Offset(30f, -10f), camera).normalized().y < 0f)
        }
    }

    @Test
    fun framingFitsEachStyleAndInterpolatesBetweenPresets() {
        for (style in AvatarArtStyle.entries) {
            val (eye, foot) = when (style) {
                AvatarArtStyle.PIXEL_ART -> Offset(150f, 176f) to Offset(146f, 418f)
                AvatarArtStyle.ILLUSTRATION -> Offset(522f, 383f) to Offset(512f, 1431f)
                else -> Offset(270f, 154f) to Offset(263f, 993f)
            }
            for (stage in listOf(Size(180f, 405f), Size(300f, 150f), Size(700f, 500f))) {
                val cameras = listOf(0f, 0.25f, 0.5f, 0.75f, 1f).map { avatarCamera(style, stage, it, 8f) }
                assertTrue(cameras.first().viewport.contains(cameras.first().project(foot)))
                assertTrue(!cameras.last().viewport.contains(cameras.last().project(foot)))
                assertTrue(cameras.zipWithNext().all { (a, b) -> a.scale < b.scale })
                for (camera in cameras) {
                    assertTrue(camera.viewport.contains(camera.project(eye)), "$style $stage $camera")
                    assertEquals(stage.width / 2, camera.viewport.center.x, 0.001f)
                    assertEquals(stage.height / 2, camera.viewport.center.y, 0.001f)
                }
            }
        }
    }
}
