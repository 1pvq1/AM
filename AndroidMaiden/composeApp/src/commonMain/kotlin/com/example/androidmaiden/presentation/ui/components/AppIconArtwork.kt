package com.example.androidmaiden.presentation.ui.components

import androidmaiden.composeapp.generated.resources.*
import androidx.compose.foundation.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.example.androidmaiden.domain.model.*
import org.jetbrains.compose.resources.*

/** Supplies the current choice and its save action to the navigation and appearance screens. */
internal data class AppIconSelection(val icon: AppIcon, val choose: (AppIcon) -> Unit)

internal val LocalAppIconSelection = staticCompositionLocalOf<AppIconSelection?> { null }

/** Resolves the artwork shared by navigation, previews, and the desktop window. */
internal fun AppIcon.artwork(): DrawableResource = when (this) {
    AppIcon.ORIGINAL -> Res.drawable.am_app_icon
    AppIcon.KMP -> Res.drawable.compose_multiplatform
}

/** Renders the chosen icon in its original colors and aspect ratio. */
@Composable
internal fun AppIconArtwork(icon: AppIcon, description: String?, modifier: Modifier = Modifier) {
    Image(painterResource(icon.artwork()), contentDescription = description, modifier = modifier)
}
