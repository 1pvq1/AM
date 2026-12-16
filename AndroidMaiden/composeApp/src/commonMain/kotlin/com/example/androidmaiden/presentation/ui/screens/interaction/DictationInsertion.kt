package com.example.androidmaiden.presentation.ui.screens.interaction

internal data class DictationInsertion(val text: String, val cursor: Int)

internal fun spliceDictation(text: String, start: Int, end: Int, transcript: String): DictationInsertion {
    val from = minOf(start, end).coerceIn(0, text.length)
    val to = maxOf(start, end).coerceIn(from, text.length)
    val before = text.substring(0, from)
    val after = text.substring(to)
    val words = transcript.trim()
    val leftSpace = if (needsWordBoundary(before.lastOrNull(), words.firstOrNull())) " " else ""
    val rightSpace = if (needsWordBoundary(words.lastOrNull(), after.firstOrNull())) " " else ""
    val head = before + leftSpace + words
    return DictationInsertion(head + rightSpace + after, head.length)
}

private fun needsWordBoundary(left: Char?, right: Char?): Boolean =
    left != null && right != null && left.isLetterOrDigit() && right.isLetterOrDigit() &&
        // CJK and kana normally compose without inter-word spaces.
        !(left.writesWithoutSpaces() && right.writesWithoutSpaces())

private fun Char.writesWithoutSpaces() =
    this in '\u3040'..'\u30ff' || this in '\u3400'..'\u9fff' ||
        this in '\uf900'..'\ufaff' || this in '\u0e00'..'\u0e7f'
