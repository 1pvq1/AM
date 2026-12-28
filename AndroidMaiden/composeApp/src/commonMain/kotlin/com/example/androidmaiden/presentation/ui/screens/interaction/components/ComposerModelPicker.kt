package com.example.androidmaiden.presentation.ui.screens.interaction.components

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import com.example.androidmaiden.presentation.ui.components.TooltipAction
import com.example.androidmaiden.data.network.*
import com.example.androidmaiden.domain.models.*
import com.example.androidmaiden.presentation.privacy.LocalPrivacy
import com.example.androidmaiden.presentation.ui.screens.interaction.*
import com.example.androidmaiden.presentation.ui.theme.core.*
import kotlinx.coroutines.CancellationException

private val LlmProvider?.glyph get() = when (this?.type) {
    LlmProviderType.ON_DEVICE -> Icons.Default.Memory
    LlmProviderType.LOCAL_LM_STUDIO -> Icons.Default.Dns
    else -> Icons.Default.Cloud
}

internal data class SourceOption(val provider: LlmProvider, val status: String, val supported: Boolean)
internal data class ModelOption(val id: String, val label: String, val status: ChatReadiness, val tier: String? = null)
internal sealed interface PickerList {
    data object Loading : PickerList
    data object Failed : PickerList
    data class Content(val rows: List<ModelOption>) : PickerList
}

/** Keep family, generation and parameter size ahead of quantization and file suffixes. */
internal fun modelLabelsByLength(name: String): List<String> {
    val base = name.substringAfterLast('/').removeSuffix(".litertlm").removeSuffix(".gguf")
    val words = base.split(Regex("""[-_\s:]+""")).filter { it.isNotEmpty() }
    val family = words.firstOrNull() ?: return listOf(name)
    val version = words.getOrNull(1)?.takeIf { it.toDoubleOrNull() != null }.orEmpty()
    val size = words.drop(1).firstOrNull { it.matches(Regex("""(?i)e?\d+(?:\.\d+)?[bm]""")) }?.uppercase()
    val short = family.replaceFirstChar { it.uppercaseChar() }
    val prefix = listOf(short, version).filter { it.isNotEmpty() }.joinToString(" ")
    if (size != null) return listOf(name, "$prefix $size", "$short $size", "${short.first()}$version $size").distinct()
    val tail = words.last()
    return listOf(name, base, "$prefix $tail", short, short.take(4)).distinct()
}

@Composable
internal fun ModelPill(provider: LlmProvider?, name: String, state: ChatReadiness, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val description = listOfNotNull(provider?.name, name, state.label).joinToString(", ")
    val labels = remember(name) { modelLabelsByLength(name) }
    val measurer = rememberTextMeasurer()
    TooltipAction(description) {
        Surface(onClick = open, shape = CircleShape, color = colors.surfaceContainerHigh,
            modifier = Modifier.widthIn(max = ChatLayout.modelPillWidth).semantics { contentDescription = description }) {
            BoxWithConstraints {
                val compact = maxWidth < ChatLayout.modelIconThreshold
                val style = if (compact) MaterialTheme.typography.labelSmall.compactFigures()
                    else MaterialTheme.typography.labelLarge.withTabularFigures()
                val padding = ChatSpacing.tiny
                val chrome = if (compact) padding * 2 else ChatLayout.iconSize + ChatLayout.contextGlyphSize + padding * 4
                val space = constraints.maxWidth - with(LocalDensity.current) { chrome.roundToPx() }
                val label = labels.firstOrNull { measurer.measure(it, style, softWrap = false).size.width <= space }
                    ?: labels.last()
                val dot = when (state) {
                    ChatReadiness.Ready -> Modifier.background(colors.chatReady, CircleShape)
                    ChatReadiness.Unloaded -> Modifier.border(ChatSpacing.ringStroke, colors.outline, CircleShape)
                    ChatReadiness.Loading, ChatReadiness.Checking -> Modifier.background(colors.primary, CircleShape)
                    else -> Modifier.background(colors.error, CircleShape)
                }
                Row(Modifier.padding(horizontal = padding, vertical = ChatSpacing.small),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(padding)) {
                    if (!compact) Box {
                        Icon(provider.glyph, null, Modifier.size(ChatLayout.iconSize), tint = colors.primary)
                        Spacer(Modifier.align(Alignment.BottomEnd).size(ChatSpacing.small)
                            .background(colors.surfaceContainerHigh, CircleShape).then(dot))
                    }
                    Text(label, Modifier.weight(1f, fill = false), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (!compact) Icon(Icons.Default.ArrowDropDown, null, Modifier.size(ChatLayout.contextGlyphSize))
                }
                if (compact) Spacer(Modifier.align(Alignment.BottomCenter).padding(bottom = ChatSpacing.ringStroke)
                    .size(ChatSpacing.tiny).then(dot))
            }
        }
    }
}

@Composable
internal fun ModelMenu(
    wide: Boolean, providers: List<LlmProvider>, active: LlmProvider?, activeId: String?,
    current: Map<String, String>, models: ChatModels, state: ChatReadiness,
    dismiss: () -> Unit, choose: (LlmProvider, String) -> Unit, configure: (LlmProvider?) -> Unit, routing: () -> Unit
) {
    val workspace = LocalChatWorkspace.current
    val privacy = LocalPrivacy.current
    val sources = providers.sortedBy { when (it.type) {
        LlmProviderType.ON_DEVICE -> 0
        LlmProviderType.LOCAL_LM_STUDIO -> 1
        else -> 2
    } }.map { provider ->
        val supported = workspace?.supportsProvider(provider) != false &&
            (provider.type != LlmProviderType.LOCAL_LM_STUDIO || !provider.baseUrl.isNullOrBlank())
        val label = when {
            !supported -> "Unavailable"
            active?.id == provider.id -> state.label
            provider.type == LlmProviderType.ON_DEVICE && models.runtime.backend != null -> "Loaded"
            provider.type == LlmProviderType.ON_DEVICE -> "Unloaded"
            else -> "Browse"
        }
        SourceOption(provider, label, supported)
    }
    var selected by remember { mutableStateOf(active?.id?.takeIf { id ->
        wide && sources.any { it.provider.id == id && it.supported }
    }) }
    val source = sources.firstOrNull { it.provider.id == selected && it.supported }?.provider
    var retry by remember { mutableIntStateOf(0) }
    val directory by key(source, retry) {
        produceState<Map<String, String>?>(null) {
            if (source == null) return@produceState
            value = try {
                if (source.id == active?.id && current.isNotEmpty() && retry == 0) current
                else workspace?.browseModels(source).orEmpty()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) { emptyMap() }
        }
    }
    val rows = directory?.map { (id, name) ->
        val local = source?.type == LlmProviderType.ON_DEVICE
        ModelOption(id, privacy.name(id, name), if (local) models.state(id) else ChatReadiness.Ready,
            if (!local) null else when (id) {
                models.tiers.fast -> "Fast"
                models.tiers.quality -> "Quality"
                else -> null
            })
    }
    val listing = when {
        rows == null -> PickerList.Loading
        rows.isEmpty() -> PickerList.Failed
        else -> PickerList.Content(rows)
    }
    DropdownMenu(true, dismiss, modifier = Modifier.width(if (wide) ChatLayout.detailWidth else ChatLayout.historyDrawerWidth)) {
        PickerContent(wide, sources, source, listing, activeId.takeIf { source?.id == active?.id },
            select = { selected = it?.id }, choose = { id -> source?.let { choose(it, id) } },
            configure = configure, retry = { retry++ }, routing = routing.takeIf { workspace?.router != null })
    }
}

@Composable
internal fun PickerContent(
    wide: Boolean, sources: List<SourceOption>, source: LlmProvider?, list: PickerList, activeId: String?,
    select: (LlmProvider?) -> Unit, choose: (String) -> Unit, configure: (LlmProvider?) -> Unit, retry: () -> Unit,
    routing: (() -> Unit)?
) {
    val colors = MaterialTheme.colorScheme
    val label = MaterialTheme.typography.labelMedium.withTabularFigures()
    Row(Modifier.fillMaxWidth().heightIn(max = ChatLayout.pickerListHeight)) {
        if (wide || source == null) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Text("Provider", Modifier.padding(ChatSpacing.medium), style = label, color = colors.primary)
                sources.forEach { item ->
                    val provider = item.provider
                    val selected = source?.id == provider.id
                    Surface(onClick = { if (item.supported) select(provider) else configure(provider) },
                        color = if (selected) colors.secondaryContainer else colors.surface,
                        shape = MaterialTheme.shapes.medium, modifier = Modifier.padding(horizontal = ChatSpacing.tiny)) {
                        Row(Modifier.fillMaxWidth().padding(ChatSpacing.medium), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(ChatSpacing.small)) {
                            Icon(provider.glyph, null, Modifier.size(ChatLayout.iconSize))
                            Column(Modifier.weight(1f)) {
                                Text(provider.name, style = MaterialTheme.typography.bodyMedium)
                                if (!item.supported) Text(item.status, style = label)
                            }
                            Text(if (item.supported) item.status else "Configure", style = label,
                                color = if (item.supported) colors.onSurfaceVariant else colors.primary)
                        }
                    }
                }
            }
        }
        if (wide || source != null) key(source?.id) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                if (!wide) TextButton({ select(null) }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Providers", Modifier.size(ChatLayout.iconSize))
                    Text(source?.name.orEmpty(), Modifier.padding(start = ChatSpacing.small))
                } else Text("Model", Modifier.padding(ChatSpacing.medium), style = label, color = colors.primary)
                if (source == null) Text("Choose a provider", Modifier.padding(ChatSpacing.medium))
                else when (list) {
                    PickerList.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    PickerList.Failed -> Column(Modifier.padding(horizontal = ChatSpacing.medium)) {
                        Text(if (source.type == LlmProviderType.ON_DEVICE) "No models installed" else "No models reachable")
                        Row {
                            TextButton(retry) { Text("Retry") }
                            TextButton({ configure(source) }) { Text("Configure") }
                        }
                    }
                    is PickerList.Content -> list.rows.forEach { item ->
                        val blocked = item.status in setOf(ChatReadiness.Corrupted, ChatReadiness.Unavailable)
                        val active = activeId == item.id
                        Surface(onClick = { if (blocked) configure(source) else choose(item.id) },
                            color = if (active) colors.primaryContainer else colors.surface,
                            shape = MaterialTheme.shapes.medium, modifier = Modifier.padding(horizontal = ChatSpacing.tiny)) {
                            Row(Modifier.fillMaxWidth().padding(ChatSpacing.medium), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(item.label, style = MaterialTheme.typography.bodyMedium.withTabularFigures(),
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(listOfNotNull(item.tier, item.status.label, "Manage".takeIf { blocked }).joinToString(" · "),
                                        style = label, color = if (blocked) colors.error else colors.onSurfaceVariant)
                                }
                                if (active) Icon(Icons.Default.Check, "Selected", tint = colors.primary)
                            }
                        }
                    }
                }
            }
        }
    }
    HorizontalDivider(Modifier.padding(top = ChatSpacing.small))
    FlowRow(Modifier.padding(horizontal = ChatSpacing.small)) {
        TextButton({ configure(null) }) {
            Text("Manage / Download models")
            Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.padding(start = ChatSpacing.tiny).size(ChatLayout.contextGlyphSize))
        }
        if (routing != null) TextButton(routing) { Text("On-device routing") }
    }
}
