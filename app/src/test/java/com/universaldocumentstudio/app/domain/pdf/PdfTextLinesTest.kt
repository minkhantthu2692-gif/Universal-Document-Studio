package com.universaldocumentstudio.app.domain.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfTextLinesTest {
    @Test
    fun `empty input yields no lines`() {
        assertTrue(PdfTextLines.split("").isEmpty())
    }

    @Test
    fun `splits LF terminated text preserving offsets`() {
        val lines = PdfTextLines.split("alpha\nbeta\ngamma")

        assertEquals(listOf("alpha", "beta", "gamma"), lines.map { it.text })
        assertEquals(0, lines[0].startIndex)
        assertEquals(5, lines[0].endIndexExclusive)
        assertEquals(6, lines[1].startIndex)
        assertEquals(10, lines[1].endIndexExclusive)
        assertEquals(11, lines[2].startIndex)
        assertEquals(16, lines[2].endIndexExclusive)
    }

    @Test
    fun `handles CRLF as a single break`() {
        val raw = "one\r\ntwo"
        val lines = PdfTextLines.split(raw)

        assertEquals(listOf("one", "two"), lines.map { it.text })
        assertEquals(0, lines[0].startIndex)
        assertEquals(3, lines[0].endIndexExclusive)
        assertEquals(5, lines[1].startIndex)
        assertEquals(raw.substring(lines[1].startIndex, lines[1].endIndexExclusive), lines[1].text)
    }

    @Test
    fun `handles a lone CR as a break`() {
        val lines = PdfTextLines.split("one\rtwo")

        assertEquals(listOf("one", "two"), lines.map { it.text })
        assertEquals(4, lines[1].startIndex)
    }

    @Test
    fun `skips blank lines but keeps later offsets correct`() {
        val raw = "first\n\n   \nsecond"
        val lines = PdfTextLines.split(raw)

        assertEquals(listOf("first", "second"), lines.map { it.text })
        assertEquals(raw.indexOf("second"), lines[1].startIndex)
    }

    @Test
    fun `does not create a phantom line for a trailing break`() {
        val lines = PdfTextLines.split("only\n")

        assertEquals(listOf("only"), lines.map { it.text })
    }

    @Test
    fun `caps the number of returned lines`() {
        val lines = PdfTextLines.split("a\nb\nc\nd", maxLines = 2)

        assertEquals(listOf("a", "b"), lines.map { it.text })
    }

    @Test
    fun `reports when non-blank lines exceed the cap`() {
        val result = PdfTextLines.splitBounded("a\nb\n\nc", maxLines = 2)

        assertEquals(listOf("a", "b"), result.lines.map { it.text })
        assertTrue(result.truncated)
    }

    @Test
    fun `does not report truncation when remaining lines are blank`() {
        val result = PdfTextLines.splitBounded("a\nb\n\n ", maxLines = 2)

        assertEquals(listOf("a", "b"), result.lines.map { it.text })
        assertFalse(result.truncated)
    }

    @Test
    fun `offsets map back to the original substring`() {
        val raw = "line one\r\nline two\r\nline three"
        PdfTextLines.split(raw).forEach { line ->
            assertEquals(line.text, raw.substring(line.startIndex, line.endIndexExclusive))
        }
    }
}
