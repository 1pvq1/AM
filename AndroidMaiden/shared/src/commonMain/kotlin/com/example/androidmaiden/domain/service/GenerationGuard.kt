package com.example.androidmaiden.domain.service

/** Detect sustained, uninterrupted token-like garbage. Repeated lines and prose are legal. */
class GenerationGuard {
    private val tail = StringBuilder()
    private var code = false
    private var ticks = 0

    fun accept(chunk: String) {
        for (c in chunk) {
            ticks = if (c == '`') ticks + 1 else 0
            if (ticks == 3) {
                code = !code
                ticks = 0
            }
            if (code || !c.isLetterOrDigit()) {
                tail.clear()
                continue
            }
            tail.append(c)
            if (tail.length < 192) continue
            if (tail.length > 256) tail.deleteRange(0, 64)
            if (tail.length % 8 != 0) continue
            val end = tail.length
            if ((1..24).any { period ->
                    (end - 192 + period until end).all { tail[it] == tail[it - period] }
                }) throw GenerationLoop()
        }
    }
}

class GenerationLoop : IllegalStateException("Stopped a repeating response. Retry or change model settings.")

/** A match prompts a review. It never grants permission to send a file. */
fun reprocessIntent(prompt: String): AudioIntent? {
    val text = prompt.trim().lowercase()
    if (text.length > 500 || text.contains("don't") || text.contains("do not") || text.contains("不要")) return null
    val again = Regex("""\b(again|retry|redo|previous|original|last|re-?(?:transcribe|translate|process|analyze|read))\b|重新|再次|再试|上次|encore|à nouveau|précédent|снова|заново|повтор|ещё раз|مرة أخرى|من جديد|السابق""")
    if (!again.containsMatchIn(text)) return null
    return when {
        Regex("transcrib|transcri|расшифр|транскри|تفريغ|انسخ|转写|转录|听写").containsMatchIn(text) -> AudioIntent.TRANSCRIBE
        Regex("translat|tradui|traduction|перев|ترجم|翻译").containsMatchIn(text) -> AudioIntent.TRANSLATE
        Regex("recording|audio|file|image|photo|attachment|fichier|enregistrement|файл|аудио|фото|запис|صوت|ملف|تسجيل|录音|音频|图片|文件|附件").containsMatchIn(text) -> AudioIntent.ASK
        else -> null
    }
}
