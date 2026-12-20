package com.example.androidmaiden.presentation.ui.screens.settings.llm

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.androidmaiden.domain.model.LocalAiModel
import com.example.androidmaiden.domain.models.*
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.theme.core.*

@Composable
internal fun catalogText(key: String) = stringResource("catalog_" + key.lowercase())

@Composable
internal fun CatalogDialog(router: TierRouter, local: LocalModelUiState, load: (LocalAiModel) -> Unit, dismiss: () -> Unit) {
    val library = router.library
    val catalog by library.catalog.collectAsState()
    val jobs by library.jobs.collectAsState()
    Dialog(dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.widthIn(max = 1080.dp).fillMaxWidth().fillMaxHeight(.94f),
            shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.padding(AppSpacing.large)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(catalogText("title"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(dismiss) { Text(catalogText("close")) }
                }
                CatalogBrowser(catalog, jobs, library::search, library::credential, library::inspect,
                    { library.download(it) }, router, local, load)
            }
        }
    }
}

@Composable
internal fun CatalogBrowser(
    state: Catalog, jobs: List<ModelManifest>, onSearch: (String) -> Unit,
    onCredential: (String?) -> Unit, onInspect: (String) -> Unit, onDownload: (ModelManifest) -> Unit,
    router: TierRouter? = null, local: LocalModelUiState? = null, load: ((LocalAiModel) -> Unit)? = null,
    initialComparison: Comparison = Comparison()
) {
    var search by remember { mutableStateOf("") }
    var access by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf(VariantSelection()) }
    var comparison by remember { mutableStateOf(initialComparison) }
    val choices = remember { mutableStateMapOf<String, String>() }
    val variants = remember(state.bundles) { state.bundles.map { it.variant() } }
    val tiers = remember(variants) { variants.mapNotNull { it.tier }.distinct().sorted() }
    val results = remember(variants, filter, state.fit) { variants.selectVariants(filter, state.fit) }
    val families = results.families
    val selected = families.mapValues { (key, builds) -> builds.find { it.bundle.id == choices[key] } ?: builds.first() }
    val visible = selected.values.map { it.bundle.id }.toSet()
    val otherJobs = jobs.filter { it.id !in visible && it.phase != Transfer.Cancelled }
    val scroll = rememberScrollState()
    if (router != null) {
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { router.library.refreshFit() }
        LaunchedEffect(jobs.map { it.phase }) { router.library.refreshFit() }
    }
    LaunchedEffect(filter, state.repos, comparison.pins.size, access) { scroll.scrollTo(0) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Embedded Chat recovery already owns scrolling. Short windows scroll the whole browser.
        val bounded = constraints.hasBoundedHeight
        val sticky = bounded && maxHeight >= 480.dp && maxWidth >= 600.dp && LocalDensity.current.fontScale < 1.5f
        Column(if (bounded && !sticky) Modifier.verticalScroll(scroll) else Modifier,
            verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.small),
                itemVerticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(search, { search = it }, Modifier.widthIn(max = 360.dp).fillMaxWidth(),
                    singleLine = true, label = { Text(catalogText("search")) })
                FilledTonalButton({ onSearch(search.trim()) }, enabled = !state.busy) {
                    Text(catalogText(if (search.isBlank()) "browse" else "find"))
                }
                TextButton({ access = !access }) { Text(catalogText("access")) }
            }
            state.fit?.let { fit ->
                Readiness(fit, state.bundles.any { it.total > (256L shl 20) })
            }
            if (variants.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                if (tiers.isNotEmpty()) TierFilter(tiers, filter.tier) { filter = filter.copy(tier = it) }
                VariantFilter.entries.forEach { option ->
                    FilterChip(filter.hardware == option, { filter = filter.copy(hardware = option) }, { Text(catalogText(option.name),
                        style = MaterialTheme.typography.labelLarge.withTabularFigures()) })
                }
            }
            Column(if (sticky) Modifier.weight(1f).verticalScroll(scroll) else Modifier,
                verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
                if (access) TokenEditor(state.busy, onCredential)
                if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                state.notice?.let { Text(it) }
                local?.runtimeError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (comparison.pins.isNotEmpty()) CompareTable(comparison) { comparison = comparison.toggle(it) }
                if (results.hidden > 0) {
                    TextButton({ filter = filter.copy(reveal = !filter.reveal) }) {
                        Icon(if (filter.reveal) Icons.Default.VisibilityOff else Icons.Default.Visibility, null)
                        Spacer(Modifier.width(AppSpacing.small))
                        Text(stringResource(if (filter.reveal) "catalog_hide_other" else "catalog_show_other", results.hidden),
                            style = MaterialTheme.typography.labelLarge.withTabularFigures())
                    }
                }
                if (state.bundles.isNotEmpty() && families.isEmpty() && results.hidden == 0) {
                    TextButton({ filter = VariantSelection() }) { Text(catalogText("reset")) }
                }
                for (repo in state.repos) {
                    val issue = state.issues[repo]
                    val loaded = state.bundles.any { it.repo == repo }
                    if (!loaded || issue != null || repo in state.loading) {
                        Column {
                            Text(repo, style = MaterialTheme.typography.titleSmall.withTabularFigures())
                            issue?.let { Text(catalogText("issue_" + it.name), color = MaterialTheme.colorScheme.error) }
                            FlowRow {
                                TextButton({ onInspect(repo) }, enabled = !state.busy) {
                                    Text(catalogText(if (issue == null) "inspect" else "refresh"))
                                }
                                repositoryPage(repo)?.let { BrowserLink(it, catalogText("request")) }
                            }
                        }
                    }
                    for ((key, build) in selected) if (build.bundle.repo == repo) {
                        key(key) {
                            FamilyCard(build, families.getValue(key), state.fit,
                                jobs.find { it.id == build.bundle.id && it.phase != Transfer.Cancelled },
                                comparison, { comparison = comparison.toggle(build.bundle) },
                                { choices[key] = it.id }, { onDownload(build.bundle) }, { onInspect(repo) },
                                router, local, load)
                        }
                    }
                }
                if (otherJobs.isNotEmpty()) Text(catalogText("transfers"), style = MaterialTheme.typography.titleMedium)
                otherJobs.forEach { job ->
                    Text(job.entry, style = MaterialTheme.typography.titleSmall.withTabularFigures())
                    job.filePage()?.let { BrowserLink(it, catalogText("file")) }
                    TransferPanel(job, router, local, load)
                }
            }
        }
    }
}

@Composable
private fun TierFilter(tiers: List<Double>, selected: Double?, change: (Double?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val all = catalogText("sizes")
    fun label(tier: Double?) = when (tier) {
        null -> all
        2.0 -> "E2B / ≤2B"
        4.0 -> "E4B / ~4B"
        else -> tier.toString().removeSuffix(".0") + "B"
    }
    val style = MaterialTheme.typography.labelLarge.withTabularFigures()
    Box {
        FilterChip(selected != null, { open = true }, { Text(label(selected), style = style) },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) })
        DropdownMenu(open, { open = false }) {
            (listOf(null) + tiers).forEach { tier ->
                DropdownMenuItem({ Text(label(tier), style = style) }, { open = false; change(tier) })
            }
        }
    }
}

@Composable
private fun Readiness(fit: DeviceFit, large: Boolean) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
        FlowRow(Modifier.padding(horizontal = AppSpacing.medium, vertical = AppSpacing.small),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.large)) {
            val network = when (fit.network) {
                "Offline" -> "offline"
                "Metered" -> "metered"
                "Unmetered" -> "unmetered"
                else -> "metering"
            }
            listOf(fit.platform, "RAM " + sizeLabel(fit.ram), catalogText("free") + " " + sizeLabel(fit.free),
                catalogText(network), if (large && network != "unmetered") catalogText("large") else "")
                .filter(String::isNotBlank).forEach { Text(it, style = MaterialTheme.typography.labelLarge.withTabularFigures()) }
        }
    }
}

@Composable
private fun TokenEditor(busy: Boolean, submit: (String?) -> Unit) {
    var secret by remember { mutableStateOf("") }
    Text(catalogText("guide"))
    OutlinedTextField(secret, { secret = it }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(catalogText("token")) }, visualTransformation = PasswordVisualTransformation())
    FlowRow {
        TextButton({ submit(secret.trim()); secret = "" }, enabled = !busy && secret.isNotBlank()) { Text(catalogText("save")) }
        TextButton({ submit(null); secret = "" }, enabled = !busy) { Text(catalogText("remove")) }
    }
}

@Composable
internal fun BrowserLink(url: String, label: String) {
    val handler = LocalUriHandler.current
    var failed by remember(url) { mutableStateOf(false) }
    TextButton({ failed = runCatching { handler.openUri(url) }.isFailure }) { Text("$label ↗") }
    if (failed) Text(catalogText("browser_error"), color = MaterialTheme.colorScheme.error)
}
