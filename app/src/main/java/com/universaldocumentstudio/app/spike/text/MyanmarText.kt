package com.universaldocumentstudio.app.spike.text

import java.text.Normalizer

/**
 * Spike-only text utilities for Myanmar and mixed-script editing (P0.9).
 *
 * Compose text APIs address text by UTF-16 code-unit offsets. Myanmar combining signs, medials and
 * the virama are separate code units, so an offset can sit inside one visually indivisible cluster.
 * These helpers classify and snap offsets to cluster boundaries before programmatic edits so the
 * spike can measure where Compose editing and IME behaviour need protection.
 */
object MyanmarText {

    const val ZERO_WIDTH_SPACE: Char = '\u200B'
    const val ZERO_WIDTH_NON_JOINER: Char = '\u200C'
    const val ZERO_WIDTH_JOINER: Char = '\u200D'
    const val WORD_JOINER: Char = '\u2060'
    const val ZERO_WIDTH_NO_BREAK_SPACE: Char = '\uFEFF'

    /** U+1039 MYANMAR SIGN VIRAMA: stacks the following consonant into the same cluster. */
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
        codePoint == ZERO_WIDTH_SPACE.code.toInt() ||
            codePoint == ZERO_WIDTH_NON_JOINER.code.toInt() ||
            codePoint == ZERO_WIDTH_JOINER.code.toInt() ||
            codePoint == WORD_JOINER.code.toInt() ||
            codePoint == ZERO_WIDTH_NO_BREAK_SPACE.code.toInt()

    /** Script of a single code point. Marks, whitespace, punctuation and symbols are [TextScript.COMMON]. */
    fun scriptOf(codePoint: Int): TextScript {
        if (isMyanmarCodePoint(codePoint)) return TextScript.MYANMAR
        if (isLatinCodePoint(codePoint)) return TextScript.LATIN
        val type = Character.getType(codePoint)
        val common = type == Character.CONTROL.toInt() ||
            type == Character.FORMAT.toInt() ||
            type in 12..14 || // space, line and paragraph separators
            type in 20..30 // dash, bracket, connector, quote, other punctuation and symbol categories
        return if (common) TextScript.COMMON else TextScript.OTHER
    }

    /**
     * Splits [text] into extended grapheme clusters, approximated with the rules that matter for
     * Myanmar: combining signs stay with their base, U+1039 joins the stacked consonant, ZWJ joins
     * the next code point, ZWNJ attaches but does not join across, ZWSP is its own cluster, and
     * regional-indicator pairs and emoji modifiers stay together.
     */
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
            joinNext = codePoint == MYANMAR_VIRAMA.code.toInt() ||
                codePoint == ZERO_WIDTH_JOINER.code.toInt()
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

    /** Cluster start at or before [offset]; offsets already on a boundary are returned unchanged. */
    fun snapToClusterStart(text: CharSequence, offset: Int): Int {
        if (offset <= 0) return 0
        if (offset >= text.length) return text.length
        val cluster = clusters(text).firstOrNull { it.start < offset && offset < it.end }
        return cluster?.start ?: offset
    }

    /** Cluster end at or after [offset]; offsets already on a boundary are returned unchanged. */
    fun snapToClusterEnd(text: CharSequence, offset: Int): Int {
        if (offset <= 0) return 0
        if (offset >= text.length) return text.length
        val cluster = clusters(text).firstOrNull { it.start < offset && offset < it.end }
        return cluster?.end ?: offset
    }

    /** Widens [start]..[end] to whole clusters, or returns null for an empty selection. */
    fun snapSelection(text: CharSequence, start: Int, end: Int): TextCluster? {
        val lower = minOf(start, end).coerceIn(0, text.length)
        val upper = maxOf(start, end).coerceIn(0, text.length)
        if (lower == upper) return null
        return TextCluster(snapToClusterStart(text, lower), snapToClusterEnd(text, upper))
    }

    /** Contiguous script runs; common code points continue the preceding run. */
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

    /**
     * NFC normalization. Myanmar is not entirely normalization-stable: U+1026 has a canonical
     * decomposition of U+1025 U+102E, so normalizing changes offsets. Callers must normalize before
     * storing spans, not after.
     */
    fun normalizeNfc(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFC)

    fun normalizeNfd(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)

    private fun isExtend(codePoint: Int): Boolean {
        if (
            codePoint == ZERO_WIDTH_NON_JOINER.code.toInt() ||
            codePoint == ZERO_WIDTH_JOINER.code.toInt() ||
            codePoint == WORD_JOINER.code.toInt()
        ) {
            return true
        }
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

    private fun isRegionalIndicator(codePoint: Int): Boolean = codePoint in 0x1F1E6..0x1F1FF

    private fun isSingleRegionalIndicator(text: CharSequence, start: Int, end: Int): Boolean =
        end - start == 2 && isRegionalIndicator(Character.codePointAt(text, start))
}
