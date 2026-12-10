package com.example.androidmaiden.presentation.ui.features.character

import androidmaiden.composeapp.generated.resources.Res
import androidmaiden.composeapp.generated.resources.avatar_wave_both_hands
import androidmaiden.composeapp.generated.resources.avatar_wave_left_hand
import androidmaiden.composeapp.generated.resources.avatar_wave_right_hand
import androidx.compose.runtime.Composable
import com.example.androidmaiden.domain.character.BoundAction
import com.example.androidmaiden.domain.character.LayeredPose
import com.example.androidmaiden.domain.character.RendererBinding
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun layeredWaveLabel(action: BoundAction): String? {
    val label = when ((action.binding as? RendererBinding.Layered)?.pose) {
        LayeredPose.WAVE -> Res.string.avatar_wave_left_hand
        LayeredPose.WAVE_RIGHT -> Res.string.avatar_wave_right_hand
        LayeredPose.WAVE_BOTH -> Res.string.avatar_wave_both_hands
        else -> return null
    }
    return stringResource(label)
}
