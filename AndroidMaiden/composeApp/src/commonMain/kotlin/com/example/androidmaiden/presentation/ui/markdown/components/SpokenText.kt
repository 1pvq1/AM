package com.example.androidmaiden.presentation.ui.markdown.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import com.example.androidmaiden.presentation.ui.markdown.SpeechBlock
import com.example.androidmaiden.presentation.ui.markdown.SpokenSentence
import com.example.androidmaiden.presentation.ui.markdown.richProseNode
import com.mikepenz.markdown.annotator.annotatorSettings
import com.mikepenz.markdown.annotator.buildMarkdownAnnotatedString
import com.mikepenz.markdown.compose.components.MarkdownComponent
import com.mikepenz.markdown.compose.elements.MarkdownHeader
import com.mikepenz.markdown.compose.elements.MarkdownParagraph
import com.mikepenz.markdown.compose.elements.MarkdownText
import com.mikepenz.markdown.model.MarkdownTypography
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import org.intellij.markdown.MarkdownTokenTypes

/** The chat scroll container reports unclipped positions in the Compose root. */
internal class SpokenTextViewport(private val scrollBy: suspend (Float) -> Unit) {
    private var bounds by mutableStateOf<Rect?>(null)

    fun positioned(top: Float, height: Int) {
        bounds = Rect(0f, top, 0f, top + height)
    }

    suspend fun reveal(position: Offset, textBounds: Rect, inset: Float) {
        val visible = snapshotFlow { bounds }.filterNotNull().first()
        val top = position.y + textBounds.top
        val bottom = position.y + textBounds.bottom
        val visibleTop = visible.top + inset
        val visibleBottom = visible.bottom - inset
        val distance = when {
            top < visibleTop || bottom - top > visibleBottom - visibleTop -> top - visibleTop
            bottom > visibleBottom -> bottom - visibleBottom
            else -> 0f
        }
        if (kotlin.math.abs(distance) >= 1f) scrollBy(distance)
    }
}

internal val LocalSpokenTextViewport = staticCompositionLocalOf<SpokenTextViewport?> { null }

@Composable
internal fun SpokenText(
    text: AnnotatedString,
    range: TextRange?,
    follow: Boolean,
    content: @Composable (AnnotatedString, Modifier, (TextLayoutResult) -> Unit) -> Unit
) {
    if (range == null || range.start < 0 || range.end > text.length || range.collapsed) {
        content(text, Modifier) {}
        return
    }
    val colors = MaterialTheme.colorScheme
    val marked = remember(text, range, colors.onPrimaryContainer, colors.primaryContainer) {
        AnnotatedString.Builder(text).apply {
            addStyle(SpanStyle(color = colors.onPrimaryContainer, background = colors.primaryContainer), range.start, range.end)
        }.toAnnotatedString()
    }
    val viewport = LocalSpokenTextViewport.current
    if (!follow || viewport == null) {
        content(marked, Modifier) {}
        return
    }
    val inset = with(LocalDensity.current) { 8.dp.toPx() }
    var layout by remember(text.text) { mutableStateOf<TextLayoutResult?>(null) }
    var position by remember { mutableStateOf<Offset?>(null) }
    LaunchedEffect(viewport, range, text.text, inset) {
        val (measured, origin) = snapshotFlow {
            val currentLayout = layout
            val currentPosition = position
            if (currentLayout != null && currentPosition != null) currentLayout to currentPosition else null
        }.filterNotNull().first()
        viewport.reveal(origin, measured.getPathForRange(range.start, range.end).getBounds(), inset)
    }
    content(marked, Modifier.onGloballyPositioned { position = it.positionInRoot() }) { layout = it }
}

internal fun richReadingComponent(
    nodeIndex: Int,
    sentence: SpokenSentence?,
    follow: Boolean,
    isHeading: Boolean = false,
    setext: Boolean = false,
    styleFor: (MarkdownTypography) -> TextStyle
): MarkdownComponent = { model ->
    val style = styleFor(model.typography)
    if (sentence?.block == SpeechBlock(nodeIndex, model.node.startOffset)) {
        val settings = annotatorSettings()
        val text = remember(model.content, model.node, style, settings) {
            model.content.buildMarkdownAnnotatedString(richProseNode(model.node), style, settings)
        }
        SpokenText(text, sentence.range, follow) { annotated, modifier, onLayout ->
            MarkdownText(
                annotated,
                if (isHeading) modifier.semantics { heading() } else modifier,
                style,
                onTextLayout = { result, _ -> onLayout(result) }
            )
        }
    } else if (isHeading) {
        MarkdownHeader(model.content, model.node, style,
            if (setext) MarkdownTokenTypes.SETEXT_CONTENT else MarkdownTokenTypes.ATX_CONTENT)
    } else {
        MarkdownParagraph(model.content, model.node, style = style)
    }
}
