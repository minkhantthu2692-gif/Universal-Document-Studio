package com.universaldocumentstudio.app.domain.editor

import java.text.Normalizer

enum class TextScript { MYANMAR, LATIN, COMMON, OTHER }

data class TextCluster(val start: Int, val end: Int)

data class ScriptRun(val start: Int, val end: Int, val script: TextScript)

/** UTF-16 text utilities owned by the editor, not delegated to platform BreakIterator rules. */
object MyanmarText {
    const val ZERO_WIDTH_SPACE: Char = '\u200B'
    const val ZERO_WIDTH_NON_JOINER: Char = '\u200C'
    const val ZERO_WIDTH_JOINER: Char = '\u200D'
    const val WORD_JOINER: Char = '\u2060'
    const val ZERO_WIDTH_NO_BREAK_SPACE: Char = '\uFEFF'
    const val MYANMAR_VIRAMA: Char = '\u1039'

    private const val MYANMAR_BLOCK_START = 0x1000
    private const val MYANMAR_BLOCK_END = 0x109F
    private const val MYANMAR_EXTENDED_A_START = 0xAA60
    private const val MYANMAR_EXTENDED_A_END = 0xAA7F
    private const val MYANMAR_EXTENDED_B_START = 0xA9E0
    private const val MYANMAR_EXTENDED_B_END = 0xA9FF

    fun isMyanmarCodePoint(codePoint: Int): Boolean =
        codePoint in MYANMAR_BLOCK_START..MYANMAR_BLOCK_END ||
            codePoint in MYANMAR_EXTENDED_A_START..MYANMAR_EXTENDED_A_END ||
            codePoint in MYANMAR_EXTENDED_B_START..MYANMAR_EXTENDED_B_END

    fun isLatinCodePoint(codePoint: Int): Boolean =
        codePoint in 'A'.code..'Z'.code ||
            codePoint in 'a'.code..'z'.code ||
            codePoint in 0x00C0..0x024F ||
            codePoint in 0x1E00..0x1EFF

    fun isZeroWidthCodePoint(codePoint: Int): Boolean =
        codePoint == ZERO_WIDTH_SPACE.code ||
            codePoint == ZERO_WIDTH_NON_JOINER.code ||
            codePoint == ZERO_WIDTH_JOINER.code ||
            codePoint == WORD_JOINER.code ||
            codePoint == ZERO_WIDTH_NO_BREAK_SPACE.code

    fun scriptOf(codePoint: Int): TextScript {
        if (isMyanmarCodePoint(codePoint)) return TextScript.MYANMAR
        if (isLatinCodePoint(codePoint)) return TextScript.LATIN
        val type = Character.getType(codePoint)
        val common = type == Character.CONTROL.toInt() ||
            type == Character.FORMAT.toInt() ||
            type in 12..14 ||
            type in 20..30
        return if (common) TextScript.COMMON else TextScript.OTHER
    }

    fun clusters(text: CharSequence): List<TextCluster> {
        if (text.isEmpty()) return emptyList()
        val result = ArrayList<TextCluster>()
        var clusterStart = 0
        var index = 0
        var joinNext = false
        while (index < text.length) {
            val codePoint = Character.codePointAt(text, index)
            val width = Character.charCount(codePoint)
            val startsNewCluster = index > clusterStart &&
                !joinNext &&
                !isExtend(codePoint) &&
                !(isRegionalIndicator(codePoint) && isSingleRegionalIndicator(text, clusterStart, index))
            if (startsNewCluster) {
                result += TextCluster(clusterStart, index)
                clusterStart = index
            }
            joinNext = codePoint == MYANMAR_VIRAMA.code ||
                codePoint == ZERO_WIDTH_JOINER.code
            index += width
        }
        result += TextCluster(clusterStart, text.length)
        return result
    }

    fun clusterCount(text: CharSequence): Int = clusters(text).size

    fun codePointCount(text: CharSequence): Int = Character.codePointCount(text, 0, text.length)

    fun zeroWidthCount(text: CharSequence): Int {
        var count = 0
        var index = 0
        while (index < text.length) {
            val codePoint = Character.codePointAt(text, index)
            if (isZeroWidthCodePoint(codePoint)) count++
            index += Character.charCount(codePoint)
        }
        return count
    }

    fun snapToClusterStart(text: CharSequence, offset: Int): Int {
        if (offset <= 0) return 0
        if (offset >= text.length) return text.length
        return clusters(text).firstOrNull { it.start < offset && offset < it.end }?.start ?: offset
    }

    fun snapToClusterEnd(text: CharSequence, offset: Int): Int {
        if (offset <= 0) return 0
        if (offset >= text.length) return text.length
        return clusters(text).firstOrNull { it.start < offset && offset < it.end }?.end ?: offset
    }

    fun snapSelection(text: CharSequence, start: Int, end: Int): TextCluster? {
        val lower = minOf(start, end).coerceIn(0, text.length)
        val upper = maxOf(start, end).coerceIn(0, text.length)
        if (lower == upper) return null
        return TextCluster(snapToClusterStart(text, lower), snapToClusterEnd(text, upper))
    }

    fun scriptRuns(text: CharSequence): List<ScriptRun> {
        if (text.isEmpty()) return emptyList()
        val runs = ArrayList<ScriptRun>()
        var runStart = 0
        var runScript = TextScript.COMMON
        var index = 0
        while (index < text.length) {
            val codePoint = Character.codePointAt(text, index)
            val script = scriptOf(codePoint)
            if (script != TextScript.COMMON) {
                if (runScript == TextScript.COMMON || script == runScript) {
                    runScript = script
                } else {
                    runs += ScriptRun(runStart, index, runScript)
                    runStart = index
                    runScript = script
                }
            }
            index += Character.charCount(codePoint)
        }
        runs += ScriptRun(runStart, text.length, runScript)
        return runs
    }

    fun normalizeNfc(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFC)

    private fun isExtend(codePoint: Int): Boolean {
        if (
            codePoint == ZERO_WIDTH_NON_JOINER.code ||
            codePoint == ZERO_WIDTH_JOINER.code ||
            codePoint == WORD_JOINER.code
        ) return true
        if (codePoint in 0xFE00..0xFE0F || codePoint in 0xE0100..0xE01EF) return true
        if (codePoint in 0x1F3FB..0x1F3FF) return true
        return when (Character.getType(codePoint)) {
            Character.NON_SPACING_MARK.toInt(),
            Character.COMBINING_SPACING_MARK.toInt(),
            Character.ENCLOSING_MARK.toInt(),
            -> true
            else -> false
        }
    }

    private fun isRegionalIndicator(codePoint: Int): Boolean =
        codePoint in 0x1F1E6..0x1F1FF

    private fun isSingleRegionalIndicator(text: CharSequence, start: Int, end: Int): Boolean =
        end - start == 2 && isRegionalIndicator(Character.codePointAt(text, start))
}
