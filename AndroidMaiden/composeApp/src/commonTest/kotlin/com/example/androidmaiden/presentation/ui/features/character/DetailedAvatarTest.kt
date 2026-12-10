package com.example.androidmaiden.presentation.ui.features.character

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.character.LayeredPose
import com.example.androidmaiden.domain.model.AvatarGaze
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DetailedAvatarTest {
    @Test
    fun cameraFitsTheFigureAndKeepsTheFaceAndRaisedHandInFrame() {
        val stages = listOf(Size(260f, 360f), Size(740f, 360f), Size(360f, 740f))
        for (stage in stages) {
            val fullBody = detailedAvatarCamera(stage, zoom = 0f, margin = 8f)
            val midway = detailedAvatarCamera(stage, zoom = 0.5f, margin = 8f)
            val waistUp = detailedAvatarCamera(stage, zoom = 1f, margin = 8f)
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
    fun gazeCoordinatesFollowTheEyeLineAtBothZoomEndpoints() {
        for (zoom in listOf(0f, 1f)) {
            val camera = detailedAvatarCamera(Size(520f, 210f), zoom, margin = 8f)
            val eyePosition = camera.project(Offset(270f, 154f))
            assertEquals(AvatarGaze.Center, detailedAvatarPointer(eyePosition, camera).normalized())
            assertTrue(detailedAvatarPointer(eyePosition + Offset(30f, -10f), camera).normalized().x > 0f)
            assertTrue(detailedAvatarPointer(eyePosition + Offset(30f, -10f), camera).normalized().y < 0f)
        }
    }

    @Test
    fun zoomPanelReservesVerticalSpaceOnlyWhenTheSideIsTooNarrow() {
        assertEquals(0.dp, avatarZoomBottomPadding(534.dp, 174.dp))
        assertEquals(0.dp, avatarZoomBottomPadding(1000.dp, 660.dp))
        assertTrue(avatarZoomBottomPadding(300.dp, 420.dp) > 0.dp)
    }

    private fun DetailedAvatarCamera.project(point: Offset) = origin + point * scale
}
