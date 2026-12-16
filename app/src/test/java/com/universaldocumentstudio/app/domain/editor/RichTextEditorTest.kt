package com.universaldocumentstudio.app.domain.editor

import com.universaldocumentstudio.app.domain.ir.TextPayload
import com.universaldocumentstudio.app.domain.ir.TextRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RichTextEditorTest {
    private val bold = InlineStyle(bold = true)
    private val italic = InlineStyle(italic = true)

    @Test
    fun `Myanmar selection snaps around whole cluster`() {
        val text = "\u1019\u103C\u1014\u103A\u1019\u102C"
        val cluster = requireNotNull(MyanmarText.snapSelection(text, 1, 3))
        val document = RichTextDocument.of(text).toggle(cluster, StyleProperty.BOLD)

        assertEquals(listOf(StyleSpan(0, 4, bold)), document.spans)
    }

    @Test
    fun `toggle removes bold from complete styled selection`() {
        val document = RichTextDocument.of("abcd", listOf(StyleSpan(1, 3, bold)))
            .toggle(TextCluster(1, 3), StyleProperty.BOLD)

        assertTrue(document.spans.isEmpty())
    }

    @Test
    fun `toggle preserves italic when bold changes`() {
        val document = RichTextDocument.of(
            "abcd",
            listOf(StyleSpan(1, 3, italic)),
        ).toggle(TextCluster(1, 3), StyleProperty.BOLD)

        assertEquals(
            listOf(StyleSpan(1, 3, InlineStyle(bold = true, italic = true))),
            document.spans,
        )
    }

    @Test
    fun `replace text remaps spans after an insertion`() {
        val document = RichTextDocument.of("abcdef", listOf(StyleSpan(0, 2, bold)))
            .replaceText("Xabcdef")

        assertEquals("Xabcdef", document.text)
        assertEquals(listOf(StyleSpan(1, 3, bold)), document.spans)
    }

    @Test
    fun `history supports undo redo and bounded reset`() {
        val history = EditorHistory(RichTextDocument.of("a"), limit = 2)
        history.record(RichTextDocument.of("ab"))
        history.record(RichTextDocument.of("abc"))

        assertEquals("ab", history.undo()?.text)
        assertEquals("a", history.undo()?.text)
        assertNull(history.undo())
        assertEquals("ab", history.redo()?.text)
    }

    @Test
    fun `history no-op and reset`() {
        val history = EditorHistory(RichTextDocument.of("a"))
        assertFalse(history.canUndo)
        history.reset(RichTextDocument.of("sample"))

        assertFalse(history.canUndo)
        assertFalse(history.canRedo)
        assertEquals("sample", history.current.text)
    }

    @Test
    fun `IR text payload round trips plain text and bold italic runs`() {
        val payload = TextPayload(
            role = TextRole.BODY,
            plainText = "abc",
            runs = listOf(
                com.universaldocumentstudio.app.domain.ir.TextRun(
                    text = "a",
                    style = com.universaldocumentstudio.app.domain.ir.InlineStyle(bold = true),
                ),
                com.universaldocumentstudio.app.domain.ir.TextRun(
                    text = "bc",
                    style = com.universaldocumentstudio.app.domain.ir.InlineStyle(italic = true),
                ),
            ),
        )
        val document = DocumentIrTextEditor.fromTextPayload(payload)
        val mapped = DocumentIrTextEditor.toTextPayload(document, payload)

        assertEquals("abc", mapped.plainText)
        assertEquals("a", mapped.runs[0].text)
        assertEquals(true, mapped.runs[0].style?.bold)
        assertEquals("bc", mapped.runs[1].text)
        assertEquals(true, mapped.runs[1].style?.italic)
    }

    @Test
    fun `IR payload uses plain text when run text is absent`() {
        val payload = TextPayload(role = TextRole.BODY, plainText = "မောင်")
        val document = DocumentIrTextEditor.fromTextPayload(payload)

        assertEquals("မောင်", document.text)
        assertTrue(document.spans.isEmpty())
    }

    @Test
    fun `IR payload edit preserves raw text and role`() {
        val payload = TextPayload(
            role = TextRole.HEADING,
            plainText = "Old",
            rawText = "Old raw",
        )
        val edited = DocumentIrTextEditor.toTextPayload(
            RichTextDocument.of("New"),
            payload,
        )

        assertEquals(TextRole.HEADING, edited.role)
        assertEquals("Old raw", edited.rawText)
        assertEquals("New", edited.plainText)
    }
}
