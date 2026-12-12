package com.example.androidmaiden.presentation.ui.markdown.parser

private val reasoningTag = Regex("</?think>")

/** Normalizes inline reasoning tags so the existing block parsers agree on visible prose. */
internal fun markdownLines(content: String): List<String> = buildList {
    var fence: String? = null
    for (line in content.lineSequence()) {
        val trimmed = line.trimStart()
        val open = fence
        if (open != null) {
            add(line)
            if (trimmed.startsWith(open) && trimmed.dropWhile { it == open.first() }.isBlank()) fence = null
        } else if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
            fence = trimmed.takeWhile { it == trimmed.first() }
            add(line)
        } else if (reasoningTag.containsMatchIn(line)) {
            var start = 0
            for (tag in reasoningTag.findAll(line)) {
                line.substring(start, tag.range.first).takeUnless(String::isBlank)?.let(::add)
                add(tag.value)
                start = tag.range.last + 1
            }
            line.substring(start).takeUnless(String::isBlank)?.let(::add)
        } else {
            add(line)
        }
    }
}
