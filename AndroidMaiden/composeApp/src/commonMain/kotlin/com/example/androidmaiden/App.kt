package com.example.androidmaiden
import com.example.androidmaiden.presentation.ui.assistant.AssistantHost

import com.example.androidmaiden.presentation.ui.screens.fileSystem.MiniPlayer
import com.example.androidmaiden.presentation.privacy.PrivacyProvider
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import coil3.compose.setSingletonImageLoaderFactory
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.presentation.ui.components.NavigationViewModel
import com.example.androidmaiden.presentation.ui.screens.home.*
import com.example.androidmaiden.presentation.ui.screens.music.*
import org.koin.compose.koinInject
import com.example.androidmaiden.presentation.ui.screens.settings.SettingsViewModel
import com.example.androidmaiden.presentation.ui.screens.skills.*
import com.example.androidmaiden.presentation.ui.screens.todo.TodoViewModel
import com.example.androidmaiden.presentation.ui.screens.usbtransfer.*
import com.example.androidmaiden.presentation.ui.screens.settings.*
import com.example.androidmaiden.presentation.ui.screens.settings.appearance.ControlAppearanceSettingsScreen
import com.example.androidmaiden.presentation.ui.screens.todo.TodoScreen
import com.example.androidmaiden.presentation.ui.screens.fileSystem.dashboard.FilesPage
import com.example.androidmaiden.presentation.ui.screens.fileSystem.FileWorkspaceHost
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
import com.example.androidmaiden.presentation.ui.screens.music.MusicAnnouncerScreen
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

        val display = settingsViewModel.developerDisplay.collectAsState().value ?: return@KoinContext
        val music = koinInject<MusicViewModel>()
        MusicHost(music)
        CompositionLocalProvider(
            LocalMusic provides music,
            LocalNavigation provides navViewModel,
            LocalWindowSizeClass provides effectiveWindowSizeClass,
            LocalAppIconSelection provides if (canChangeAppIcon) AppIconSelection(appIcon, settingsViewModel::setAppIcon) else null
        ) {
            AppTheme(
                themeType = themeType,
                themeMode = themeMode,
                useDynamicColor = useDynamicColor,
                buttonDisplayStyle = buttonDisplayStyle
            ) {
                PrivacyProvider(display, settingsViewModel.aliases(display.privacy.enabled), onProtect = { settingsViewModel.setDisplayOption(DisplayOption.PROTECT, it) }) {
                    val resolvedScreen = navViewModel.capabilities.resolve(currentScreen)
                    if (resolvedScreen != currentScreen) {
                        LaunchedEffect(currentScreen, resolvedScreen) { navViewModel.navigateTo(resolvedScreen) }
                    }
                    val chatViewModel = if (resolvedScreen is Screen.CharacterInteraction) {
                        koinViewModel<CharacterInteractionViewModel>()
                    } else null
                    if (chatViewModel != null) {
                        val requested = navViewModel.requestedChat
                        LaunchedEffect(requested) {
                            if (requested != null) {
                                chatViewModel.onSessionSelect(requested)
                                navViewModel.requestedChat = null
                            }
                        }
                    }
                    val defaultChatStyle = chatViewModel?.defaultAvatarArtStyle?.collectAsState()?.value
                        ?: AvatarArtStyle.PIXEL_ART
                    val portraitBackdrop = chatViewModel?.viewMode == ChatViewMode.VIRTUAL &&
                        (chatViewModel.avatarArtStyleOverride ?: defaultChatStyle).usesIllustrationRig
                    val railLayout = effectiveWindowSizeClass.widthCategory != WindowSizeCategory.Compact
                    val showRail = railLayout && isNavigationBarVisible
                    val rail: @Composable (Modifier) -> Unit = { modifier ->
                        AppNavigationRail(
                            currentScreen = currentScreen,
                            onScreenSelected = { screen -> navViewModel.navigateTo(screen) },
                            windowSizeClass = effectiveWindowSizeClass,
                            modifier = modifier,
                            overAvatar = portraitBackdrop,
                            onToggleLayout = {
                                manualWidthCategory = if (effectiveWindowSizeClass.widthCategory == WindowSizeCategory.Expanded) {
                                    WindowSizeCategory.Medium
                                } else {
                                    WindowSizeCategory.Expanded
                                }
                            }
                        )
                    }

                    Box(Modifier.fillMaxSize()) {
                        Row(Modifier.fillMaxSize()) {
                            if (showRail && !portraitBackdrop) rail(Modifier)

                            Scaffold(
                                bottomBar = {
                                    Column {
                                        MiniPlayer()
                                        if (!railLayout && isNavigationBarVisible) {
                                            AppNavigationBar(
                                                currentScreen = currentScreen,
                                                onScreenSelected = navViewModel::navigateTo,
                                                overAvatar = portraitBackdrop
                                            )
                                        }
                                    }
                                }
                            ) { innerPadding ->
                                val direction = LocalLayoutDirection.current
                                val controlsPadding = if (showRail && portraitBackdrop) {
                                    PaddingValues(
                                        start = innerPadding.calculateStartPadding(direction) +
                                            appNavigationRailWidth(effectiveWindowSizeClass),
                                        top = innerPadding.calculateTopPadding(),
                                        end = innerPadding.calculateEndPadding(direction),
                                        bottom = innerPadding.calculateBottomPadding()
                                    )
                                } else innerPadding
                                val body = if (portraitBackdrop) Modifier else Modifier.padding(innerPadding)
                                Box(Modifier.fillMaxSize().then(body)) {
                                    AssistantHost(resolvedScreen, music) {
                                        AppScreenContent(
                                            currentScreen = resolvedScreen,
                                            navViewModel = navViewModel,
                                            appContentPadding = controlsPadding,
                                            chatViewModel = chatViewModel,
                                            defaultChatStyle = defaultChatStyle,
                                            taskToOpen = taskToOpen,
                                            onTaskOpened = onTaskOpened
                                        )
                                    }
                                }
                            }
                        }
                        if (showRail && portraitBackdrop) rail(Modifier.align(Alignment.TopStart))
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
    appContentPadding: PaddingValues,
    chatViewModel: CharacterInteractionViewModel?,
    defaultChatStyle: AvatarArtStyle,
    taskToOpen: Long?,
    onTaskOpened: () -> Unit
) {
    when (currentScreen) {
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
            onNavigate = navViewModel::visit
        )

        is Screen.MusicAnnouncer -> MusicAnnouncerScreen(onBack = { navViewModel.leaveLinked(Screen.Skills) })

        is Screen.UsbFileTransfer -> UsbTransferScreen(onBack = { navViewModel.navigateTo(Screen.Skills) })

        is Screen.Files, is Screen.FileAnalysis, is Screen.AnalyzeFolder, is Screen.FileClassify, is Screen.FileOrganize, is Screen.FileClean -> {
            val goToFiles = { navViewModel.navigateTo(Screen.Files) }
            FileWorkspaceHost {
                when (currentScreen) {
                    is Screen.Files -> FilesPage(navViewModel::visit)
                    is Screen.FileAnalysis -> FileAnalysisPage(onNavigateUp = goToFiles)
                    is Screen.AnalyzeFolder -> FileAnalysisPage(
                        onNavigateUp = { navViewModel.navigateTo(Screen.FileClean) }, initialFolder = currentScreen.path
                    )
                    is Screen.FileClassify -> key(navViewModel.jumpSequence) { FileClassifyPage(onBack = goToFiles) }
                    is Screen.FileOrganize -> FileOrganizePage(onBack = goToFiles)
                    is Screen.FileClean -> FileCleanPage(onBack = goToFiles,
                        onAnalyze = { navViewModel.navigateTo(Screen.AnalyzeFolder(it)) })
                    else -> Unit
                }
            }
        }

        is Screen.Todo -> {
            val todoViewModel: TodoViewModel = koinViewModel()
            TodoScreen(todoViewModel, taskToOpen, onTaskOpened)
        }

        is Screen.CharacterInteraction -> CharacterInteractionScreen(
            appContentPadding = appContentPadding,
            viewModel = requireNotNull(chatViewModel),
            defaultAvatarArtStyle = defaultChatStyle,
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
