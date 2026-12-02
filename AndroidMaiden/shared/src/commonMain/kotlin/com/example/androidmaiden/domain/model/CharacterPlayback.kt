package com.example.androidmaiden.domain.model

/** A playhead measured in clip time so speed changes affect only future frames. */
class CharacterPlayback(private val durationMs: Int, private val loop: Boolean) {
    init {
        require(durationMs > 0)
    }

    var positionMs: Double = 0.0
        private set

    val isComplete: Boolean get() = !loop && positionMs >= durationMs
    val progress: Float get() = (positionMs / durationMs).toFloat()

    fun advance(deltaMs: Double, speed: Float = 1f, isPlaying: Boolean = true) {
        if (!isPlaying) return
        val next = positionMs + deltaMs * speed
        positionMs = if (loop) next % durationMs else next.coerceAtMost(durationMs.toDouble())
    }
}
