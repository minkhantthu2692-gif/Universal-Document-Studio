package com.universaldocumentstudio.app.spike.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RichTextDocumentTest {

    private val bold = InlineStyle(bold = true)
    private val italic = InlineStyle(italic = true)

    private fun doc(text: String, vararg spans: StyleSpan) = RichTextDocument.of(text, spans.toList())

    @Test
    fun `of merges adjacent spans with equal style and drops unstyled spans`() {
        val document = doc(
            "abcd",
            StyleSpan(0, 2, bold),
            StyleSpan(2, 4, bold),
            StyleSpan(0, 1, InlineStyle.NONE),
        )

        assertEquals(listOf(StyleSpan(0, 4, bold)), document.spans)
    }

    @Test
    fun `of clamps spans that exceed the text`() {
        val document = doc("ab", StyleSpan(0, 9, bold))

        assertEquals(listOf(StyleSpan(0, 2, bold)), document.spans)
        assertEquals(bold, document.styleAt(1))
        assertEquals(InlineStyle.NONE, document.styleAt(2))
    }

    @Test
    fun `toggle applies a property to an unstyled selection`() {
        val document = doc("abcd").toggle(TextCluster(1, 3), StyleProperty.BOLD)

        assertEquals(listOf(StyleSpan(1, 3, bold)), document.spans)
        assertFalse(document.styleAt(0).bold)
        assertTrue(document.styleAt(1).bold)
        assertTrue(document.styleAt(2).bold)
        assertFalse(document.styleAt(3).bold)
    }

    @Test
    fun `toggle removes a property when the whole selection has it`() {
        val document = doc("abcd", StyleSpan(1, 3, bold))
            .toggle(TextCluster(1, 3), StyleProperty.BOLD)

        assertTrue(document.spans.isEmpty())
    }

    @Test
    fun `toggle sets a property on a mixed selection`() {
        val document = doc("abcd", StyleSpan(0, 1, bold))
            .toggle(TextCluster(0, 3), StyleProperty.BOLD)

        assertEquals(listOf(StyleSpan(0, 3, bold)), document.spans)
    }

    @Test
    fun `toggle splits an existing span around the selection`() {
        val document = doc("abcd", StyleSpan(0, 4, bold))
            .toggle(TextCluster(1, 3), StyleProperty.BOLD)

        assertEquals(listOf(StyleSpan(0, 1, bold), StyleSpan(3, 4, bold)), document.spans)
    }

    @Test
    fun `toggle preserves the other property`() {
        val document = doc("abcd", StyleSpan(1, 3, italic))
            .toggle(TextCluster(1, 3), StyleProperty.BOLD)

        assertEquals(listOf(StyleSpan(1, 3, InlineStyle(bold = true, italic = true))), document.spans)
        assertEquals(InlineStyle(bold = true, italic = true), document.styleAt(1))
    }

    @Test
    fun `toggle ignores selections outside the text`() {
        val document = doc("abcd", StyleSpan(0, 2, bold))

        assertEquals(document, document.toggle(TextCluster(8, 12), StyleProperty.BOLD))
    }

    @Test
    fun `replaceText keeps spans before and after the changed region`() {
        val document = doc(
            "abcdef",
            StyleSpan(0, 2, bold),
            StyleSpan(4, 6, italic),
        ).replaceText("abZZef")

        assertEquals("abZZef", document.text)
        assertEquals(listOf(StyleSpan(0, 2, bold), StyleSpan(4, 6, italic)), document.spans)
    }

    @Test
    fun `replaceText drops a span that overlaps the changed region`() {
        val document = doc("abcdef", StyleSpan(2, 4, bold)).replaceText("abZZef")

        assertTrue(document.spans.isEmpty())
    }

    @Test
    fun `replaceText shifts spans after an insertion at the start`() {
        val document = doc("abcdef", StyleSpan(0, 2, bold)).replaceText("Xabcdef")

        assertEquals(listOf(StyleSpan(1, 3, bold)), document.spans)
    }

    @Test
    fun `replaceText leaves text appended after styled text unstyled`() {
        val document = doc("abc", StyleSpan(0, 3, bold)).replaceText("abcd")

        assertEquals(listOf(StyleSpan(0, 3, bold)), document.spans)
        assertEquals(InlineStyle.NONE, document.styleAt(3))
    }

    @Test
    fun `replaceText with identical text returns the same value`() {
        val document = doc("abc", StyleSpan(0, 1, bold))

        assertEquals(document, document.replaceText("abc"))
    }

    @Test
    fun `cluster selection prevents a style split inside a myanmar cluster`() {
        val text = "\u1019\u103C\u1014\u103A\u1019\u102C"
        val selection = requireNotNull(MyanmarText.snapSelection(text, 1, 3))

        val document = doc(text).toggle(selection, StyleProperty.BOLD)

        assertEquals(listOf(StyleSpan(0, 4, bold)), document.spans)
    }

    @Test
    fun `history records changes and replays undo and redo`() {
        val history = EditorHistory(doc("a"))

        history.record(doc("ab"))
        history.record(doc("abc"))

        assertTrue(history.canUndo)
        assertFalse(history.canRedo)
        assertEquals("abc", history.current.text)

        assertEquals("ab", history.undo()?.text)
        assertEquals("a", history.undo()?.text)
        assertNull(history.undo())
        assertTrue(history.canRedo)

        assertEquals("ab", history.redo()?.text)
        assertEquals("abc", history.redo()?.text)
        assertNull(history.redo())
    }

    @Test
    fun `history ignores no-op records`() {
        val history = EditorHistory(doc("a"))

        history.record(doc("a"))

        assertFalse(history.canUndo)
    }

    @Test
    fun `history enforces its bound`() {
        val history = EditorHistory(doc("a"), limit = 2)

        history.record(doc("ab"))
        history.record(doc("abc"))
        history.record(doc("abcd"))

        assertEquals("abc", history.undo()?.text)
        assertEquals("ab", history.undo()?.text)
        assertNull(history.undo())
    }

    @Test
    fun `new records clear the redo stack`() {
        val history = EditorHistory(doc("a"))
        history.record(doc("ab"))
        history.undo()

        history.record(doc("ac"))

        assertFalse(history.canRedo)
        assertEquals("ac", history.current.text)
    }

    @Test
    fun `reset replaces the value and clears history`() {
        val history = EditorHistory(doc("a"))
        history.record(doc("ab"))

        val reset = history.reset(doc("sample"))

        assertEquals("sample", reset.text)
        assertFalse(history.canUndo)
        assertFalse(history.canRedo)
    }
}
