package com.example.androidmaiden.domain.model

/** Capabilities registered by the host platform and shared by navigation and the Skills UI. */
data class PlatformCapabilities(
    val deviceFileManagement: Boolean = false,
    val usbFileTransfer: Boolean = false
) {
    /** Checks every entry into the platform-specific workflows. */
    fun allows(screen: Screen): Boolean = when (screen) {
        Screen.Files, Screen.FileAnalysis, Screen.FileClassify, Screen.FileOrganize, Screen.FileClean, is Screen.AnalyzeFolder -> deviceFileManagement
        Screen.UsbFileTransfer -> usbFileTransfer
        else -> true
    }

    /** Returns a safe destination before unsupported platform dependencies can be instantiated. */
    fun resolve(screen: Screen): Screen = if (allows(screen)) screen else Screen.Skills
}
