package com.example.androidmaiden.domain.themematching.model

/**
 * Represents a specific interactive character animation action.
 */
enum class CharacterAction(val label: String, val desc: String) {
    IDLE("Idle", "Slow bobbing & soft breathing effect"),
    WALKING("Walking", "Rhythmic bounce & swaying rotation"),
    RUNNING("Running", "Forward-tilted fast movement cycle"),
    WAVING("Waving", "High frequency arm/body wave with emoji bubble"),
    JUMPING("Jumping", "Squash & stretch launch with a mid-air flip"),
    SLEEPING("Sleeping", "Slowed tilted breath with rising Zzz particles")
}

/**
 * Represents a stateful particle for sleeping animations.
 */
data class SleepParticle(
    val id: Int,
    val x: Float,
    val y: Float,
    val alpha: Float
)

/**
 * Represents a row entry for character stats.
 */
data class CharacterStats(
    val attribute: String,
    val value: String,
    val modifier: String
)

/**
 * Represents a theme color palette role and information.
 */
data class ThemePalette<T>(
    val colorRole: String,
    val color: T,
    val usageContext: String
)

/**
 * Represents a row entry for animation configurations.
 */
data class AnimationConfig(
    val action: CharacterAction,
    val speedMs: String,
    val isLoop: Boolean,
    val easingStyle: String
)
