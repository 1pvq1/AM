package com.example.androidmaiden.presentation.ui.screens.skills

import androidx.compose.material.icons.Icons
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import com.example.androidmaiden.domain.model.*
import androidx.compose.material.icons.filled.*
import com.example.androidmaiden.presentation.ui.adaptive.*
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import com.example.androidmaiden.presentation.ui.theme.core.AppThemeType
import com.example.androidmaiden.presentation.ui.theme.core.ButtonDisplayStyle
import com.example.androidmaiden.presentation.ui.theme.core.ThemeMode
import org.jetbrains.compose.ui.tooling.preview.Preview

/**
 * The Adaptive Coordinator for the Skills screen.
 */
@Composable
fun SkillsAdaptiveCoordinator(
    windowSizeClass: WindowSizeClass,
    features: List<Feature>,
    capabilities: PlatformCapabilities,
    isTreeViewActive: Boolean,
    onTreeViewActiveChange: (Boolean) -> Unit,
    onNavigate: (Screen) -> Unit
) {
    val columns = when (windowSizeClass.widthCategory) {
        WindowSizeCategory.Compact -> 1
        WindowSizeCategory.Medium -> 2
        WindowSizeCategory.Expanded -> 3
    }

    SkillsContent(
        columns = columns,
        features = features,
        capabilities = capabilities,
        isTreeViewActive = isTreeViewActive,
        onTreeViewActiveChange = onTreeViewActiveChange,
        onNavigate = onNavigate
    )
}

// --- Visual Comparison Previews Across 3 Size Classes ---

/**
 * Visual Preview 1: Narrow desktop window (Compact Viewport Size Class).
 */
@Preview(name = "1. Desktop narrow (Compact)", widthDp = 360, heightDp = 800, showBackground = true)
@Composable
fun SkillsAdaptiveCoordinatorCompactPreview() {
    AppTheme(
        themeType = AppThemeType.DEFAULT,
        themeMode = ThemeMode.LIGHT,
        useDynamicColor = false,
        buttonDisplayStyle = ButtonDisplayStyle.ICON_AND_TEXT
    ) {
        Surface {
            SkillsAdaptiveCoordinatorPreviewHelper(WindowSizeCategory.Compact)
        }
    }
}

/**
 * Visual Preview 2: Foldable / Extended (Medium Viewport Size Class).
 */
@Preview(name = "2. Foldable / Extended (Medium)", widthDp = 700, heightDp = 900, showBackground = true)
@Composable
fun SkillsAdaptiveCoordinatorMediumPreview() {
    AppTheme(
        themeType = AppThemeType.DEFAULT,
        themeMode = ThemeMode.DARK,
        useDynamicColor = false,
        buttonDisplayStyle = ButtonDisplayStyle.ICON_AND_TEXT
    ) {
        Surface {
            SkillsAdaptiveCoordinatorPreviewHelper(WindowSizeCategory.Medium)
        }
    }
}

/**
 * Visual Preview 3: Tablet / Desktop Wide Screen (Expanded Viewport Size Class).
 */
@Preview(name = "3. Wide Screen (Expanded)", widthDp = 1200, heightDp = 800, showBackground = true)
@Composable
fun SkillsAdaptiveCoordinatorExpandedPreview() {
    AppTheme(
        themeType = AppThemeType.DEFAULT,
        themeMode = ThemeMode.DARK,
        useDynamicColor = false,
        buttonDisplayStyle = ButtonDisplayStyle.ICON_AND_TEXT
    ) {
        Surface {
            SkillsAdaptiveCoordinatorPreviewHelper(WindowSizeCategory.Expanded)
        }
    }
}

/** Provides identical Skills fixtures for every viewport and varies only the host capabilities. */
@Composable
private fun SkillsAdaptiveCoordinatorPreviewHelper(
    widthCategory: WindowSizeCategory,
    capabilities: PlatformCapabilities = PlatformCapabilities(usbFileTransfer = true)
) {
    val sampleFeatures = listOf(
        Feature(1, "Task Management", "Add, complete, and delete tasks.", Icons.Default.Checklist, Screen.Todo),
        Feature(2, "Character Interaction", "Open the assistant.", Icons.Default.Forum, Screen.CharacterInteraction),
        Feature(3, "Theme Matching", "Customize interface style.", Icons.Default.Palette, Screen.ThemeMatching),
        Feature(4, "Statistical Analysis", "View comprehensive statistics.", Icons.Default.BarChart),
        Feature(5, "Hardware Management", "Monitor device resources.", Icons.Default.Hardware, Screen.Hardware),
        Feature(6, "File Management", "Manage device files.", Icons.Default.Folder, Screen.Files, SkillArea.PLATFORM),
        Feature(7, "USB File Transfer", "Copy files over USB.", Icons.Default.Usb, Screen.UsbFileTransfer, SkillArea.PLATFORM)
    )
    SkillsAdaptiveCoordinator(
        windowSizeClass = WindowSizeClass(widthCategory, WindowSizeCategory.Medium),
        features = sampleFeatures,
        capabilities = capabilities,
        isTreeViewActive = false,
        onTreeViewActiveChange = { },
        onNavigate = { }
    )
}


/** Shows File Management active and USB File Transfer disabled on compact Android. */
@Preview(name = "Android (Compact)", widthDp = 360, heightDp = 800, showBackground = true)
@Composable
private fun AndroidSkillsPreview() {
    AppTheme(
        themeType = AppThemeType.DEFAULT,
        themeMode = ThemeMode.LIGHT,
        useDynamicColor = false,
        buttonDisplayStyle = ButtonDisplayStyle.ICON_AND_TEXT
    ) {
        Surface {
            SkillsAdaptiveCoordinatorPreviewHelper(
                WindowSizeCategory.Compact,
                PlatformCapabilities(deviceFileManagement = true)
            )
        }
    }
}
