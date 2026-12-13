package com.universaldocumentstudio.app.spike.layout

/**
 * Pixel rectangle in source-image coordinates. `right` and `bottom` are exclusive. Pure Kotlin, no
 * Android or Compose imports, so the same geometry can be reused by a later Android analyzer.
 */
data class PixelBox(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    init {
        require(right >= left) { "right must be >= left" }
        require(bottom >= top) { "bottom must be >= top" }
    }

    val width: Int get() = right - left
    val height: Int get() = bottom - top

    fun intersects(other: PixelBox): Boolean =
        left < other.right && other.left < right && top < other.bottom && other.top < bottom

    fun intersectionArea(other: PixelBox): Long {
        val w = minOf(right, other.right) - maxOf(left, other.left)
        val h = minOf(bottom, other.bottom) - maxOf(top, other.top)
        return if (w > 0 && h > 0) w.toLong() * h else 0L
    }

    fun union(other: PixelBox): PixelBox =
        PixelBox(
            minOf(left, other.left),
            minOf(top, other.top),
            maxOf(right, other.right),
            maxOf(bottom, other.bottom),
        )

    /** Intersection-over-union in `0..1`; `0` when there is no overlap or both boxes are empty. */
    fun iou(other: PixelBox): Double {
        val intersection = intersectionArea(other).toDouble()
        val union = width.toLong() * height + other.width.toLong() * other.height - intersection
        return if (union <= 0.0) 0.0 else intersection / union
    }

    companion object {
        fun of(x: Int, y: Int, width: Int, height: Int): PixelBox =
            PixelBox(x, y, x + width, y + height)

        fun bounding(boxes: Collection<PixelBox>): PixelBox? {
            if (boxes.isEmpty()) return null
            var box = boxes.first()
            for (next in boxes.drop(1)) box = box.union(next)
            return box
        }
    }
}

/** Structural role of a detected region. The P0.12 baseline only emits [COLUMN] and [TEXT_BLOCK]. */
enum class RegionKind { HEADING, TEXT_BLOCK, COLUMN, TABLE, EQUATION, FIGURE, FOOTER, UNKNOWN }

/**
 * One detected region. [id] is stable for the lifetime of an analysis result. Confidence is
 * intentionally absent: the projection baseline has no calibrated per-region score, so the spike
 * does not fabricate one (see `docs/specs/CONFIDENCE_UNCERTAINTY.md`).
 */
data class LayoutRegion(
    val id: Int,
    val kind: RegionKind,
    val bounds: PixelBox,
    val readingOrder: Int,
    val lineCount: Int,
)

/** A single text line recovered inside a column. */
data class LineSegment(
    val bounds: PixelBox,
    val columnIndex: Int,
)

/** Complete output of the P0.12 baseline layout analysis. */
data class LayoutAnalysisResult(
    val regions: List<LayoutRegion>,
    val lines: List<LineSegment>,
    val columnBounds: List<PixelBox>,
)

/**
 * Provisional P0.12 thresholds. Calibrated only on the committed synthetic corpus; real captures
 * must re-calibrate them. The analyzer intentionally ignores the top and bottom margins so a running
 * header/footer does not corrupt body-column detection.
 */
data class LayoutThresholds(
    val bodyBandTopFraction: Double = 0.09,
    val bodyBandBottomFraction: Double = 0.90,
    val gutterEmptyFraction: Double = 0.002,
    val minimumGutterWidthPx: Int = 24,
    val minimumLineGapPx: Int = 2,
    val minimumLineHeightPx: Int = 4,
)
