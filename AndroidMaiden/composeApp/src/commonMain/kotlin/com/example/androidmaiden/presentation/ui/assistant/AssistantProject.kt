package com.example.androidmaiden.presentation.ui.assistant

import com.example.androidmaiden.data.local.ChatFolder
import com.example.androidmaiden.data.local.ChatSession
import com.example.androidmaiden.domain.model.Screen

internal val defaultProjectFolder = ChatFolder("project:default", "project_default")

internal data class AssistantProject(val page: String) {
    val prefix get() = "assistant:$page:"

    fun latest(sessions: List<ChatSession>) = sessions.asSequence()
        .filter { !it.archived && it.id.startsWith(prefix) && it.activeMessageId != null }
        .maxByOrNull { it.lastMessageAt }
}

internal fun Screen.project(): AssistantProject = when (this) {
    Screen.Files -> AssistantProject("files")
    Screen.FileAnalysis, is Screen.AnalyzeFolder -> AssistantProject("analysis")
    Screen.FileClassify -> AssistantProject("classify")
    Screen.FileOrganize -> AssistantProject("organize")
    Screen.FileClean -> AssistantProject("cleanup")
    Screen.UsbFileTransfer -> AssistantProject("usb")
    Screen.MusicAnnouncer -> AssistantProject("music")
    Screen.Todo -> AssistantProject("tasks")
    Screen.Hardware -> AssistantProject("hardware")
    Screen.ThemeMatching -> AssistantProject("theme")
    Screen.Settings -> AssistantProject("settings")
    Screen.AdvancedLlmSettings -> AssistantProject("models")
    Screen.ControlAppearance -> AssistantProject("appearance")
    Screen.Home -> AssistantProject("home")
    Screen.Skills -> AssistantProject("skills")
    Screen.CharacterInteraction -> error("Chat already has a composer")
}

private val projectScreens = listOf(
    Screen.Files, Screen.MusicAnnouncer, Screen.Todo, Screen.Hardware,
    Screen.ThemeMatching, Screen.Settings, Screen.Home, Screen.Skills,
    Screen.FileAnalysis, Screen.FileOrganize, Screen.FileClassify, Screen.FileClean,
    Screen.UsbFileTransfer, Screen.AdvancedLlmSettings, Screen.ControlAppearance
)

internal suspend fun com.example.androidmaiden.data.repository.ChatRepository.prepareProjects() {
    prepareProjectHistory(defaultProjectFolder, projectScreens.associate { it.title to it.project().prefix })
}
