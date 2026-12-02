package com.example.androidmaiden.presentation.ui.screens.interaction.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp

@Composable
internal fun VirtualChatStage(
    modifier: Modifier,
    avatar: (@Composable () -> Unit)?,
    toolbar: @Composable () -> Unit,
    reply: @Composable () -> Unit,
    composer: @Composable () -> Unit
) {
    Layout(
        modifier = modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        content = {
            Box { toolbar() }
            Box { reply() }
            Box { avatar?.invoke() }
            Box { composer() }
        }
    ) { (toolbarSlot, replySlot, avatarSlot, composerSlot), constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val controlWidth = minOf(width, 680.dp.roundToPx())
        val toolbarPanel = toolbarSlot.measure(Constraints(maxWidth = controlWidth, maxHeight = height))
        val composerPanel = composerSlot.measure(
            Constraints.fixedWidth(controlWidth).copy(maxHeight = height - toolbarPanel.height)
        )
        val space = virtualChatSpace(height, toolbarPanel.height, composerPanel.height, 8.dp.roundToPx(), 40.dp.roundToPx())
        val replyPanel = replySlot.measure(
            Constraints(maxWidth = minOf(width, 580.dp.roundToPx()), maxHeight = space.replyMaxHeight)
        )
        val avatarTop = space.avatarTop(replyPanel.height)
        val avatarPanel = avatar?.let {
            avatarSlot.measure(Constraints.fixed(width, space.avatarBottom - avatarTop))
        }

        layout(width, height) {
            avatarPanel?.placeRelative(0, avatarTop)
            toolbarPanel.placeRelative((width - toolbarPanel.width) / 2, 0)
            val replyTop = if (avatarPanel == null) space.avatarBottom - replyPanel.height else space.replyTop
            replyPanel.placeRelative((width - replyPanel.width) / 2, replyTop)
            composerPanel.placeRelative((width - composerPanel.width) / 2, space.composerTop)
        }
    }
}

internal data class VirtualChatSpace(
    val replyTop: Int,
    val replyMaxHeight: Int,
    val avatarBottom: Int,
    val composerTop: Int,
    private val gap: Int
) {
    fun avatarTop(replyHeight: Int): Int = replyTop + replyHeight + if (replyHeight > 0) gap else 0
}

internal fun virtualChatSpace(
    height: Int,
    toolbarHeight: Int,
    composerHeight: Int,
    preferredGap: Int,
    minReplyHeight: Int
): VirtualChatSpace {
    val composerTop = height - composerHeight
    val middle = composerTop - toolbarHeight
    val gap = minOf(preferredGap, middle / 4)
    // Leave at least half of the space between the controls for the avatar.
    val replyLimit = minOf((height * 0.35f).toInt(), (middle - 3 * gap) / 2)
    return VirtualChatSpace(
        replyTop = toolbarHeight + gap,
        replyMaxHeight = if (replyLimit >= minReplyHeight) replyLimit else 0,
        avatarBottom = composerTop - gap,
        composerTop = composerTop,
        gap = gap
    )
}
