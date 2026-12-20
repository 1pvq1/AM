package com.example.androidmaiden.presentation.ui.components

import com.example.androidmaiden.domain.model.PlatformCapabilities
import com.example.androidmaiden.domain.model.Screen
import kotlin.test.Test
import kotlin.test.assertEquals

class NavigationViewModelTest {
    @Test
    fun repeatJumpAndExactCleanupReviewHaveIndependentTargets() {
        val nav = NavigationViewModel(PlatformCapabilities(deviceFileManagement = true))
        val apps = skillLinks.single { it.category == "Apps" }
        nav.jump(apps)
        assertEquals(Screen.FileClassify, nav.currentScreen.value)
        val first = nav.jumpSequence
        nav.jump(apps)
        assertEquals(first + 1, nav.jumpSequence)
        nav.reviewFor("/storage/example/report.pdf")
        assertEquals(Screen.FileClean, nav.currentScreen.value)
        assertEquals("/storage/example/report.pdf", nav.reviewPath)
        nav.navigateTo(Screen.Skills)
        assertEquals(null, nav.reviewPath)
        assertEquals(null, nav.shortcut)
    }

    /** Covers both desktop navigation guards and the existing Android file-management entry. */
    @Test
    fun platformRoutesRespectHostCapabilities() {
        val desktop = NavigationViewModel(PlatformCapabilities(usbFileTransfer = true))
        val android = NavigationViewModel(PlatformCapabilities(deviceFileManagement = true))
        for (screen in listOf(Screen.Files, Screen.FileAnalysis, Screen.FileClassify, Screen.FileOrganize, Screen.FileClean)) {
            desktop.navigateTo(screen)
            assertEquals(Screen.Skills, desktop.currentScreen.value)
            android.navigateTo(screen)
            assertEquals(screen, android.currentScreen.value)
        }
        desktop.navigateTo(Screen.UsbFileTransfer)
        assertEquals(Screen.UsbFileTransfer, desktop.currentScreen.value)
        android.navigateTo(Screen.UsbFileTransfer)
        assertEquals(Screen.Skills, android.currentScreen.value)
    }
}
