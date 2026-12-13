package com.universaldocumentstudio.app.spike.layout

import com.universaldocumentstudio.app.spike.image.LumaImage
import kotlin.math.ceil

/**
 * Binary ink page for the P0.12 layout spike. Ink is `true` for dark pixels. Reuses the general
 * [LumaImage] from the P0.11 image spike; this package only adds ink-oriented projections.
 *
 * Runs on the caller thread in tests. Production analysis must run on a bounded worker with
 * cancellation (consistent with `AGENTS.md`): a full page is several million pixel reads.
 */
class BinaryPage(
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

    /** Counts of ink pixels per absolute column across `[box.top, box.bottom)`. */
    fun verticalProjection(box: PixelBox): IntArray {
        val clipped = box.clip(width, height)
        val counts = IntArray(clipped.width)
        for (y in clipped.top until clipped.bottom) {
            val row = y * width
            for (x in clipped.left until clipped.right) {
                if (inkFlags[row + x]) counts[x - clipped.left]++
            }
        }
        return counts
    }

    /** Counts of ink pixels per absolute row across `[box.left, box.right)`. */
    fun horizontalProjection(box: PixelBox): IntArray {
        val clipped = box.clip(width, height)
        val counts = IntArray(clipped.height)
        for (y in clipped.top until clipped.bottom) {
            val row = y * width
            var count = 0
            for (x in clipped.left until clipped.right) if (inkFlags[row + x]) count++
            counts[y - clipped.top] = count
        }
        return counts
    }

    /** Tight bounding box of ink inside [search], or `null` when the area has no ink. */
    fun tightInkBox(search: PixelBox): PixelBox? {
        val clipped = search.clip(width, height)
        var left = Int.MAX_VALUE
        var top = Int.MAX_VALUE
        var right = Int.MIN_VALUE
        var bottom = Int.MIN_VALUE
        for (y in clipped.top until clipped.bottom) {
            val row = y * width
            for (x in clipped.left until clipped.right) {
                if (inkFlags[row + x]) {
                    if (x < left) left = x
                    if (x > right) right = x
                    if (y < top) top = y
                    if (y > bottom) bottom = y
                }
            }
        }
        if (right < left) return null
        return PixelBox(left, top, right + 1, bottom + 1)
    }

    fun inkCount(search: PixelBox): Int {
        val clipped = search.clip(width, height)
        var count = 0
        for (y in clipped.top until clipped.bottom) {
            val row = y * width
            for (x in clipped.left until clipped.right) if (inkFlags[row + x]) count++
        }
        return count
    }
}

/** Otsu binarization. Dark pixels are ink; the threshold is derived from the luma histogram. */
object Binarizer {
    fun otsuThreshold(image: LumaImage): Int {
        val histogram = IntArray(256)
        var total = 0
        var sumAll = 0.0
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                val value = image[x, y]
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

    fun binarize(image: LumaImage): BinaryPage {
        val threshold = otsuThreshold(image)
        val flags = BooleanArray(image.width * image.height) { index ->
            image[index % image.width, index / image.width] <= threshold
        }
        return BinaryPage(image.width, image.height, flags)
    }
}

/** Projection helpers shared by the layout, table and equation detectors. */
internal object ProjectionRuns {
    /**
     * Returns inclusive row/column runs whose counts exceed [inkThreshold], merging neighbouring
     * runs separated by a gap of at most [minimumGap] and dropping runs shorter than [minimumSize].
     * Leading and trailing empty runs are ignored, so this reports ink bands, not page margins.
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

internal fun PixelBox.clip(width: Int, height: Int): PixelBox {
    val l = left.coerceIn(0, width)
    val t = top.coerceIn(0, height)
    val r = right.coerceIn(l, width)
    val b = bottom.coerceIn(t, height)
    return PixelBox(l, t, r, b)
}
