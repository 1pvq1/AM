package com.example.androidmaiden.presentation.ui.features.character

import androidmaiden.composeapp.generated.resources.Res
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.character.BoundAction
import com.example.androidmaiden.domain.character.CharacterRenderState
import com.example.androidmaiden.platform.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.ExperimentalResourceApi

internal const val AvatarSvgResource = "files/detailed-avatar.svg"

@OptIn(ExperimentalResourceApi::class)
@Composable
internal fun SvgAvatar(
    action: BoundAction?,
    readFrame: () -> CharacterRenderState,
    zoom: Float,
    modifier: Modifier,
    expressionPreview: ExpressionPreviewLayers? = null,
    backdrop: Boolean = false
) {
    val asset by produceState<Result<Map<IllustrationLayer, ImageVector>>?>(null) {
        value = try {
            val bytes = Res.readBytes(AvatarSvgResource)
            Result.success(withContext(Dispatchers.Default) { parseAvatarSvg(bytes.decodeToString()) })
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Result.failure(error)
        }
    }
    val vectors = asset?.getOrNull()
    if (vectors == null) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text(stringResource(id = if (asset == null) "avatar_svg_loading" else "avatar_svg_error"))
        }
        return
    }
    val painters = IllustrationLayer.entries.associateWith { rememberVectorPainter(vectors.getValue(it)) }
    IllustratedAvatarCanvas(action, readFrame, zoom, modifier, painters, expressionPreview, backdrop)
}

private val groups = Regex("""<g\b([^>]*)>(.*?)</g\s*>""", RegexOption.DOT_MATCHES_ALL)
private val paths = Regex("""<path\b([^>]*)>""")
private val attributes = Regex("""([\w-]+)\s*=\s*(?:"([^"]*)"|'([^']*)')""")
private const val SvgNumber = """[-+]?(?:\d*\.\d+|\d+\.?\d*)(?:[eE][-+]?\d+)?"""
private val translation = Regex("""translate\(\s*($SvgNumber)(?:[,\s]+($SvgNumber))?\s*\)""")

private fun String.svgAttributes() = attributes.findAll(this).associate { match ->
    match.groupValues[1] to (match.groups[2]?.value ?: match.groupValues[3])
}

/** Reads the bundled rig format: named layers with solid-fill SVG paths and local translations. */
internal fun parseAvatarSvg(svg: String): Map<IllustrationLayer, ImageVector> {
    val byId = mutableMapOf<String, String>()
    for (group in groups.findAll(svg)) {
        val id = group.groupValues[1].svgAttributes().getValue("id")
        require(byId.put(id, group.groupValues[2]) == null) { "Duplicate SVG layer $id" }
    }
    return IllustrationLayer.entries.associateWith { layer ->
        val builder = ImageVector.Builder(
            name = layer.svgId,
            defaultWidth = RigWidth.dp,
            defaultHeight = RigHeight.dp,
            viewportWidth = RigWidth.toFloat(),
            viewportHeight = RigHeight.toFloat()
        )
        val layerPaths = paths.findAll(byId.getValue(layer.svgId)).toList()
        require(layerPaths.isNotEmpty()) { "Empty SVG layer ${layer.svgId}" }
        for (path in layerPaths) {
            val attrs = path.groupValues[1].svgAttributes()
            val fill = attrs.getValue("fill")
            require(fill.startsWith('#') && fill.length == 7) { "Expected a six-digit SVG fill" }
            val offset = attrs["transform"]?.let { transform ->
                requireNotNull(translation.matchEntire(transform.trim())) { "Unsupported SVG transform" }
            }
            if (offset != null) {
                builder.addGroup(
                    translationX = offset.groupValues[1].toFloat(),
                    translationY = offset.groupValues[2].toFloatOrNull() ?: 0f
                )
            }
            builder.addPath(
                pathData = PathParser().parsePathString(attrs.getValue("d")).toNodes(),
                pathFillType = if (attrs["fill-rule"] == "evenodd") PathFillType.EvenOdd else PathFillType.NonZero,
                fill = SolidColor(Color(0xff000000.toInt() or fill.drop(1).toInt(radix = 16))),
                fillAlpha = attrs["fill-opacity"]?.toFloat()?.coerceIn(0f, 1f) ?: 1f
            )
            if (offset != null) builder.clearGroup()
        }
        builder.build()
    }
}
