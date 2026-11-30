package com.example.androidmaiden.presentation.ui.components

import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.presentation.viewmodel.BaseViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class NavigationViewModel(val capabilities: PlatformCapabilities = PlatformCapabilities()) : BaseViewModel() {
    private val _currentScreen = MutableStateFlow<Screen>(Screen.Home)
    val currentScreen: StateFlow<Screen> = _currentScreen.asStateFlow()

    private val _isNavigationBarVisible = MutableStateFlow(true)
    val isNavigationBarVisible: StateFlow<Boolean> = _isNavigationBarVisible.asStateFlow()

    private val linkedOrigins = ArrayDeque<Screen>()

    /** Navigates from a regular app entry and clears any link-specific return destination. */
    fun navigateTo(screen: Screen) {
        linkedOrigins.clear()
        show(screen)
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
        _currentScreen.value = capabilities.resolve(screen)
        _isNavigationBarVisible.value = true
    }

    fun setNavigationBarVisible(visible: Boolean) {
        _isNavigationBarVisible.value = visible
    }
}
