package com.example.androidmaiden.domain.model

enum class MusicPanelLayoutMode { OVERLAY_DRAWER, RESIZABLE_SPLIT }

data class MusicPanelPreferences(
    val mode: MusicPanelLayoutMode = MusicPanelLayoutMode.OVERLAY_DRAWER,
    val drawerWidthDp: Float? = null,
    val splitFraction: Float = 0.4f
)
