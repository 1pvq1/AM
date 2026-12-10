package com.example.androidmaiden.domain.model

enum class AvatarArtStyle(val preferenceId: String) {
    PIXEL_ART("pixel_art"),
    ILLUSTRATION("illustration_2d"),
    DETAILED_25D("detailed_25d"),
    DETAILED_SVG("detailed_svg");

    val usesIllustrationRig: Boolean get() = this == DETAILED_25D || this == DETAILED_SVG

    companion object {
        fun fromPreference(id: String?): AvatarArtStyle =
            entries.firstOrNull { it.preferenceId == id } ?: PIXEL_ART
    }
}
