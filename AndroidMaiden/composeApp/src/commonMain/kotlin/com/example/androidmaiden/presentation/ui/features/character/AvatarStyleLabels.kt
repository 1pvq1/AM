package com.example.androidmaiden.presentation.ui.features.character

import com.example.androidmaiden.domain.model.AvatarArtStyle

internal val AvatarArtStyle.labelId: String
    get() = when (this) {
        AvatarArtStyle.PIXEL_ART -> "avatar_style_pixel"
        AvatarArtStyle.ILLUSTRATION -> "avatar_style_illustration_2d"
        AvatarArtStyle.DETAILED_25D -> "avatar_style_detailed"
        AvatarArtStyle.DETAILED_SVG -> "avatar_style_svg"
    }
