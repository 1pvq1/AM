package com.example.androidmaiden.presentation.ui.components

import androidx.compose.runtime.*
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.semantics.*
import androidx.compose.ui.input.key.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.androidmaiden.domain.model.Screen
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.adaptive.WindowSizeCategory
import com.example.androidmaiden.presentation.ui.adaptive.WindowSizeClass
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.ui.tooling.preview.Preview
import androidmaiden.composeapp.generated.resources.*

@Preview
@Composable
fun AppNavigationBarPreview() {
    AppNavigationBar(currentScreen = Screen.Home, onScreenSelected = {})
}


@Composable
fun AppNavigationBar(
    currentScreen: Screen,
    onScreenSelected: (Screen) -> Unit,
    overAvatar: Boolean = false
) {
    val recent = LocalNavigation.current?.recent?.collectAsState()?.value.orEmpty()
    SkillsNavigationBar(currentScreen, onScreenSelected, overAvatar, recent)
}

@Composable
internal fun SkillsNavigationBar(
    currentScreen: Screen,
    onScreenSelected: (Screen) -> Unit,
    overAvatar: Boolean,
    recent: List<SkillLink>
) {
    val color = NavigationBarDefaults.containerColor
    NavigationBar(
        containerColor = if (overAvatar) color.copy(alpha = 0.76f) else color,
        contentColor = contentColorFor(color)
    ) {
        NavigationBarItem(
            selected = currentScreen is Screen.Home,
            onClick = { onScreenSelected(Screen.Home) },
            icon = { Icon(Icons.Filled.Home, contentDescription = stringResource(id = "nav_home")) },
            label = { Text(stringResource(id = "nav_home")) }
        )
        if (recent.isNotEmpty()) ShortcutSlot(recent.getOrNull(1), Modifier.width(48.dp))
        SkillsButton(currentScreen == Screen.Skills, Modifier.weight(1f)) { onScreenSelected(Screen.Skills) }
        if (recent.isNotEmpty()) ShortcutSlot(recent.first(), Modifier.width(48.dp))
        NavigationBarItem(
            selected = currentScreen is Screen.Settings,
            onClick = { onScreenSelected(Screen.Settings) },
            icon = { Icon(Icons.Filled.Settings, contentDescription = stringResource(id = "nav_settings")) },
            label = { Text(stringResource(id = "nav_settings")) }
        )
    }
}


@Preview
@Composable
fun AppNavigationRailPreview() {
    AppNavigationRail(
        currentScreen = Screen.Home,
        onScreenSelected = {},
        windowSizeClass = WindowSizeClass(WindowSizeCategory.Medium, WindowSizeCategory.Medium),
        onToggleLayout = {}
    )
}

@Composable
fun AppNavigationRail(
    currentScreen: Screen,
    onScreenSelected: (Screen) -> Unit,
    windowSizeClass: WindowSizeClass,
    onToggleLayout: () -> Unit,
    modifier: Modifier = Modifier,
    overAvatar: Boolean = false
) {
    val isExpanded = windowSizeClass.widthCategory == WindowSizeCategory.Expanded
    val color = NavigationRailDefaults.ContainerColor

    NavigationRail(
        modifier = modifier.width(appNavigationRailWidth(windowSizeClass)),
        containerColor = if (overAvatar) color.copy(alpha = 0.76f) else color,
        contentColor = contentColorFor(color),
        header = {
            AppNavigationHeader(isExpanded = isExpanded, onToggleLayout = onToggleLayout)
        }
    ) {
        Spacer(Modifier.height(16.dp))
        
        AppNavigationRailItem(
            selected = currentScreen is Screen.Home,
            onClick = { onScreenSelected(Screen.Home) },
            icon = Icons.Filled.Home,
            label = stringResource(id = "nav_home"),
            isExpanded = isExpanded
        )
        val nav = LocalNavigation.current
        val recent = nav?.recent?.collectAsState()?.value.orEmpty()
        if (recent.isNotEmpty()) ShortcutSlot(recent.getOrNull(1), Modifier.fillMaxWidth())
        SkillsButton(currentScreen == Screen.Skills, Modifier.fillMaxWidth()) { onScreenSelected(Screen.Skills) }
        if (recent.isNotEmpty()) ShortcutSlot(recent.first(), Modifier.fillMaxWidth())
        AppNavigationRailItem(
            selected = currentScreen is Screen.Settings,
            onClick = { onScreenSelected(Screen.Settings) },
            icon = Icons.Filled.Settings,
            label = stringResource(id = "nav_settings"),
            isExpanded = isExpanded
        )
    }
}

internal fun appNavigationRailWidth(windowSizeClass: WindowSizeClass) =
    if (windowSizeClass.widthCategory == WindowSizeCategory.Expanded) 200.dp else 80.dp

/** Displays the app branding and the layout toggle in either rail width. */
@Composable
private fun AppNavigationHeader(isExpanded: Boolean, onToggleLayout: () -> Unit) {
    if (isExpanded) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggleLayout() }
                .padding(horizontal = 16.dp, vertical = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NavigationBrand(40)
            Column {
                Text(
                    text = "AM",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                )
                Text(
                    text = "AndroidMaiden",
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 10.sp
                    )
                )
            }
        }
    } else {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .clickable { onToggleLayout() }
                .padding(vertical = 16.dp)
        ) {
            NavigationBrand(32)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "AM",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.ExtraBold
                )
            )
        }
    }
}

@Composable
private fun AppNavigationRailItem(
    selected: Boolean,
    onClick: () -> Unit,
    icon: ImageVector,
    label: String,
    isExpanded: Boolean
) {
    if (isExpanded) {
        // Horizontal layout for Expanded
        Surface(
            selected = selected,
            onClick = onClick,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            shape = MaterialTheme.shapes.medium,
            color = if (selected) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent
        ) {
            Row(
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    } else {
        // Vertical layout for Medium (Default Rail behavior)
        NavigationRailItem(
            selected = selected,
            onClick = onClick,
            icon = { Icon(icon, contentDescription = label) },
            label = { Text(label) }
        )
    }
}


/** Uses the chosen desktop artwork and the existing themed mark on other platforms. */
@Composable
private fun NavigationBrand(size: Int) {
    val selection = LocalAppIconSelection.current
    if (selection != null) {
        AppIconArtwork(selection.icon, "Toggle Layout", Modifier.size(size.dp))
    } else {
        Icon(
            painter = painterResource(Res.drawable.am_app_icon),
            contentDescription = "Toggle Layout",
            modifier = Modifier.size(size.dp),
            tint = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun ShortcutSlot(link: SkillLink?, modifier: Modifier) {
    val nav = LocalNavigation.current
    Box(modifier.height(48.dp), contentAlignment = Alignment.Center) {
        if (link != null) IconButton(onClick = { nav?.jump(link) }) {
            Icon(link.icon, link.category ?: link.screen.title)
        }
    }
}

@Composable
private fun SkillsButton(selected: Boolean, modifier: Modifier, open: () -> Unit) {
    val nav = LocalNavigation.current
    val clear = stringResource("skills_clear_recent")
    val label = stringResource("nav_skills")
    Column(modifier.heightIn(min = 56.dp).onPreviewKeyEvent {
        if (it.type == KeyEventType.KeyUp && it.key == Key.Delete) {
            nav?.record(null)
            true
        } else false
    }.combinedClickable(onLongClickLabel = clear, onLongClick = { nav?.record(null) }, onClick = open)
        .semantics { this.selected = selected }, horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = if (selected) MaterialTheme.colorScheme.secondaryContainer
            else androidx.compose.ui.graphics.Color.Transparent) {
            Icon(Icons.Default.Star, null, Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
        }
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}
