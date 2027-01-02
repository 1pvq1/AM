package com.example.androidmaiden.presentation.ui.markdown.components

import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.components.AdaptiveActionButton
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.platform.LocalClipboardManager
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.compose.elements.MarkdownCodeFence
import com.mikepenz.markdown.compose.elements.MarkdownCodeBlock
import com.mikepenz.markdown.m3.elements.MarkdownCheckBox
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.androidmaiden.presentation.ui.markdown.components.cells.ThinkCollapseCell
import com.example.androidmaiden.presentation.ui.markdown.model.MarkdownNode
import com.example.androidmaiden.presentation.ui.markdown.SpokenSentence
import androidx.compose.ui.text.TextRange
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.MusicLyrics
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.LyricReader

/**
 * Factory for creating UI cells based on Markdown AST nodes.
 */
@Composable
fun MarkdownCell(
    node: MarkdownNode,
    isMature: Boolean = false,
    index: Int = 0,
    sentence: SpokenSentence? = null,
    follow: Boolean = false
) {
    val isPreview = androidx.compose.ui.platform.LocalInspectionMode.current
    when (node) {
        is MarkdownNode.RichText -> {
            if (isMature && !isPreview) {
                // If it crashes (e.g. in Preview), we use a simple text display fallback.
                // Note: The Mature engine is known to cause NoSuchMethodError in LayoutLib (AS Preview).
                Box(modifier = Modifier.fillMaxWidth()) {
                    com.mikepenz.markdown.m3.Markdown(
                        content = node.content,
                        modifier = Modifier.fillMaxWidth(),
                        components = markdownComponents(
                            paragraph = richReadingComponent(index, sentence, follow) { it.paragraph },
                            heading1 = richReadingComponent(index, sentence, follow, isHeading = true) { it.h1 },
                            heading2 = richReadingComponent(index, sentence, follow, isHeading = true) { it.h2 },
                            heading3 = richReadingComponent(index, sentence, follow, isHeading = true) { it.h3 },
                            heading4 = richReadingComponent(index, sentence, follow, isHeading = true) { it.h4 },
                            heading5 = richReadingComponent(index, sentence, follow, isHeading = true) { it.h5 },
                            heading6 = richReadingComponent(index, sentence, follow, isHeading = true) { it.h6 },
                            setextHeading1 = richReadingComponent(index, sentence, follow, isHeading = true, setext = true) { it.h1 },
                            setextHeading2 = richReadingComponent(index, sentence, follow, isHeading = true, setext = true) { it.h2 },
                            checkbox = { MarkdownCheckBox(it.content, it.node, it.typography.text) },
                            codeFence = {
                                MarkdownCodeFence(it.content, it.node, it.typography.code) { code, language, _ ->
                                    CodeBlockCell(code, language, true)
                                }
                            },
                            codeBlock = {
                                MarkdownCodeBlock(it.content, it.node, it.typography.code) { code, language, _ ->
                                    CodeBlockCell(code, language, true)
                                }
                            }
                        )
                    )
                }
            } else {
                ParagraphCell(androidx.compose.ui.text.AnnotatedString(node.content))
            }
        }
        is MarkdownNode.Paragraph -> ParagraphCell(node.content, sentence?.range, follow)
        is MarkdownNode.Heading -> HeadingCell(node.content, node.level, sentence?.range, follow)
        is MarkdownNode.CodeBlock -> CodeBlockCell(node.code, node.language, node.isComplete)
        is MarkdownNode.ThinkBlock -> ThinkCollapseCell(node.content, node.isComplete)
        is MarkdownNode.ListBlock -> ListCell(node.items, node.isOrdered, sentence, follow)
        is MarkdownNode.Table -> TableCell(node.rows)
        MarkdownNode.Divider -> HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
    }
}

@Composable
private fun ParagraphCell(content: AnnotatedString, range: TextRange? = null, follow: Boolean = false) {
    SpokenText(content, range, follow) { text, modifier, onLayout ->
        Text(text, modifier, style = MaterialTheme.typography.bodyLarge, lineHeight = 24.sp, onTextLayout = onLayout)
    }
}

@Composable
private fun HeadingCell(content: AnnotatedString, level: Int, range: TextRange?, follow: Boolean) {
    val style = when (level) {
        1 -> MaterialTheme.typography.headlineLarge
        2 -> MaterialTheme.typography.headlineMedium
        3 -> MaterialTheme.typography.headlineSmall
        else -> MaterialTheme.typography.titleLarge
    }
    Box(Modifier.padding(top = 8.dp)) {
        SpokenText(content, range, follow) { text, modifier, onLayout ->
            Text(text, modifier, style = style, fontWeight = FontWeight.Bold, onTextLayout = onLayout)
        }
    }
}

@Composable
private fun CodeBlockCell(code: String, language: String?, isComplete: Boolean) {
    if (language?.trim()?.lowercase() in setOf("lyrics", "lrc")) {
        LyricReader(remember(code) {
            MusicLyrics(code, null)
        })
        return
    }
    var expanded by remember { mutableStateOf(true) }
    val clipboard = LocalClipboardManager.current
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).padding(horizontal = 12.dp)
    ) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(language?.uppercase().orEmpty().ifBlank { "Code" }, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
            AdaptiveActionButton(
                Icons.Default.ContentCopy, stringResource(id = "chat_action_copy"),
                tooltip = stringResource(id = "chat_copy_code"), onClick = { clipboard.setText(AnnotatedString(code)) }
            )
            AdaptiveActionButton(
                if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                stringResource(id = if (expanded) "chat_action_collapse" else "chat_action_expand"),
                tooltip = stringResource(id = if (expanded) "chat_collapse_code" else "chat_expand_code"),
                onClick = { expanded = !expanded }
            )
        }
        if (expanded) {
            Text(
                text = if (isComplete) code else "$code ▌",
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 12.dp),
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp)
            )
        }
    }
}

@Composable
private fun ListCell(items: List<AnnotatedString>, isOrdered: Boolean, sentence: SpokenSentence?, follow: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEachIndexed { index, item ->
            Row {
                Text(
                    text = if (isOrdered) "${index + 1}. " else "• ",
                    style = MaterialTheme.typography.bodyLarge
                )
                SpokenText(item, sentence?.takeIf { it.block.part == index }?.range, follow) { text, modifier, onLayout ->
                    Text(text, modifier, style = MaterialTheme.typography.bodyLarge, onTextLayout = onLayout)
                }
            }
        }
    }
}

@Composable
private fun TableCell(rows: List<List<AnnotatedString>>) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
    ) {
        rows.forEachIndexed { index, row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp)
            ) {
                row.forEach { cell ->
                    Box(modifier = Modifier.weight(1f)) {
                        Text(
                            text = cell,
                            style = if (index == 0) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                            fontWeight = if (index == 0) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
            if (index < (rows.size - 1)) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}
