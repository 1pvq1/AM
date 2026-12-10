package com.example.androidmaiden.domain.model

/** Authored display time for each sprite cell, in atlas order. */
object PixelArtClips {
    private val clips = mapOf(
        CharacterAction.IDLE to PixelArtClip(listOf(900, 700, 700, 140)),
        CharacterAction.WALKING to PixelArtClip(List(4) { 200 }),
        CharacterAction.RUNNING to PixelArtClip(listOf(140, 110, 140, 110)),
        CharacterAction.WAVING to PixelArtClip(listOf(70, 120, 110, 100, 110, 100, 130, 70)),
        CharacterAction.JUMPING to PixelArtClip(listOf(100, 150, 110, 160, 100, 160, 110)),
        CharacterAction.SLEEPING to PixelArtClip(listOf(120, 300, 600, 620, 600, 620, 240, 120))
    )

    operator fun get(action: CharacterAction): PixelArtClip = clips.getValue(action)
}

typealias PixelArtClip = FrameTimeline

/** Shared sampling for frame-based animation, including sprite sheets and full illustrations. */
class FrameTimeline internal constructor(frameDurationsMs: List<Int>) {
    init {
        require(frameDurationsMs.isNotEmpty() && frameDurationsMs.all { it in 1..60_000 })
        require(frameDurationsMs.sumOf(Int::toLong) <= Int.MAX_VALUE)
    }

    private val frameEndsMs = frameDurationsMs.runningFold(0, Int::plus).drop(1)
    val durationMs: Int get() = frameEndsMs.last()
    val frameCount: Int get() = frameEndsMs.size

    fun isFrameBoundary(positionMs: Int): Boolean = positionMs == 0 || positionMs in frameEndsMs

    fun frameIndexAt(positionMs: Double): Int {
        val nextFrame = frameEndsMs.indexOfFirst { positionMs < it }
        return if (nextFrame == -1) frameEndsMs.lastIndex else nextFrame
    }
}
