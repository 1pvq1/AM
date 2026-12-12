package com.example.androidmaiden.presentation.ui.markdown

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextRange
import com.example.androidmaiden.presentation.ui.markdown.model.MarkdownNode
import com.example.androidmaiden.presentation.ui.markdown.parser.MatureMarkdownEngine
import com.example.androidmaiden.presentation.ui.markdown.parser.ToyMarkdownEngine
import com.mikepenz.markdown.annotator.DefaultAnnotatorSettings
import com.mikepenz.markdown.annotator.buildMarkdownAnnotatedString
import com.mikepenz.markdown.model.markdownAnnotator
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.findChildOfType
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.parser.MarkdownParser

/** Identifies a text cell by position in the parsed reply, even when its text is repeated. */
data class SpeechBlock(val node: Int, val part: Int = 0)
data class SpokenSentence(val block: SpeechBlock, val range: TextRange, val text: String)

private val projectionSettings = DefaultAnnotatorSettings(TextLinkStyles(), SpanStyle(), markdownAnnotator())

internal fun richProseNode(node: ASTNode): ASTNode = node.findChildOfType(MarkdownTokenTypes.ATX_CONTENT)
    ?: node.findChildOfType(MarkdownTokenTypes.SETEXT_CONTENT)
    ?: node

internal fun prepareSpokenSentences(reply: String, rich: Boolean): List<SpokenSentence> = buildList {
    fun addProse(block: SpeechBlock, value: AnnotatedString) {
        sentenceRanges(value.text).forEach { range ->
            val sentence = buildString {
                var offset = range.start
                for (image in value.getStringAnnotations("androidx.compose.foundation.text.inlineContent", range.start, range.end)) {
                    append(value.text.substring(offset, image.start.coerceIn(offset, range.end)))
                    append(' ')
                    offset = image.end.coerceIn(offset, range.end)
                }
                append(value.text.substring(offset, range.end))
            }.trim()
            if (sentence.isNotBlank()) add(SpokenSentence(block, range, sentence))
        }
    }

    val engine = if (rich) MatureMarkdownEngine() else ToyMarkdownEngine()
    engine.parse(reply, isStreaming = false).forEachIndexed { index, node ->
        when (node) {
            is MarkdownNode.Paragraph -> addProse(SpeechBlock(index), node.content)
            is MarkdownNode.Heading -> addProse(SpeechBlock(index), node.content)
            is MarkdownNode.ListBlock -> node.items.forEachIndexed { item, text -> addProse(SpeechBlock(index, item), text) }
            is MarkdownNode.RichText -> {
                fun visit(ast: ASTNode) {
                    when (ast.type) {
                        GFMElementTypes.TABLE, MarkdownElementTypes.CODE_FENCE, MarkdownElementTypes.CODE_BLOCK -> Unit
                        MarkdownElementTypes.PARAGRAPH,
                        MarkdownElementTypes.ATX_1, MarkdownElementTypes.ATX_2, MarkdownElementTypes.ATX_3,
                        MarkdownElementTypes.ATX_4, MarkdownElementTypes.ATX_5, MarkdownElementTypes.ATX_6,
                        MarkdownElementTypes.SETEXT_1, MarkdownElementTypes.SETEXT_2 -> {
                            val text = node.content.buildMarkdownAnnotatedString(richProseNode(ast), TextStyle.Default, projectionSettings)
                            addProse(SpeechBlock(index, ast.startOffset), text)
                        }
                        else -> ast.children.forEach(::visit)
                    }
                }
                visit(MarkdownParser(GFMFlavourDescriptor()).buildMarkdownTreeFromString(node.content))
            }
            else -> Unit
        }
    }
}

/** Splits on sentence punctuation in the rendered prose. Bounds very long utterances for system engines. */
private fun sentenceRanges(text: String): List<TextRange> = buildList {
    val limit = 4000
    var start = 0
    while (start < text.length) {
        if (text[start].isWhitespace()) {
            start++
            continue
        }
        var end = start
        var lastSpace = -1
        while (end < text.length && end - start < limit) {
            val character = text[end++]
            if (character.isWhitespace()) lastSpace = end
            val terminator = character in ".!?。！？…"
            if (!terminator && character != '\n') continue
            var boundary = end
            while (boundary < text.length && text[boundary] in ".!?。！？…\"'”’）)】」』") boundary++
            if (character == '.' && boundary < text.length && !text[boundary].isWhitespace()) continue
            if (boundary - start <= limit) end = boundary
            break
        }
        if (end - start == limit && end < text.length) {
            if (lastSpace > start) end = lastSpace
            if (text[end - 1].isHighSurrogate() && text[end].isLowSurrogate()) end--
        }
        val trimmedEnd = (end - 1 downTo start).firstOrNull { !text[it].isWhitespace() }?.plus(1) ?: end
        add(TextRange(start, trimmedEnd))
        start = end
    }
}
