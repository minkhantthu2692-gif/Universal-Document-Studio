package com.universaldocumentstudio.app.data.export

/** Base-14 Helvetica variants available without embedding a font file. */
internal enum class PdfFont(
    val resourceName: String,
    val baseFont: String,
    val bold: Boolean,
    val italic: Boolean,
) {
    REGULAR("F1", "Helvetica", false, false),
    BOLD("F2", "Helvetica-Bold", true, false),
    ITALIC("F3", "Helvetica-Oblique", false, true),
    BOLD_ITALIC("F4", "Helvetica-BoldOblique", true, true),
    ;

    companion object {
        fun of(bold: Boolean, italic: Boolean): PdfFont = when {
            bold && italic -> BOLD_ITALIC
            bold -> BOLD
            italic -> ITALIC
            else -> REGULAR
        }
    }
}

/** WinAnsi/CP1252 text encoding and Helvetica width metrics used for deterministic layout. */
internal object PdfText {
    data class Encoded(val text: String, val unsupportedCharacters: Int)

    private val cp1252 = mapOf(
        0x20AC to 0x80,
        0x201A to 0x82,
        0x0192 to 0x83,
        0x201E to 0x84,
        0x2026 to 0x85,
        0x2020 to 0x86,
        0x2021 to 0x87,
        0x02C6 to 0x88,
        0x2030 to 0x89,
        0x0160 to 0x8A,
        0x2039 to 0x8B,
        0x0152 to 0x8C,
        0x017D to 0x8E,
        0x2018 to 0x91,
        0x2019 to 0x92,
        0x201C to 0x93,
        0x201D to 0x94,
        0x2022 to 0x95,
        0x2013 to 0x96,
        0x2014 to 0x97,
        0x02DC to 0x98,
        0x2122 to 0x99,
        0x0161 to 0x9A,
        0x203A to 0x9B,
        0x0153 to 0x9C,
        0x017E to 0x9E,
        0x0178 to 0x9F,
    )

    // Standard Helvetica AFM advance widths for codes 32..126 (1/1000 em).
    private val regularWidths = intArrayOf(
        278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278,
        556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 278, 278, 584, 584, 584, 556,
        1015, 667, 667, 722, 722, 667, 611, 778, 722, 278, 500, 667, 556, 833, 722, 778,
        667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 278, 278, 278, 469, 556,
        333, 556, 556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833, 556, 556,
        556, 556, 333, 500, 278, 556, 500, 722, 500, 500, 500, 334, 260, 334, 584,
    )

    // Standard Helvetica-Bold AFM advance widths for codes 32..126 (1/1000 em).
    private val boldWidths = intArrayOf(
        278, 333, 474, 556, 556, 889, 722, 238, 333, 333, 389, 584, 278, 333, 278, 278,
        556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 333, 333, 584, 584, 584, 611,
        975, 722, 722, 722, 722, 667, 611, 778, 722, 278, 556, 722, 611, 833, 722, 778,
        667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 333, 278, 333, 584, 556,
        333, 556, 611, 556, 611, 556, 333, 611, 611, 278, 278, 556, 278, 889, 611, 611,
        611, 611, 389, 556, 333, 611, 556, 778, 556, 556, 500, 389, 280, 389, 584,
    )

    /**
     * Encodes text to WinAnsi byte characters (kept as chars 0..255 in the PDF content string).
     * Unsupported code points become `?` and are counted so the exporter can report the loss.
     */
    fun encode(input: String): Encoded {
        val out = StringBuilder(input.length)
        var unsupported = 0
        var index = 0
        while (index < input.length) {
            val codePoint = input.codePointAt(index)
            index += Character.charCount(codePoint)
            when {
                codePoint == '\t'.code -> out.append(' ')
                codePoint == '\n'.code -> out.append('\n')
                codePoint == '\r'.code -> {
                    if (index >= input.length || input[index] != '\n') out.append('\n')
                }
                codePoint in 0x20..0x7E -> out.append(codePoint.toChar())
                codePoint in 0xA0..0xFF -> out.append(codePoint.toChar())
                cp1252.containsKey(codePoint) -> out.append(cp1252.getValue(codePoint).toChar())
                else -> {
                    out.append('?')
                    unsupported += 1
                }
            }
        }
        return Encoded(out.toString(), unsupported)
    }

    /** Escapes a WinAnsi string for a PDF literal string. */
    fun escape(encoded: String): String {
        val out = StringBuilder(encoded.length + 8)
        encoded.forEach { char ->
            when (char) {
                '\\' -> out.append("\\\\")
                '(' -> out.append("\\(")
                ')' -> out.append("\\)")
                '\r' -> out.append("\\r")
                '\n' -> out.append("\\n")
                else -> out.append(char)
            }
        }
        return out.toString()
    }

    /** Advance width in points of one already-encoded code. */
    fun charWidthPt(code: Int, font: PdfFont, fontSizePt: Double): Double {
        val widths = if (font.bold) boldWidths else regularWidths
        val units = when {
            code in 32..126 -> widths[code - 32]
            code == 0xA0 -> 278
            else -> if (font.bold) 611 else 556
        }
        return units / 1000.0 * fontSizePt
    }

    fun widthPt(encoded: String, font: PdfFont, fontSizePt: Double): Double {
        var total = 0.0
        encoded.forEach { char -> total += charWidthPt(char.code, font, fontSizePt) }
        return total
    }

    /**
     * Wraps encoded text to [maxWidth] points, preserving explicit newlines. Whitespace runs are
     * collapsed to single spaces and words wider than the line break by character. Empty lines are
     * kept so paragraph spacing stays visible.
     */
    fun wrap(encoded: String, font: PdfFont, fontSizePt: Double, maxWidth: Double): List<String> {
        if (maxWidth <= 0.0) return listOf("")
        val lines = mutableListOf<String>()
        encoded.split('\n').forEach { rawLine ->
            val words = rawLine.split(' ').filter { it.isNotEmpty() }
            if (words.isEmpty()) {
                lines += ""
                return@forEach
            }
            var current = ""
            words.forEach { word ->
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (widthPt(candidate, font, fontSizePt) <= maxWidth) {
                    current = candidate
                } else {
                    if (current.isNotEmpty()) {
                        lines += current
                        current = ""
                    }
                    var remaining = word
                    while (widthPt(remaining, font, fontSizePt) > maxWidth) {
                        var cut = remaining.length - 1
                        while (cut > 1 && widthPt(remaining.substring(0, cut), font, fontSizePt) > maxWidth) {
                            cut -= 1
                        }
                        lines += remaining.substring(0, cut)
                        remaining = remaining.substring(cut)
                    }
                    current = remaining
                }
            }
            lines += current
        }
        return lines
    }

    /** Truncates one encoded line to fit [maxWidth], appending `..` when shortened. */
    fun fitSingleLine(encoded: String, font: PdfFont, fontSizePt: Double, maxWidth: Double): String {
        if (widthPt(encoded, font, fontSizePt) <= maxWidth) return encoded
        var cut = encoded.length
        while (cut > 0 && widthPt(encoded.substring(0, cut) + "..", font, fontSizePt) > maxWidth) {
            cut -= 1
        }
        return if (cut == 0) "" else encoded.substring(0, cut) + ".."
    }
}
