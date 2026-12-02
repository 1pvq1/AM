package com.example.androidmaiden.domain.model

import kotlinx.serialization.Serializable

/** Stable keys for the six bundled pixel atlases. */
@Serializable
enum class CharacterAction { IDLE, WALKING, RUNNING, WAVING, JUMPING, SLEEPING }
