package com.example.androidmaiden.presentation.ui.components

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.*
import com.example.androidmaiden.data.repository.SettingsRepository
import com.example.androidmaiden.presentation.ui.screens.fileSystem.FileCategoryDefinitions
import androidx.compose.runtime.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.presentation.viewmodel.BaseViewModel

internal val LocalNavigation = staticCompositionLocalOf<NavigationViewModel?> { null }

internal data class SkillLink(val id: String, val screen: Screen, val icon: ImageVector, val category: String? = null)

internal val skillLinks = listOf(
    SkillLink("files", Screen.Files, Icons.Default.Folder),
    SkillLink("analyze", Screen.FileAnalysis, Icons.Default.Analytics),
    SkillLink("classify", Screen.FileClassify, Icons.Default.Category),
    SkillLink("organize", Screen.FileOrganize, Icons.Default.Label),
    SkillLink("clean", Screen.FileClean, Icons.Default.CleaningServices),
    SkillLink("tasks", Screen.Todo, Icons.Default.Checklist),
    SkillLink("chat", Screen.CharacterInteraction, Icons.Default.Chat),
    SkillLink("theme", Screen.ThemeMatching, Icons.Default.Palette),
    SkillLink("usb", Screen.UsbFileTransfer, Icons.Default.Usb),
    SkillLink("hardware", Screen.Hardware, Icons.Default.Memory)
) + FileCategoryDefinitions.all.map { SkillLink(it.type, Screen.FileClassify, it.icon, it.type) }

class NavigationViewModel(
    val capabilities: PlatformCapabilities = PlatformCapabilities(),
    private val settings: SettingsRepository? = null
) : BaseViewModel() {
    internal val recent = (settings?.recentSkills ?: flowOf(emptyList())).map { ids ->
        ids.mapNotNull { id -> skillLinks.find { it.id == id && capabilities.resolve(it.screen) == it.screen } }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    internal var shortcut by mutableStateOf<SkillLink?>(null)
        private set

    internal fun record(id: String?) {
        viewModelScope.launch { settings?.recordSkill(id) }
    }

    internal fun visit(screen: Screen) {
        navigateTo(screen)
        skillLinks.find { it.screen == currentScreen.value }?.let { record(it.id) }
    }

    internal var jumpSequence by mutableIntStateOf(0)
        private set

    internal fun jump(link: SkillLink) {
        jumpSequence++
        navigateTo(link.screen)
        shortcut = link
        record(link.id)
    }

    private val _currentScreen = MutableStateFlow<Screen>(Screen.Home)
    val currentScreen: StateFlow<Screen> = _currentScreen.asStateFlow()

    private val _isNavigationBarVisible = MutableStateFlow(true)
    val isNavigationBarVisible: StateFlow<Boolean> = _isNavigationBarVisible.asStateFlow()

    private val linkedOrigins = ArrayDeque<Screen>()

    internal var reviewPath by mutableStateOf<String?>(null)
        private set

    internal fun reviewFor(path: String) {
        navigateTo(Screen.FileClean)
        reviewPath = path
    }

    internal var requestedChat by mutableStateOf<com.example.androidmaiden.data.local.ChatSession?>(null)

    fun navigateTo(screen: Screen) {
        reviewPath = null
        shortcut = null
        linkedOrigins.clear()
        show(screen)
    }

    internal var openOnlineModels by mutableStateOf(false)
        private set

    internal fun openModelSettings(online: Boolean) {
        openLinked(Screen.AdvancedLlmSettings)
        openOnlineModels = online
    }

    /** Opens a linked feature and remembers the screen it was opened from. */
    fun openLinked(screen: Screen) {
        linkedOrigins.addLast(_currentScreen.value)
        show(screen)
    }

    /** Returns to the source of a linked feature or its normal parent. */
    fun leaveLinked(parent: Screen) {
        show(linkedOrigins.removeLastOrNull() ?: parent)
    }

    /** Displays the destination with its navigation controls visible. */
    private fun show(screen: Screen) {
        openOnlineModels = false
        _currentScreen.value = capabilities.resolve(screen)
        _isNavigationBarVisible.value = true
    }

    fun setNavigationBarVisible(visible: Boolean) {
        _isNavigationBarVisible.value = visible
    }
}
