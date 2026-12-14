package com.universaldocumentstudio.app.domain.pdf

/**
 * Pure splitting of a platform page text stream into line ranges.
 *
 * The platform text stream positions every character, including the CR/LF separators, so selection
 * boundaries must use indices into the original string. This helper returns the half-open range of
 * each non-blank line excluding its line break while preserving the original character offsets, which
 * keeps platform selection calls correct for CRLF, LF and lone CR streams.
 *
 * At most [maxLines] lines are returned; line-level geometry is therefore bounded per page.
 */
object PdfTextLines {
    data class Line(
        val startIndex: Int,
        val endIndexExclusive: Int,
        val text: String,
    ) {
        init {
            require(startIndex >= 0) { "startIndex must not be negative" }
            require(endIndexExclusive >= startIndex) { "endIndexExclusive must be >= startIndex" }
            require(text.isNotEmpty()) { "text must not be empty" }
        }
    }

    data class SplitResult(
        val lines: List<Line>,
        val truncated: Boolean,
    )

    fun split(raw: String, maxLines: Int = Int.MAX_VALUE): List<Line> =
        splitBounded(raw, maxLines).lines

    fun splitBounded(raw: String, maxLines: Int): SplitResult {
        require(maxLines >= 1) { "maxLines must be at least 1" }
        if (raw.isEmpty()) return SplitResult(emptyList(), truncated = false)

        val lines = ArrayList<Line>()
        var lineStart = 0
        var index = 0
        while (index <= raw.length) {
            val atEnd = index == raw.length
            val isBreak = atEnd || raw[index] == '\n' || raw[index] == '\r'
            if (isBreak) {
                val lineEnd = index
                if (!atEnd && raw[index] == '\r' &&
                    index + 1 < raw.length && raw[index + 1] == '\n'
                ) {
                    // Consume the LF of a CRLF pair so it is not treated as a second break.
                    index += 1
                }
                if (lineEnd > lineStart) {
                    val text = raw.substring(lineStart, lineEnd)
                    if (text.isNotBlank()) {
                        if (lines.size == maxLines) {
                            return SplitResult(lines, truncated = true)
                        }
                        lines += Line(lineStart, lineEnd, text)
                    }
                }
                lineStart = index + 1
            }
            index += 1
        }
        return SplitResult(lines, truncated = false)
    }
}
