package com.example.androidmaiden.presentation.ui.screens.interaction.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VirtualChatStageTest {
    @Test
    fun longReplyStaysWithinItsCap() {
        val space = virtualChatSpace(800, 48, 120, 8, 40)
        assertEquals(280, space.replyMaxHeight)
        assertEquals(680, space.composerTop)
        assertTrue(space.avatarTop(space.replyMaxHeight) < space.avatarBottom)
    }

    @Test
    fun multilineComposerKeepsRoomForAvatar() {
        val space = virtualChatSpace(440, 48, 172, 8, 40)
        val avatarHeight = space.avatarBottom - space.avatarTop(space.replyMaxHeight)
        assertEquals(98, space.replyMaxHeight)
        assertTrue(avatarHeight >= space.replyMaxHeight)
        assertTrue(space.avatarBottom < space.composerTop)
    }

    @Test
    fun keyboardReducedHeightPrioritizesComposerAndAvatar() {
        val space = virtualChatSpace(238, 48, 132, 8, 40)
        assertEquals(0, space.replyMaxHeight)
        assertEquals(106, space.composerTop)
        assertEquals(42, space.avatarBottom - space.avatarTop(0))
    }

    @Test
    fun zeroRemainingHeightStillHasValidBounds() {
        val space = virtualChatSpace(120, 48, 72, 8, 40)
        assertEquals(0, space.replyMaxHeight)
        assertEquals(space.composerTop, space.avatarTop(0))
        assertEquals(space.avatarBottom, space.avatarTop(0))
    }
}
