package com.example.androidmaiden.presentation.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import com.example.androidmaiden.presentation.ui.adaptive.WindowSizeCategory
import androidx.compose.foundation.layout.*
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import com.example.androidmaiden.presentation.ui.components.CategoryLabel
import com.example.androidmaiden.presentation.ui.components.CategoryTile
import com.example.androidmaiden.presentation.ui.components.categoryColumns
import com.example.androidmaiden.presentation.ui.components.categoryTileHeight
import com.example.androidmaiden.presentation.ui.components.LocalSettingsHeaderProvided
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import com.example.androidmaiden.presentation.ui.theme.core.withTabularFigures
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.platform.stringResource

/** Only resource labels are indexed. Preference values never enter the index. */
internal data class SettingsEntry(
    val section: SettingsSection,
    val title: String,
    val labels: List<String> = emptyList(),
    val target: SettingTarget? = null
) {
    fun matches(words: List<String>): Boolean = words.all { word ->
        title.contains(word, ignoreCase = true) || labels.any { it.contains(word, ignoreCase = true) }
    }
}

internal fun searchWords(query: String) = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

internal fun settingsColumns(width: Float, scale: Float, category: WindowSizeCategory): Int {
    val limit = when (category) {
        WindowSizeCategory.Compact -> 2
        WindowSizeCategory.Medium -> 3
        WindowSizeCategory.Expanded -> 4
    }
    return categoryColumns(width, scale, limit)
}

@Composable
internal fun SettingsBrowser(
    widthCategory: WindowSizeCategory,
    selected: SettingsSection?,
    onSelect: (SettingsSection?) -> Unit,
    initialQuery: String? = null,
    initialLayout: SettingsLayout? = null,
    summary: @Composable (SettingsSection) -> String = { "" },
    content: @Composable (SettingsSection) -> Unit
) {
    // Null is the closed toolbar. An empty query keeps the field focused while browsing.
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    var layout by rememberSettingsLayout(widthCategory, initialLayout)
    val words = remember(query) { searchWords(query.orEmpty()) }
    val grid = layout == SettingsLayout.GRID && words.isEmpty()
    val entries = if (words.isEmpty()) {
        SettingsSection.entries.map { SettingsEntry(it, stringResource(it.titleResId)) }
    } else searchSettings(words)
    val browseState = rememberLazyGridState()
    val searchState = rememberLazyGridState()
    val detail = layout == SettingsLayout.LIST_DETAIL && words.isEmpty()
    val active = selected ?: SettingsSection.APPEARANCE
    val detailScroll = key(active) { rememberScrollState() }
    val navigation = rememberLazyListState()
    val focus = LocalFocusManager.current
    var reveal by remember(layout, widthCategory) { mutableStateOf<SettingReveal?>(null) }
    fun close() {
        focus.clearFocus()
        query = null
    }
    LaunchedEffect(words) {
        if (words.isNotEmpty()) searchState.scrollToItem(0)
    }
    LaunchedEffect(selected, layout, widthCategory, reveal) {
        if (query != null) return@LaunchedEffect
        if (selected != null && layout != SettingsLayout.LIST_DETAIL) {
            browseState.scrollToItem(selected.ordinal)
        }
        reveal?.ready = true
    }
    val sectionContent: @Composable (SettingsSection) -> Unit = { section ->
        CompositionLocalProvider(LocalSettingReveal provides reveal) { content(section) }
    }
    val contentWidth = if (grid) 1120.dp else 800.dp
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 1280.dp).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                Modifier.fillMaxWidth().animateContentSize().padding(horizontal = AppSpacing.large, vertical = AppSpacing.small),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val text = query
                if (text == null) {
                    Text(stringResource("nav_settings"), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    IconButton(onClick = {
                        reveal = null
                        query = ""
                    }) {
                        Icon(Icons.Default.Search, stringResource("settings_search_icon_description"))
                    }
                    if (widthCategory == WindowSizeCategory.Expanded) {
                        LayoutSelector(widthCategory.settingsLayouts, layout) { layout = it }
                    } else IconButton(onClick = { layout = if (grid) SettingsLayout.LIST else SettingsLayout.GRID }) {
                        Icon(if (grid) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView,
                            stringResource(if (grid) "settings_list" else "settings_grid"))
                    }
                } else {
                    val requester = remember { FocusRequester() }
                    OutlinedTextField(
                        value = text,
                        onValueChange = { query = it },
                        singleLine = true,
                        placeholder = { Text(stringResource("settings_search_placeholder")) },
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        trailingIcon = {
                            IconButton(onClick = { close() }) {
                                Icon(Icons.Default.Close, stringResource("settings_close_search_icon_description"))
                            }
                        },
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth().focusRequester(requester).onPreviewKeyEvent {
                            if (it.type == KeyEventType.KeyDown && (it.key == Key.Escape || it.key == Key.Back)) {
                                close()
                                true
                            } else false
                        }
                    )
                    LaunchedEffect(Unit) { requester.requestFocus() }
                }
            }
            if (detail) {
                SettingsPanes(entries, active, navigation, detailScroll, { reveal = null; onSelect(it) }, sectionContent)
            } else BoxWithConstraints(Modifier.widthIn(max = contentWidth).fillMaxSize().padding(horizontal = AppSpacing.large)) {
                val chatHeight = maxHeight - AppSpacing.section * 2
                val columns = if (grid) settingsColumns(maxWidth.value, LocalDensity.current.fontScale, widthCategory) else 1
                val tiles = if (grid) entries.associate { entry ->
                    entry.section to CategoryLabel(entry.title, summary(entry.section))
                } else emptyMap()
                val tileHeight = if (grid) categoryTileHeight(maxWidth, columns, tiles.values) else 0.dp
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    state = if (words.isEmpty()) browseState else searchState,
                    contentPadding = PaddingValues(bottom = AppSpacing.large),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)
                ) {
                    if (entries.isEmpty()) {
                        item {
                            Column(Modifier.padding(AppSpacing.section), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(stringResource("settings_no_matches"))
                                TextButton(onClick = { query = "" }) { Text(stringResource("settings_reset")) }
                            }
                        }
                    }
                    items(entries, key = { it.target?.name ?: it.section.name }, span = {
                        GridItemSpan(if (it.section == selected) maxLineSpan else 1)
                    }) { entry ->
                        val target = entry.target
                        if (target != null) {
                            Surface(
                                onClick = {
                                    close()
                                    reveal = SettingReveal(target)
                                    onSelect(entry.section)
                                },
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.surfaceContainer
                            ) {
                                Row(Modifier.fillMaxWidth().padding(AppSpacing.large),
                                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Icon(entry.section.icon, null, tint = MaterialTheme.colorScheme.primary)
                                    Column {
                                        Text(entry.labels.first(), style = MaterialTheme.typography.titleMedium)
                                        val alias = entry.labels.drop(1).firstOrNull { label ->
                                            words.any { word ->
                                                !entry.labels.first().contains(word, true) &&
                                                    !entry.title.contains(word, true) && label.contains(word, true)
                                            }
                                        }
                                        Text(
                                            if (alias == null) entry.title else "${entry.title} · $alias",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        } else {
                            val expanded = selected == entry.section
                            val toggle: () -> Unit = {
                                reveal = null
                                close()
                                onSelect(if (expanded) null else entry.section)
                            }
                            if (grid && !expanded) {
                                CategoryTile(tiles.getValue(entry.section), entry.section.icon, tileHeight,
                                    stringResource("settings_expand"), toggle)
                            } else {
                                SectionCard(entry, if (expanded) "" else summary(entry.section), expanded, toggle) {
                                    if (entry.section == SettingsSection.CHAT) {
                                        Box(Modifier.heightIn(max = chatHeight.coerceAtLeast(AppSpacing.section))) {
                                            sectionContent(entry.section)
                                        }
                                    } else sectionContent(entry.section)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionCard(
    entry: SettingsEntry,
    summary: String,
    expanded: Boolean,
    toggle: () -> Unit,
    content: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainer) {
        Column(Modifier.animateContentSize()) {
            val label = stringResource(if (expanded) "settings_collapse" else "settings_expand")
            Column(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .clickable(onClickLabel = label, onClick = toggle)
                    .padding(horizontal = AppSpacing.large, vertical = AppSpacing.medium),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.small)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
                    Icon(entry.section.icon, null, tint = colors.primary)
                    Column(Modifier.weight(1f)) {
                        Text(entry.title, style = MaterialTheme.typography.titleMedium)
                        if (!expanded && summary.isNotBlank()) {
                            Text(summary, style = MaterialTheme.typography.bodyMedium.withTabularFigures(), color = colors.onSurfaceVariant)
                        }
                    }
                    Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, label)
                }
            }
            if (expanded) {
                HorizontalDivider(color = colors.outlineVariant)
                CompositionLocalProvider(LocalSettingsHeaderProvided provides true) { content() }
            }
        }
    }
}

@Composable
private fun LayoutSelector(
    options: List<SettingsLayout>,
    layout: SettingsLayout,
    onChange: (SettingsLayout) -> Unit
) {
    Row(Modifier.selectableGroup()) {
        options.forEach { option ->
            val (icon, label) = when (option) {
                SettingsLayout.LIST -> Icons.AutoMirrored.Filled.ViewList to "settings_list"
                SettingsLayout.GRID -> Icons.Default.GridView to "settings_grid"
                SettingsLayout.LIST_DETAIL -> Icons.Default.ViewSidebar to "settings_list_detail"
            }
            val selected = option == layout
            Surface(
                modifier = Modifier.size(48.dp).selectable(selected, role = Role.RadioButton) { onChange(option) },
                shape = MaterialTheme.shapes.large,
                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
            ) {
                Box(contentAlignment = Alignment.Center) { Icon(icon, stringResource(label)) }
            }
        }
    }
}

@Composable
private fun SettingsPanes(
    entries: List<SettingsEntry>,
    active: SettingsSection,
    navigation: LazyListState,
    detailScroll: ScrollState,
    onSelect: (SettingsSection) -> Unit,
    content: @Composable (SettingsSection) -> Unit
) {
    Row(Modifier.fillMaxSize().padding(horizontal = AppSpacing.large),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.section)) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxHeight().selectableGroup(),
            state = navigation,
            verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny),
            contentPadding = PaddingValues(bottom = AppSpacing.large)
        ) {
            items(entries, key = { it.section.name }) { entry ->
                val selected = active == entry.section
                Surface(
                    modifier = Modifier.fillMaxWidth().selectable(selected, role = Role.Tab) { onSelect(entry.section) },
                    shape = MaterialTheme.shapes.large,
                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
                ) {
                    Row(Modifier.heightIn(min = 52.dp).padding(horizontal = AppSpacing.large, vertical = AppSpacing.medium),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
                        Icon(entry.section.icon, null)
                        Text(entry.title, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
        key(active) {
            Column(Modifier.weight(2.3f).fillMaxHeight()
                .then(if (active == SettingsSection.CHAT) Modifier else Modifier.verticalScroll(detailScroll))
                .padding(bottom = AppSpacing.large)) {
                Text(stringResource(active.titleResId), Modifier.padding(vertical = AppSpacing.medium),
                    style = MaterialTheme.typography.titleLarge)
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
                    CompositionLocalProvider(LocalSettingsHeaderProvided provides true) { content(active) }
                }
            }
        }
    }
    LaunchedEffect(active, navigation.layoutInfo.viewportSize) {
        val info = navigation.layoutInfo
        if (info.visibleItemsInfo.none {
                it.index == active.ordinal && it.offset >= 0 && it.offset + it.size <= info.viewportEndOffset
            }) {
            navigation.scrollToItem(active.ordinal)
        }
    }
}
