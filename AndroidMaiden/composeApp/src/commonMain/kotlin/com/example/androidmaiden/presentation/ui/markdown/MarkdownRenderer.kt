package com.example.androidmaiden.presentation.ui.markdown

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.presentation.ui.markdown.components.MarkdownCell
import com.example.androidmaiden.presentation.ui.markdown.parser.MatureMarkdownEngine
import com.example.androidmaiden.presentation.ui.markdown.parser.ToyMarkdownEngine

/**
 * A Composable that renders Markdown text using either a Toy or Mature engine.
 * Supports LLM-specific features like "Think" blocks and streaming sanitization.
 */
@Composable
fun MarkdownRenderer(
    content: String,
    isStreaming: Boolean = false,
    modifier: Modifier = Modifier,
    richMarkdown: Boolean = false,
    spokenSentence: SpokenSentence? = null,
    followSpeech: Boolean = false
) {
    val toyEngine = remember { ToyMarkdownEngine() }
    val matureEngine = remember { MatureMarkdownEngine() }

    val rich = richMarkdown && !isStreaming
    val engine = if (rich) matureEngine else toyEngine
    
    val nodes = remember(content, engine, isStreaming) {
        engine.parse(content, isStreaming)
    }

    SelectionContainer(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            nodes.forEachIndexed { index, node ->
                MarkdownCell(node, rich, index, spokenSentence?.takeIf { !isStreaming && it.block.node == index }, followSpeech)
            }
        }
    }
}
