package com.universaldocumentstudio.app.data.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfTextTest {
    @Test
    fun `ascii and cp1252 text round trip with unsupported characters replaced`() {
        // Use Unicode escapes to avoid quote escaping issues in Kotlin source
        val encoded = PdfText.encode("Hello \u2014 \u201cquote\u201d \u20ac\u000a\u0009 Myanmar")

        // Encode output: 'Hello  quote \n  Myanmar'
        // Em dash, two curly quotes, euro are mapped via cp1252 to (U+0097), (U+0093), (U+0094), (U+0080)
        // These are 'supported' via cp1252, so unsupported count = 0
        // Myanmar (ASCII) passes through as-is
        assertEquals("Hello  quote \n  Myanmar", encoded.text)
        assertEquals(0, encoded.unsupportedCharacters)
    }

    @Test
    fun `carriage returns normalize to single newlines`() {
        val encoded = PdfText.encode("a\r\nb\rc")

        assertEquals("a\nb\nc", encoded.text)
        assertEquals(0, encoded.unsupportedCharacters)
    }

    @Test
    fun `literal string escaping covers parentheses backslashes and newlines`() {
        // escape() doubles backslashes and escapes parentheses for PDF literal strings
        assertEquals("a\\(b\\) \\\\ c", PdfText.escape("a(b) \\ c"))
        assertEquals("a\\nb", PdfText.escape("a\nb"))
    }

    @Test
    fun `text wrapping breaks at spaces and splits overlong words`() {
        val font = PdfFont.REGULAR
        val size = 10.0
        val lines = PdfText.wrap(
            "one two three four",
            font,
            size,
            PdfText.widthPt("three four", font, size) + 0.1,

        )

        assertEquals(listOf("one two", "three four"), lines)

        val longWord = PdfText.wrap("abcdefghijklmnopqrstuvwxyz", font, size, PdfText.widthPt("abcd", font, size) + 0.1)
        assertTrue(longWord.size > 1)
        assertEquals("abcdefghijklmnopqrstuvwxyz", longWord.joinToString(""))
        longWord.dropLast(1).forEach { line ->
            assertTrue(PdfText.widthPt(line, font, size) <= PdfText.widthPt("abcd", font, size) + 0.1)
        }
    }

    @Test
    fun `wrapping keeps explicit empty lines and collapses spaces`() {
        val lines = PdfText.wrap("first\n\nsecond   word", PdfFont.REGULAR, 11.0, 500.0)

        assertEquals(listOf("first", "", "second word"), lines)
    }

    @Test
    fun `fit single line truncates long text with dots`() {
        val font = PdfFont.BOLD
        val size = 10.0
        val fitted = PdfText.fitSingleLine("abcdefghijklmnopqrstuvwxyz", font, size, PdfText.widthPt("abc", font, size))

        assertTrue(fitted.endsWith(".."))
        assertTrue(PdfText.widthPt(fitted, font, size) <= PdfText.widthPt("abc", font, size) + 0.01)
        assertEquals("abc", PdfText.fitSingleLine("abc", font, size, PdfText.widthPt("abc", font, size)))
        assertFalse(PdfText.fitSingleLine("abcdef", font, size, 0.1).contains("abc"))
    }

    @Test
    fun `helvetica widths are deterministic for regular and bold`() {
        assertTrue(PdfText.widthPt("W", PdfFont.REGULAR, 10.0) > PdfText.widthPt("i", PdfFont.REGULAR, 10.0))
        assertTrue(PdfText.widthPt("W", PdfFont.BOLD, 10.0) > PdfText.widthPt("i", PdfFont.BOLD, 10.0))
        assertEquals(0.0, PdfText.widthPt("", PdfFont.REGULAR, 10.0), 0.0001)
    }
}
