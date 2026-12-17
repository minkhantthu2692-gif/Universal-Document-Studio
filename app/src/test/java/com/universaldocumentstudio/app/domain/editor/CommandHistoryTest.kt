package com.universaldocumentstudio.app.domain.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandHistoryTest {
    @Test
    fun `records changes ignores duplicates and bounds the undo stack`() {
        val history = CommandHistory("a", limit = 3)

        assertSameState("b", history.record("b"))
        assertSameState("b", history.record("b"))
        assertSameState("c", history.record("c"))
        assertSameState("d", history.record("d"))
        assertSameState("e", history.record("e"))
        assertEquals(3, history.undoDepth)
        assertEquals(0, history.redoDepth)
        assertTrue(history.canUndo)
        assertFalse(history.canRedo)

        assertEquals("d", history.undo())
        assertEquals("c", history.undo())
        assertEquals("b", history.undo())
        assertNull(history.undo())
        assertFalse(history.canUndo)
        assertTrue(history.canRedo)

        assertEquals("c", history.redo())
        assertEquals("d", history.redo())
        assertEquals("e", history.redo())
        assertNull(history.redo())
        assertFalse(history.canRedo)
    }

    @Test
    fun `new record after undo clears redo and never merges with older commands`() {
        val history = CommandHistory("", limit = 10)
        history.record("a", coalesceKey = "typing", timestampMillis = 100L)
        history.record("b", coalesceKey = "other", timestampMillis = 200L)
        assertEquals("a", history.undo())
        assertTrue(history.canRedo)

        history.record("x", coalesceKey = "typing", timestampMillis = 300L)
        assertFalse(history.canRedo)
        assertEquals("a", history.undo())
        assertEquals("", history.undo())
        assertNull(history.undo())

        assertEquals("a", history.redo())
        assertEquals("x", history.redo())
        assertNull(history.redo())
    }

    @Test
    fun `consecutive same-key commands merge within the window`() {
        val history = CommandHistory("")
        history.record("a", coalesceKey = "typing", timestampMillis = 100L)
        history.record("ab", coalesceKey = "typing", timestampMillis = 150L)
        history.record("abc", coalesceKey = "typing", timestampMillis = 200L)

        assertEquals(1, history.undoDepth)
        assertEquals("abc", history.current)
        assertEquals("", history.undo())
        assertEquals("abc", history.redo())
    }

    @Test
    fun `coalescing requires the same non-null key and stays inside the window`() {
        val history = CommandHistory("", coalesceWindowMillis = 750L)
        history.record("a", coalesceKey = "t", timestampMillis = 100L)
        history.record("ab", coalesceKey = "u", timestampMillis = 120L)
        assertEquals(2, history.undoDepth)

        history.record("abc", coalesceKey = "u", timestampMillis = 871L)
        assertEquals(3, history.undoDepth)

        history.record("abcd", coalesceKey = null, timestampMillis = 872L)
        history.record("abcde", coalesceKey = null, timestampMillis = 873L)
        assertEquals(5, history.undoDepth)

        assertEquals("abcd", history.undo())
        assertEquals("abc", history.undo())
        assertEquals("ab", history.undo())
        assertEquals("a", history.undo())
        assertEquals("", history.undo())
        assertNull(history.undo())
    }

    @Test
    fun `coalesce window boundary is inclusive and zero window merges equal timestamps only`() {
        val inclusive = CommandHistory("", coalesceWindowMillis = 750L)
        inclusive.record("a", coalesceKey = "k", timestampMillis = 1000L)
        inclusive.record("ab", coalesceKey = "k", timestampMillis = 1750L)
        assertEquals(1, inclusive.undoDepth)
        assertEquals("", inclusive.undo())

        val zero = CommandHistory("", coalesceWindowMillis = 0L)
        zero.record("a", coalesceKey = "k", timestampMillis = 5L)
        zero.record("ab", coalesceKey = "k", timestampMillis = 5L)
        assertEquals(1, zero.undoDepth)
        zero.record("abc", coalesceKey = "k", timestampMillis = 6L)
        assertEquals(2, zero.undoDepth)
    }

    @Test
    fun `a backwards timestamp does not merge`() {
        val history = CommandHistory("")
        history.record("a", coalesceKey = "k", timestampMillis = 100L)
        history.record("ab", coalesceKey = "k", timestampMillis = 50L)
        assertEquals(2, history.undoDepth)
    }

    @Test
    fun `reset clears undo redo and coalescing state`() {
        val history = CommandHistory("a")
        history.record("b", coalesceKey = "k", timestampMillis = 10L)
        assertEquals("a", history.undo())
        assertTrue(history.canRedo)

        assertEquals("fresh", history.reset("fresh"))
        assertFalse(history.canUndo)
        assertFalse(history.canRedo)
        assertEquals(0, history.undoDepth)
        assertEquals(0, history.redoDepth)
        history.record("next", coalesceKey = "k", timestampMillis = 20L)
        assertEquals(1, history.undoDepth)
        assertEquals("fresh", history.undo())
    }

    @Test
    fun `editor history wrappers use the shared coalescing engine`() {
        val history = EditorHistory(RichTextDocument.of("a"))
        assertEquals(RichTextDocument.of("ab"), history.record(RichTextDocument.of("ab"), "typing", 10L))
        assertEquals(RichTextDocument.of("abc"), history.record(RichTextDocument.of("abc"), "typing", 20L))
        assertEquals(1, history.undoDepth)
        assertEquals(RichTextDocument.of("a"), history.undo())
        assertTrue(history.canRedo)
        assertEquals(1, history.redoDepth)
        assertEquals(RichTextDocument.of("abc"), history.redo())
    }

    @Test
    fun `different coalesce keys are tracked separately`() {
        val history = CommandHistory("")
        history.record("a", coalesceKey = "title", timestampMillis = 0L)
        history.record("ab", coalesceKey = "category", timestampMillis = 10L)
        history.record("abc", coalesceKey = "title", timestampMillis = 20L)
        assertEquals(3, history.undoDepth)
    }

    private fun assertSameState(expected: String, actual: String) {
        assertEquals(expected, actual)
    }
}
