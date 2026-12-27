package com.example.androidmaiden.presentation.ui.screens.music

import com.example.androidmaiden.domain.model.MusicPanelPreferences
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.rememberTextMeasurer
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import com.example.androidmaiden.presentation.ui.theme.core.MusicTokens
import com.example.androidmaiden.presentation.ui.theme.core.withTabularFigures

internal data class MusicPreferences(
    val enabled: Boolean = false,
    val background: Boolean = false,
    val layout: MusicLayout = MusicLayout.Preview,
    val mini: Boolean = false,
    val panel: MusicPanelPreferences = MusicPanelPreferences()
)

internal enum class MusicOption(val number: Int, val label: String) {
    Original(1, "music_original"), Classic(2, "music_classic"), Vinyl(3, "music_vinyl")
}

internal enum class TunerVersion { v1, v2 }

/** Enum names are persisted. Only registered option/version pairs are selectable. */
internal enum class MusicLayout(val option: MusicOption, val version: TunerVersion, val label: String) {
    Preview(MusicOption.Original, TunerVersion.v1, "music_preview"),
    Cover(MusicOption.Original, TunerVersion.v2, "music_cover"),
    Classic(MusicOption.Classic, TunerVersion.v1, "music_classic"),
    Vinyl(MusicOption.Vinyl, TunerVersion.v1, "music_vinyl");

    fun step(direction: Int): MusicLayout {
        val stops = registry.getValue(option)
        return stops[(stops.indexOf(this) + direction).mod(stops.size)]
    }

    companion object {
        val registry = entries.groupBy { it.option }
    }
}

@Composable
internal fun MusicTuner(layout: MusicLayout, choose: (MusicLayout) -> Unit) {
    val active = MaterialTheme.colorScheme.primary
    val inactive = MaterialTheme.colorScheme.onSurfaceVariant
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val measure = rememberTextMeasurer()
    val headingStyle = MaterialTheme.typography.labelSmall.withTabularFigures()
    val versionStyle = MaterialTheme.typography.labelMedium.withTabularFigures()
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.extraLarge)
        .selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ choose(layout.step(-1)) }, enabled = layout.step(-1) != layout) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(layout.step(-1).label))
        }
        for (group in MusicOption.entries) {
            val versions = MusicLayout.registry.getValue(group)
            val title = stringResource(group.label)
            BoxWithConstraints(Modifier.weight(versions.size.toFloat()), contentAlignment = Alignment.TopCenter) {
                val stopWidth = constraints.maxWidth / versions.size
                val mark = with(LocalDensity.current) { (MusicTokens.dialMark + AppSpacing.small).roundToPx() }
                Row {
                    for (stop in versions) {
                        val selected = stop == layout
                        val color = if (selected) active else inactive
                        val name = stringResource(stop.label)
                        val full = "${stop.version} $name"
                        val caption = if (versions.size > 1 && measure.measure(full, versionStyle).size.width + mark <= stopWidth) {
                            full
                        } else stop.version.name
                        Column(
                            Modifier.weight(1f).selectable(selected, role = Role.RadioButton) { choose(stop) }
                                .semantics { contentDescription = "${group.number} $title, ${stop.version}" +
                                    if (versions.size > 1) " $name" else "" }
                                .heightIn(min = MusicTokens.minimumControl)
                                .padding(top = MusicTokens.tunerLabel * scale),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(AppSpacing.tiny)) {
                                if (selected) Box(Modifier.size(MusicTokens.dialMark).background(active, CircleShape))
                                Text(caption, style = versionStyle, color = color)
                            }
                            Canvas(Modifier.fillMaxWidth(.84f).height(AppSpacing.small)) {
                                for (i in 0..12) {
                                    val x = size.width * i / 12f
                                    val h = if (i == 6) size.height else if (i % 3 == 0) size.height * .65f else size.height * .35f
                                    drawLine(color.copy(alpha = if (selected && i == 6) 1f else .45f),
                                        Offset(x, size.height - h), Offset(x, size.height), AppSpacing.hairline.toPx())
                                }
                            }
                        }
                    }
                }
                val numbered = "${group.number} · $title"
                val heading = when {
                    measure.measure(numbered, headingStyle).size.width + mark / 2 <= constraints.maxWidth -> numbered
                    measure.measure(title, headingStyle).size.width + mark / 2 <= constraints.maxWidth -> title
                    else -> group.number.toString()
                }
                Text(heading, Modifier.clearAndSetSemantics {}.padding(top = AppSpacing.tiny),
                    color = if (layout.option == group) active else inactive, maxLines = 1,
                    style = headingStyle)
            }
        }
        IconButton({ choose(layout.step(1)) }, enabled = layout.step(1) != layout) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(layout.step(1).label))
        }
    }
}
