package com.example.androidmaiden.presentation.ui.components

import com.example.androidmaiden.domain.model.PlatformCapabilities
import com.example.androidmaiden.domain.model.Screen
import kotlin.test.Test
import kotlin.test.assertEquals

class NavigationViewModelTest {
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
