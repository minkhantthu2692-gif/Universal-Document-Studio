package com.universaldocumentstudio.app.domain.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageVirtualizerTest {
    private val heights = listOf(100, 200, 150)

    @Test
    fun `computes tops total height and the first visible page`() {
        val window = PageVirtualizer.compute(heights, gapPx = 10, viewportHeightPx = 100, scrollOffsetPx = 0, prefetchCount = 1)

        assertEquals(listOf(0L, 110L, 320L), window.pageTopsPx)
        assertEquals(470L, window.totalHeightPx)
        assertEquals(0, window.firstVisible)
        assertEquals(0, window.lastVisible)
        assertEquals(0, window.firstPrefetch)
        assertEquals(1, window.lastPrefetch)
    }

    @Test
    fun `scrolls into the middle page`() {
        val window = PageVirtualizer.compute(heights, gapPx = 10, viewportHeightPx = 100, scrollOffsetPx = 105, prefetchCount = 0)

        assertEquals(1, window.firstVisible)
        assertEquals(1, window.lastVisible)
        assertTrue(window.isVisible(1))
        assertFalse(window.isVisible(0))
    }

    @Test
    fun `clamps an oversized scroll offset to the last page`() {
        val window = PageVirtualizer.compute(heights, gapPx = 10, viewportHeightPx = 100, scrollOffsetPx = 1_000_000, prefetchCount = 0)

        assertEquals(2, window.firstVisible)
        assertEquals(2, window.lastVisible)
    }

    @Test
    fun `clamps a negative scroll offset to the first page`() {
        val window = PageVirtualizer.compute(heights, gapPx = 10, viewportHeightPx = 100, scrollOffsetPx = -50, prefetchCount = 0)

        assertEquals(0, window.firstVisible)
        assertEquals(0, window.lastVisible)
    }

    @Test
    fun `prefetch window is clamped at both ends`() {
        val first = PageVirtualizer.compute(heights, 10, 100, 0, prefetchCount = 5)
        assertEquals(0, first.firstPrefetch)
        assertEquals(2, first.lastPrefetch)

        val last = PageVirtualizer.compute(heights, 10, 100, 320, prefetchCount = 5)
        assertEquals(0, last.firstPrefetch)
        assertEquals(2, last.lastPrefetch)
    }

    @Test
    fun `supports pages with no gap`() {
        val window = PageVirtualizer.compute(listOf(100, 100), gapPx = 0, viewportHeightPx = 100, scrollOffsetPx = 100, prefetchCount = 0)

        assertEquals(listOf(0L, 100L), window.pageTopsPx)
        assertEquals(200L, window.totalHeightPx)
        assertEquals(1, window.firstVisible)
        assertEquals(1, window.lastVisible)
    }

    @Test
    fun `handles a single page`() {
        val window = PageVirtualizer.compute(listOf(200), gapPx = 10, viewportHeightPx = 100, scrollOffsetPx = 0, prefetchCount = 3)

        assertEquals(0, window.firstVisible)
        assertEquals(0, window.lastVisible)
        assertEquals(0, window.firstPrefetch)
        assertEquals(0, window.lastPrefetch)
    }

    @Test
    fun `empty document has no window`() {
        val window = PageVirtualizer.compute(emptyList(), gapPx = 10, viewportHeightPx = 100, scrollOffsetPx = 0, prefetchCount = 1)

        assertFalse(window.hasPages)
        assertTrue(window.visibleIndices.isEmpty())
        assertTrue(window.prefetchIndices.isEmpty())
        assertEquals(0L, window.totalHeightPx)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects non-positive page heights`() {
        PageVirtualizer.compute(listOf(100, 0), gapPx = 10, viewportHeightPx = 100, scrollOffsetPx = 0, prefetchCount = 0)
    }
}
