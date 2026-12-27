package com.example.androidmaiden.presentation.ui.markdown.parser

import com.example.androidmaiden.presentation.ui.markdown.model.MarkdownNode

/**
 * A wrapper engine that uses a 3rd party library for high-fidelity markdown rendering.
 * It handles splitting custom tags like <think> before passing the rest to the library.
 */
class MatureMarkdownEngine : MarkdownEngine {
    
    override fun parse(content: String, isStreaming: Boolean): List<MarkdownNode> {
        val nodes = mutableListOf<MarkdownNode>()
        val lines = markdownLines(content)
        var currentMarkdown = StringBuilder()
        var i = 0
        var codeFence: String? = null
        
        while (i < lines.size) {
            val line = lines[i]
            
            val trimmed = line.trimStart()
            val fence = codeFence
            if (fence != null) {
                currentMarkdown.append(line).append("\n")
                if (trimmed.startsWith(fence) && trimmed.dropWhile { it == fence.first() }.isBlank()) codeFence = null
                i++
            } else if (trimmed.trimEnd().lowercase() in setOf("```lyrics", "```lrc", "~~~lyrics", "~~~lrc")) {
                if (currentMarkdown.isNotBlank()) nodes.add(MarkdownNode.RichText(currentMarkdown.toString().trimEnd()))
                currentMarkdown.clear()
                val delimiter = trimmed.take(3)
                val start = ++i
                while (i < lines.size && lines[i].trim() != delimiter) i++
                nodes.add(MarkdownNode.CodeBlock(lines.subList(start, i).joinToString("\n"), trimmed.drop(3).trim(), i < lines.size))
                if (i < lines.size) i++
            } else if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                codeFence = trimmed.takeWhile { it == trimmed.first() }
                currentMarkdown.append(line).append("\n")
                i++
            } else if (trimmed.startsWith("<think>")) {
                // Emit accumulated markdown
                if (currentMarkdown.isNotEmpty()) {
                    nodes.add(MarkdownNode.RichText(currentMarkdown.toString().trimEnd()))
                    currentMarkdown = StringBuilder()
                }
                
                val contentBuilder = StringBuilder()
                i++
                var isComplete = false
                while (i < lines.size) {
                    if (lines[i].contains("</think>")) {
                        contentBuilder.append(lines[i].substringBefore("</think>"))
                        isComplete = true
                        i++
                        break
                    }
                    contentBuilder.append(lines[i]).append("\n")
                    i++
                }
                nodes.add(MarkdownNode.ThinkBlock(contentBuilder.toString().trimEnd(), isComplete))
            } else {
                currentMarkdown.append(line).append("\n")
                i++
            }
        }
        
        if (currentMarkdown.isNotEmpty()) {
            nodes.add(MarkdownNode.RichText(currentMarkdown.toString().trimEnd()))
        }
        
        return nodes
    }
}
