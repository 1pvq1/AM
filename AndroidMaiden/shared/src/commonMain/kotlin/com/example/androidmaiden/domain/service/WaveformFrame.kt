package com.example.androidmaiden.domain.service

data class WaveformFrame(
    val level: Float,
    val bands: List<Float> = emptyList(),
    val elapsedMillis: Long = 0
)
