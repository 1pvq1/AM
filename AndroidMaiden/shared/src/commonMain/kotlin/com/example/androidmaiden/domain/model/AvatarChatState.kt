package com.example.androidmaiden.domain.model

enum class AvatarPhase {
    Idle,
    Thinking,
    Responding
}

data class AvatarChatState(
    val phase: AvatarPhase = AvatarPhase.Idle,
    // Retain the cue after completion so even a single-chunk reply can trigger a nod.
    val replyId: Long? = null
)
