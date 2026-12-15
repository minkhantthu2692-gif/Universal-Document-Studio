package com.universaldocumentstudio.app.data.layout

import com.universaldocumentstudio.app.domain.layout.LayoutRect
import kotlin.math.ceil

/**
 * Binary ink page for layout/table analysis. Ink is `true` for dark pixels. The buffer is one
 * byte per pixel and bounded by the caller's pixel limits.
 */
internal class BinaryPage(
    val width: Int,
    val height: Int,
    private val inkFlags: BooleanArray,
) {
    init {
        require(width > 0) { "width must be positive" }
        require(height > 0) { "height must be positive" }
        require(inkFlags.size == width * height) { "ink buffer does not match dimensions" }
    }

    fun isInk(x: Int, y: Int): Boolean = inkFlags[y * width + x]

    /** Counts of ink pixels per column across the horizontal extent of [box]. */
    fun verticalProjection(box: LayoutRect): IntArray {
        val l = box.left.coerceIn(0, width)
        val t = box.top.coerceIn(0, height)
        val r = box.right.coerceIn(l, width)
        val b = box.bottom.coerceIn(t, height)
        if (r <= l || b <= t) return IntArray(0)
        val counts = IntArray(r - l)
        for (y in t until b) {
            val row = y * width
            for (x in l until r) {
                if (inkFlags[row + x]) counts[x - l]++
            }
        }
        return counts
    }

    /** Counts of ink pixels per row across the horizontal extent of [box]. */
    fun horizontalProjection(box: LayoutRect): IntArray {
        val l = box.left.coerceIn(0, width)
        val t = box.top.coerceIn(0, height)
        val r = box.right.coerceIn(l, width)
        val b = box.bottom.coerceIn(t, height)
        if (r <= l || b <= t) return IntArray(0)
        val counts = IntArray(b - t)
        for (y in t until b) {
            val row = y * width
            var count = 0
            for (x in l until r) if (inkFlags[row + x]) count++
            counts[y - t] = count
        }
        return counts
    }

    /** Tight bounding box of ink inside [search], or `null` when the area has no ink. */
    fun tightInkBox(search: LayoutRect): LayoutRect? {
        val l = search.left.coerceIn(0, width)
        val t = search.top.coerceIn(0, height)
        val r = search.right.coerceIn(l, width)
        val b = search.bottom.coerceIn(t, height)
        if (r <= l || b <= t) return null
        var left = Int.MAX_VALUE
        var top = Int.MAX_VALUE
        var right = Int.MIN_VALUE
        var bottom = Int.MIN_VALUE
        for (y in t until b) {
            val row = y * width
            for (x in l until r) {
                if (inkFlags[row + x]) {
                    if (x < left) left = x
                    if (x > right) right = x
                    if (y < top) top = y
                    if (y > bottom) bottom = y
                }
            }
        }
        if (right < left) return null
        return LayoutRect(left, top, right + 1, bottom + 1)
    }

    fun inkCount(search: LayoutRect): Int {
        val l = search.left.coerceIn(0, width)
        val t = search.top.coerceIn(0, height)
        val r = search.right.coerceIn(l, width)
        val b = search.bottom.coerceIn(t, height)
        if (r <= l || b <= t) return 0
        var count = 0
        for (y in t until b) {
            val row = y * width
            for (x in l until r) if (inkFlags[row + x]) count++
        }
        return count
    }
}

/** Otsu binarization. Dark pixels are ink; the threshold is derived from the luma histogram. */
internal object LayoutBinarizer {
    fun otsuThreshold(raster: LayoutRaster, checkCancellation: () -> Unit): Int {
        val histogram = IntArray(256)
        var total = 0
        var sumAll = 0.0
        for (y in 0 until raster.height) {
            if (y and 63 == 0) checkCancellation()
            for (x in 0 until raster.width) {
                val value = raster.lumaAt(x, y)
                histogram[value]++
                total++
                sumAll += value
            }
        }
        if (total == 0) return 128

        var sumBackground = 0.0
        var weightBackground = 0
        var bestVariance = -1.0
        var bestThreshold = 127
        for (threshold in 0..254) {
            weightBackground += histogram[threshold]
            if (weightBackground == 0) continue
            val weightForeground = total - weightBackground
            if (weightForeground == 0) break
            sumBackground += threshold.toDouble() * histogram[threshold]
            val meanBackground = sumBackground / weightBackground
            val meanForeground = (sumAll - sumBackground) / weightForeground
            val delta = meanBackground - meanForeground
            val betweenClass = weightBackground.toDouble() * weightForeground * delta * delta
            if (betweenClass > bestVariance) {
                bestVariance = betweenClass
                bestThreshold = threshold
            }
        }
        return bestThreshold
    }

    fun binarize(raster: LayoutRaster, checkCancellation: () -> Unit): BinaryPage {
        val threshold = otsuThreshold(raster, checkCancellation)
        val flags = BooleanArray(raster.width * raster.height)
        for (y in 0 until raster.height) {
            if (y and 63 == 0) checkCancellation()
            val base = y * raster.width
            for (x in 0 until raster.width) {
                flags[base + x] = raster.lumaAt(x, y) <= threshold
            }
        }
        return BinaryPage(raster.width, raster.height, flags)
    }
}

/** Projection helpers shared by the layout and table detectors. */
internal object ProjectionRuns {
    /**
     * Returns inclusive runs whose counts exceed [inkThreshold], merging neighbouring runs
     * separated by a gap of at most [minimumGap] and dropping runs shorter than [minimumSize].
     */
    fun inkBands(
        counts: IntArray,
        inkThreshold: Int,
        minimumGap: Int,
        minimumSize: Int = 1,
    ): List<IntRange> {
        val raw = ArrayList<IntRange>()
        var index = 0
        while (index < counts.size) {
            while (index < counts.size && counts[index] <= inkThreshold) index++
            if (index >= counts.size) break
            val start = index
            while (index < counts.size && counts[index] > inkThreshold) index++
            raw += start..(index - 1)
        }
        if (raw.isEmpty()) return emptyList()

        val merged = ArrayList<IntRange>()
        for (band in raw) {
            val last = merged.lastOrNull()
            if (last != null && band.first - last.last - 1 <= minimumGap) {
                merged[merged.size - 1] = last.first..band.last
            } else {
                merged += band
            }
        }
        return merged.filter { it.last - it.first + 1 >= minimumSize }
    }

    /** Midpoint of the empty gap between two inclusive bands. */
    fun gapMidpoint(left: IntRange, right: IntRange): Double =
        ((left.last + 1) + right.first) / 2.0

    fun emptyThreshold(maxCount: Int, fraction: Double): Int =
        if (maxCount <= 0) 0 else maxOf(1, ceil(fraction * maxCount).toInt())
}
