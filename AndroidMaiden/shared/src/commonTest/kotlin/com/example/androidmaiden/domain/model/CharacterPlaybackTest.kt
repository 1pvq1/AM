package com.example.androidmaiden.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CharacterPlaybackTest {
    @Test
    fun frameBoundariesAndLoopWrapUseAuthoredDurations() {
        val authoredCells = mapOf(
            CharacterAction.IDLE to listOf(900, 700, 700, 140),
            CharacterAction.WALKING to listOf(200, 200, 200, 200),
            CharacterAction.RUNNING to listOf(140, 110, 140, 110),
            CharacterAction.WAVING to listOf(70, 120, 110, 100, 110, 100, 130, 70),
            CharacterAction.JUMPING to listOf(100, 150, 110, 160, 100, 160, 110),
            CharacterAction.SLEEPING to listOf(120, 300, 600, 620, 600, 620, 240, 120)
        )
        for ((action, durations) in authoredCells) {
            val clip = PixelArtClips[action]
            val playhead = CharacterPlayback(clip.durationMs, loop = true)
            assertEquals(durations.sum(), clip.durationMs)
            assertEquals(durations.size, clip.frameCount)
            durations.forEachIndexed { index, duration ->
                assertEquals(index, clip.frameIndexAt(playhead.positionMs))
                playhead.advance(duration - 1.0)
                assertEquals(index, clip.frameIndexAt(playhead.positionMs))
                playhead.advance(1.0)
            }
            assertEquals(0.0, playhead.positionMs)
            assertEquals(0f, playhead.progress)
            assertEquals(0, clip.frameIndexAt(playhead.positionMs))
            assertFalse(playhead.isComplete)
        }
    }

    @Test
    fun pauseAndSpeedChangesPreserveTheCurrentPosition() {
        val playhead = CharacterPlayback(durationMs = 800, loop = true)
        playhead.advance(140.0)
        playhead.advance(1500.0, isPlaying = false)
        assertEquals(140.0, playhead.positionMs)
        playhead.advance(29.0, speed = 2f)
        assertEquals(198.0, playhead.positionMs)
        playhead.advance(1.0, speed = 2f)
        assertEquals(0.25f, playhead.progress)
        playhead.advance(400.0, speed = 0.5f)
        assertEquals(0.5f, playhead.progress)
    }

    @Test
    fun oneShotHoldsItsLastFrameAndNewPlayheadsStartAtZero() {
        val clip = PixelArtClips[CharacterAction.WAVING]
        val playhead = CharacterPlayback(clip.durationMs, loop = false)
        playhead.advance(clip.durationMs - 1.0)
        assertEquals(clip.frameCount - 1, clip.frameIndexAt(playhead.positionMs))
        assertFalse(playhead.isComplete)
        playhead.advance(150.0)
        assertTrue(playhead.isComplete)
        assertEquals(1f, playhead.progress)
        playhead.advance(50.0)
        assertEquals(clip.durationMs.toDouble(), playhead.positionMs)
        assertEquals(clip.frameCount - 1, clip.frameIndexAt(playhead.positionMs))
        assertEquals(0.0, CharacterPlayback(clip.durationMs, loop = false).positionMs)
    }
}
