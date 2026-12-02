package com.example.androidmaiden.domain.model

/** Screen-relative direction. Positive coordinates point right and down. */
data class AvatarGaze(val x: Float, val y: Float) {
    init {
        require(x in -1f..1f && y in -1f..1f)
    }

    companion object {
        val Center = AvatarGaze(0f, 0f)
    }
}
