package com.universaldocumentstudio.app.domain.render

/**
 * Result of virtualizing a vertical document page list.
 *
 * [pageTopsPx] holds each page's top offset at the current scale, so a caller can lay out a lazy
 * list or a custom scroll surface from the same numbers used for the visible window. Offsets are
 * `Long` because a long, high-zoom document can exceed `Int` pixel ranges.
 */
data class VirtualizedPageWindow(
    val pageTopsPx: List<Long>,
    val totalHeightPx: Long,
    val firstVisible: Int,
    val lastVisible: Int,
    val firstPrefetch: Int,
    val lastPrefetch: Int,
) {
    val hasPages: Boolean get() = pageTopsPx.isNotEmpty()

    val visibleIndices: IntRange
        get() = if (hasPages && firstVisible <= lastVisible) firstVisible..lastVisible else IntRange.EMPTY

    val prefetchIndices: IntRange
        get() = if (hasPages && firstPrefetch <= lastPrefetch) firstPrefetch..lastPrefetch else IntRange.EMPTY

    fun isVisible(pageIndex: Int): Boolean = pageIndex in visibleIndices
}

/**
 * Pure, deterministic page virtualization.
 *
 * Visible pages are the pages whose vertical interval intersects the viewport. A bounded prefetch
 * window around the visible pages lets a renderer draw the next/previous pages without rendering the
 * whole document. The scroll offset is clamped to the scrollable range so the last page can always
 * be reached and an out-of-range offset never yields an empty visible window for a non-empty
 * document.
 */
object PageVirtualizer {
    fun compute(
        pageHeightsPx: List<Int>,
        gapPx: Int,
        viewportHeightPx: Int,
        scrollOffsetPx: Long,
        prefetchCount: Int,
    ): VirtualizedPageWindow {
        require(pageHeightsPx.all { it > 0 }) { "page heights must be positive" }
        require(gapPx >= 0) { "gapPx must be non-negative" }
        require(viewportHeightPx > 0) { "viewportHeightPx must be positive" }
        require(prefetchCount >= 0) { "prefetchCount must be non-negative" }

        val count = pageHeightsPx.size
        if (count == 0) {
            return VirtualizedPageWindow(
                pageTopsPx = emptyList(),
                totalHeightPx = 0L,
                firstVisible = -1,
                lastVisible = -1,
                firstPrefetch = -1,
                lastPrefetch = -1,
            )
        }

        val tops = LongArray(count)
        var cursor = 0L
        for (index in 0 until count) {
            tops[index] = cursor
            cursor += pageHeightsPx[index]
            if (index < count - 1) cursor += gapPx
        }
        val totalHeight = cursor
        val maxScroll = (totalHeight - viewportHeightPx).coerceAtLeast(0L)
        val scroll = scrollOffsetPx.coerceIn(0L, maxScroll)
        val viewportEnd = scroll + viewportHeightPx

        var firstVisible = -1
        var lastVisible = -1
        for (index in 0 until count) {
            val top = tops[index]
            val bottom = top + pageHeightsPx[index]
            if (top < viewportEnd && bottom > scroll) {
                if (firstVisible < 0) firstVisible = index
                lastVisible = index
            }
        }

        if (firstVisible < 0) {
            // Defensive: the clamped scroll always intersects a page, but never report a bogus range.
            firstVisible = 0
            lastVisible = 0
        }

        val firstPrefetch = (firstVisible - prefetchCount).coerceAtLeast(0)
        val lastPrefetch = (lastVisible + prefetchCount).coerceAtMost(count - 1)

        return VirtualizedPageWindow(
            pageTopsPx = tops.toList(),
            totalHeightPx = totalHeight,
            firstVisible = firstVisible,
            lastVisible = lastVisible,
            firstPrefetch = firstPrefetch,
            lastPrefetch = lastPrefetch,
        )
    }
}
