package com.example.androidmaiden

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import coil3.compose.setSingletonImageLoaderFactory
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.presentation.ui.components.NavigationViewModel
import com.example.androidmaiden.presentation.ui.screens.home.*
import com.example.androidmaiden.presentation.ui.screens.settings.SettingsViewModel
import com.example.androidmaiden.presentation.ui.screens.skills.*
import com.example.androidmaiden.presentation.ui.screens.todo.TodoViewModel
import com.example.androidmaiden.presentation.ui.screens.usbtransfer.*
import com.example.androidmaiden.presentation.ui.screens.settings.*
import com.example.androidmaiden.presentation.ui.screens.settings.appearance.ControlAppearanceSettingsScreen
import com.example.androidmaiden.presentation.ui.screens.todo.TodoScreen
import com.example.androidmaiden.presentation.ui.screens.fileSystem.dashboard.FilesPage
import com.example.androidmaiden.presentation.ui.screens.fileSystem.analyze.*
import com.example.androidmaiden.presentation.ui.screens.fileSystem.classify.*
import com.example.androidmaiden.presentation.ui.screens.fileSystem.clean.*
import com.example.androidmaiden.presentation.ui.screens.fileSystem.organize.*
import com.example.androidmaiden.presentation.ui.screens.interaction.*
import com.example.androidmaiden.presentation.ui.screens.hardware.HardwareScreen
import com.example.androidmaiden.presentation.ui.screens.settings.llm.*
import com.example.androidmaiden.presentation.ui.components.*
import com.example.androidmaiden.presentation.ui.theme.*
import com.example.androidmaiden.presentation.ui.adaptive.*
import com.example.androidmaiden.presentation.ui.screens.themeMatching.ThemeMatchingScreen
import com.example.androidmaiden.core.util.*
import org.koin.compose.KoinContext
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.ExperimentalTime

/**
 * The main entry point for the Compose Multiplatform application.
 */
@OptIn(ExperimentalTime::class)
@Composable
fun App(taskToOpen: Long? = null, canChangeAppIcon: Boolean = false, onTaskOpened: () -> Unit = {}) {
    KoinContext {
        val navViewModel = koinViewModel<NavigationViewModel>()
        LaunchedEffect(taskToOpen) {
            if (taskToOpen != null) navViewModel.navigateTo(Screen.Todo)
        }
        val currentScreen by navViewModel.currentScreen.collectAsState()
        val isNavigationBarVisible by navViewModel.isNavigationBarVisible.collectAsState()

        val settingsViewModel = koinViewModel<SettingsViewModel>()
        val themeMode by settingsViewModel.themeMode.collectAsState()
        val appIcon by settingsViewModel.appIcon.collectAsState()
        val themeType by settingsViewModel.themeType.collectAsState()
        val useDynamicColor by settingsViewModel.useDynamicColor.collectAsState()
        val buttonDisplayStyle by settingsViewModel.buttonDisplayStyle.collectAsState()

        val windowSizeClass = rememberWindowSizeClass()
        var manualWidthCategory by remember { mutableStateOf<WindowSizeCategory?>(null) }
        
        val effectiveWindowSizeClass = remember(windowSizeClass, manualWidthCategory) {
            if (manualWidthCategory != null && windowSizeClass.widthCategory != WindowSizeCategory.Compact) {
                windowSizeClass.copy(widthCategory = manualWidthCategory!!)
            } else {
                windowSizeClass
            }
        }

        setSingletonImageLoaderFactory { context ->
            getAsyncImageLoader(context)
        }

        CompositionLocalProvider(
            LocalWindowSizeClass provides effectiveWindowSizeClass,
            LocalAppIconSelection provides if (canChangeAppIcon) AppIconSelection(appIcon, settingsViewModel::setAppIcon) else null
        ) {
            AppTheme(
                themeType = themeType,
                themeMode = themeMode,
                useDynamicColor = useDynamicColor,
                buttonDisplayStyle = buttonDisplayStyle
            ) {
                val showNavigationRail = effectiveWindowSizeClass.widthCategory != WindowSizeCategory.Compact
                
                Row(modifier = Modifier.fillMaxSize()) {
                    if (showNavigationRail && isNavigationBarVisible) {
                        AppNavigationRail(
                            currentScreen = currentScreen,
                            onScreenSelected = { screen -> navViewModel.navigateTo(screen) },
                            windowSizeClass = effectiveWindowSizeClass,
                            onToggleLayout = {
                                manualWidthCategory = if (effectiveWindowSizeClass.widthCategory == WindowSizeCategory.Expanded) {
                                    WindowSizeCategory.Medium
                                } else {
                                    WindowSizeCategory.Expanded
                                }
                            }
                        )
                    }
                    
                    Scaffold(
                        bottomBar = {
                            if (!showNavigationRail && isNavigationBarVisible) {
                                AppNavigationBar(
                                    currentScreen = currentScreen,
                                    onScreenSelected = { screen -> navViewModel.navigateTo(screen) }
                                )
                            }
                        }
                    ) { innerPadding ->
                        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                            AppScreenContent(
                                currentScreen = currentScreen,
                                navViewModel = navViewModel,
                                taskToOpen = taskToOpen,
                                onTaskOpened = onTaskOpened
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Renders the selected destination and routes a pending task request. */
@OptIn(ExperimentalTime::class)
@Composable
private fun AppScreenContent(
    currentScreen: Screen,
    navViewModel: NavigationViewModel,
    taskToOpen: Long?,
    onTaskOpened: () -> Unit
) {
    when (navViewModel.capabilities.resolve(currentScreen)) {
        is Screen.Home -> HomeScreen()
        is Screen.Settings -> SettingsScreen(
            onNavigateToAdvancedLlmSettings = {
                navViewModel.navigateTo(Screen.AdvancedLlmSettings)
            },
            onNavigateToControlAppearance = {
                navViewModel.navigateTo(Screen.ControlAppearance)
            }
        )

        is Screen.ControlAppearance -> ControlAppearanceSettingsScreen(
            onBack = {
                navViewModel.navigateTo(Screen.Settings)
            }
        )

        is Screen.Skills -> SkillsScreen(
            capabilities = navViewModel.capabilities,
            onNavigate = navViewModel::navigateTo
        )

        is Screen.UsbFileTransfer -> UsbTransferScreen(onBack = { navViewModel.navigateTo(Screen.Skills) })

        is Screen.Files -> FilesPage(onNavigate = { screen ->
            navViewModel.navigateTo(screen)
        })

        is Screen.FileAnalysis -> FileAnalysisPage(onNavigateUp = {
            navViewModel.navigateTo(Screen.Files)
        })

        is Screen.FileClassify -> FileClassifyPage(
            onBack = {
                navViewModel.navigateTo(Screen.Files)
            })

        is Screen.FileOrganize -> FileOrganizePage(
            onBack = {
                navViewModel.navigateTo(Screen.Files)
            })

        is Screen.FileClean -> FileCleanPage(
            onBack = {
                navViewModel.navigateTo(Screen.Files)
            })

        is Screen.Todo -> {
            val todoViewModel: TodoViewModel = koinViewModel()
            TodoScreen(todoViewModel, taskToOpen, onTaskOpened)
        }

        is Screen.CharacterInteraction -> CharacterInteractionScreen(
            onFullScreenChange = { isFullScreen: Boolean ->
                navViewModel.setNavigationBarVisible(!isFullScreen)
            }
        )

        is Screen.AdvancedLlmSettings -> AdvancedLlmSettingsPage(
            onNavigateBack = { navViewModel.leaveLinked(Screen.Settings) },
            onOpenHardware = { navViewModel.openLinked(Screen.Hardware) }
        )

        is Screen.ThemeMatching -> ThemeMatchingScreen(onBack = {
            navViewModel.navigateTo(Screen.Skills)
        })

        is Screen.Hardware -> HardwareScreen(
            onBack = { navViewModel.leaveLinked(Screen.Skills) },
            onModelSettings = { navViewModel.openLinked(Screen.AdvancedLlmSettings) }
        )
    }
}
