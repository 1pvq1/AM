package com.example.androidmaiden.presentation.ui.screens.settings.llm

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.LocalAiModel
import com.example.androidmaiden.domain.models.*
import com.example.androidmaiden.presentation.ui.theme.core.*

private fun ModelVariant.title(): String =
    if (family.matches(Regex("gemma-4-E?[0-9.]+B-it", RegexOption.IGNORE_CASE))) {
        "Gemma 4 · " + family.split('-')[2].uppercase()
    } else family

private fun count(value: Int) = if (value % 1024 == 0) "${value / 1024}K" else value.toString()

@Composable
private fun ModelVariant.contextLabel(): String {
    val context = bundle.capabilities.context ?: return "—"
    return count(context) + if (context > 8192) " (" + catalogText("app") + " 8K)" else ""
}

@Composable
private fun ModelVariant.useLabel() = catalogText(when {
    target == ModelTarget.GPU -> "gpu_use"
    target.specialized -> "chip_use"
    bundle.capabilities.inputs.orEmpty().size > 1 -> "media"
    else -> "general"
})

@Composable
private fun ModelVariant.targetLabel() = when (target) {
    ModelTarget.Unknown -> bundle.entry
    ModelTarget.NPU -> "NPU"
    ModelTarget.Uncompiled -> "NPU · " + catalogText("uncompiled")
    ModelTarget.Qualcomm -> "Qualcomm " + hardware.substringAfter(' ').uppercase()
    ModelTarget.Intel -> "Intel " + hardware.substringAfter(' ').uppercase()
    ModelTarget.CoreAI -> "CoreAI"
    ModelTarget.Standard -> if (hardware.equals("cpu", true)) "CPU" else catalogText("standard")
    else -> catalogText(target.name)
}

@Composable
private fun HardwareMark(target: ModelTarget) {
    val mark = when (target) {
        ModelTarget.Intel -> "i"
        ModelTarget.Qualcomm -> "Q"
        ModelTarget.TensorG5, ModelTarget.TensorG6 -> "G"
        ModelTarget.CoreAI -> "AI"
        else -> null
    }
    val size = Modifier.size(FilterChipDefaults.IconSize)
    if (mark == null) Icon(if (target == ModelTarget.GPU) Icons.Default.DeveloperBoard else Icons.Default.Memory, null, size)
    else Surface(size, shape = MaterialTheme.shapes.extraSmall, color = MaterialTheme.colorScheme.secondaryContainer) {
        Box(contentAlignment = Alignment.Center) { Text(mark, style = MaterialTheme.typography.labelSmall) }
    }
}

@Composable
private fun Capability(icon: ImageVector, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.tiny)) {
        Icon(icon, null, Modifier.size(FilterChipDefaults.IconSize), tint = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.labelMedium.withTabularFigures())
    }
}

@Composable
internal fun FamilyCard(
    build: ModelVariant, variants: List<ModelVariant>, fit: DeviceFit?, job: ModelManifest?,
    comparison: Comparison, compare: () -> Unit, select: (ModelManifest) -> Unit, download: () -> Unit,
    refresh: () -> Unit, router: TierRouter?, local: LocalModelUiState?, load: ((LocalAiModel) -> Unit)?
) {
    val bundle = build.bundle
    val caps = bundle.capabilities
    val numeric = MaterialTheme.typography.labelLarge.withTabularFigures()
    val metrics = MaterialTheme.typography.titleMedium.withTabularFigures().copy(
        textDirection = androidx.compose.ui.text.style.TextDirection.Ltr)
    var details by remember { mutableStateOf(false) }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.animateContentSize().padding(AppSpacing.large), verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text(build.title(), style = MaterialTheme.typography.titleLarge.withTabularFigures())
                    Text(bundle.repo + " · " + catalogText(if (bundle.repo in Catalog().repos) "curated" else "community"),
                        style = MaterialTheme.typography.bodySmall.withTabularFigures(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                repositoryPage(bundle.repo)?.let { BrowserLink(it, catalogText("request")) }
            }
            if (variants.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                variants.forEach { variant ->
                    FilterChip(variant == build, { select(variant.bundle) }, {
                        Text(variant.targetLabel() + " · " + sizeLabel(variant.bundle.total), style = numeric)
                    }, leadingIcon = { HardwareMark(variant.target) })
                }
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.large),
                itemVerticalAlignment = Alignment.CenterVertically) {
                if (variants.size == 1) HardwareMark(build.target)
                listOfNotNull(sizeLabel(bundle.total), if (build.target == ModelTarget.Unknown) null else build.targetLabel(),
                    caps.context?.let { build.contextLabel() }).forEach {
                    Text(it, style = metrics, fontWeight = FontWeight.Bold)
                }
                val rating = build.fit(fit)
                val tint = when (rating) {
                    VariantFit.ChipMatch, VariantFit.Recommended -> MaterialTheme.colorScheme.primaryContainer
                    VariantFit.TightMemory, VariantFit.Uncompiled -> MaterialTheme.colorScheme.errorContainer
                    else -> MaterialTheme.colorScheme.surfaceContainerHighest
                }
                Surface(shape = MaterialTheme.shapes.small, color = tint) {
                    Text(catalogText(rating.name), Modifier.padding(horizontal = AppSpacing.small,
                        vertical = AppSpacing.tiny), style = numeric)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
                itemVerticalAlignment = Alignment.CenterVertically) {
                Text(build.useLabel(), style = numeric)
                caps.inputs.orEmpty().forEach { mode ->
                    when (mode.lowercase()) {
                        "image", "vision" -> Capability(Icons.Default.Image, catalogText("image"))
                        "audio" -> Capability(Icons.Default.Mic, catalogText("audio"))
                        "text" -> Capability(Icons.Default.TextFields, catalogText("text"))
                        else -> Capability(Icons.Default.Extension, mode)
                    }
                }
                if (caps.tools == true) Capability(Icons.Default.Build, catalogText("tools"))
                if (caps.structured == true) Capability(Icons.Default.Code, catalogText("structured"))
                caps.quantization?.let { Text(it, style = numeric) }
            }
            if (details) {
                SelectionContainer {
                    Column {
                        Text(bundle.entry + " · " + bundle.revision, style = numeric)
                        Text(catalogText("outputs") + " · " + (caps.outputs?.joinToString() ?: "—") +
                            "   " + catalogText("quantization") + " · " + (caps.quantization ?: "—") +
                            "   " + catalogText("structured") + " · " + (caps.structured?.toString() ?: "—"), style = numeric)
                        Text("Tools · " + (caps.tools ?: "unknown") + "   Thinking · " + (caps.thinking ?: "unknown"), style = numeric)
                        Text(catalogText("published"), style = numeric)
                        bundle.files.forEach { Text(it.name + " · " + it.sha256, style = numeric) }
                    }
                }
                TextButton(refresh) { Text(catalogText("refresh")) }
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.small, Alignment.End),
                itemVerticalAlignment = Alignment.CenterVertically) {
                val pinned = comparison.contains(bundle)
                FilterChip(pinned, compare, { Text(catalogText(if (pinned) "unpin" else "compare")) },
                    enabled = pinned || comparison.pins.size < 3)
                TextButton({ details = !details }) { Text(catalogText(if (details) "hide" else "details")) }
                bundle.filePage()?.let { BrowserLink(it, catalogText("file")) }
                if (job == null) {
                    Button(download, enabled = fit != null && fit.blocker(bundle.total) == null) {
                        Text(catalogText("download") + " · " + sizeLabel(bundle.total), style = numeric)
                    }
                }
            }
            Column {
                if (job != null) TransferPanel(job, router, local, load)
                else if (fit == null || fit.blocker(bundle.total) != null) {
                    Text(catalogText(when {
                        fit == null -> "no_fit"
                        !fit.writable -> "readonly"
                        fit.network == "Offline" -> "offline"
                        else -> "space"
                    }), style = numeric, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
internal fun CompareTable(comparison: Comparison, remove: (ModelManifest) -> Unit) {
    val builds = comparison.pins.map { it.variant() }
    val numeric = MaterialTheme.typography.bodyMedium.withTabularFigures()
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(AppSpacing.medium)) {
            Text(catalogText("compare") + " · ${builds.size}/3", style = MaterialTheme.typography.titleMedium.withTabularFigures())
            if (builds.size == 1) {
                Text(catalogText("another"))
                TextButton({ remove(builds.first().bundle) }) { Text(builds.first().bundle.entry + " ×", style = numeric) }
            } else BoxWithConstraints {
                val min = 160.dp * (builds.size + 1)
                Column(Modifier.horizontalScroll(rememberScrollState()).width(maxOf(min, maxWidth))) {
                    Row {
                        Spacer(Modifier.weight(1f))
                        builds.forEach { build ->
                            Column(Modifier.weight(1f)) {
                                Text(build.title() + " · " + build.targetLabel(), style = numeric, fontWeight = FontWeight.Bold)
                                Text(build.bundle.repo.substringBefore('/') + " · " + build.bundle.revision.take(8), style = MaterialTheme.typography.labelSmall.withTabularFigures())
                                TextButton({ remove(build.bundle) }) { Text(catalogText("unpin")) }
                            }
                        }
                    }
                    for (key in listOf("size", "target", "ram", "inputs", "outputs", "context", "use")) {
                        HorizontalDivider()
                        Row(Modifier.padding(vertical = AppSpacing.small)) {
                            Text(catalogText(key), Modifier.weight(1f), style = numeric)
                            builds.forEach { build ->
                                val caps = build.bundle.capabilities
                                Text(when (key) {
                                    "size" -> sizeLabel(build.bundle.total)
                                    "target" -> build.targetLabel()
                                    "ram" -> "≈ " + sizeLabel(build.ramBudget)
                                    "inputs" -> caps.inputs?.joinToString() ?: "—"
                                    "outputs" -> caps.outputs?.joinToString() ?: "—"
                                    "context" -> build.contextLabel()
                                    else -> build.useLabel()
                                }, Modifier.weight(1f).padding(end = AppSpacing.small), style = numeric)
                            }
                        }
                    }
                    Text(catalogText("estimate"), style = MaterialTheme.typography.bodySmall.withTabularFigures())
                }
            }
        }
    }
}
