package com.universaldocumentstudio.app.spike.layout

import kotlin.math.abs
import kotlin.math.ceil

/**
 * Equation *region* heuristic for P0.12. It does **not** recognise mathematics; it only decides
 * whether a supplied crop looks like a displayed equation rather than running text, so the crop can
 * be routed to a future math recogniser. The evidence is structural: few centred line bands and/or a
 * thin wide fraction bar.
 *
 * This is deliberately a prior, not a claim of math understanding. Real inline equations, proofs,
 * matrices and multi-line derivations are out of scope and must be benchmarked with a real engine.
 */
data class EquationThresholds(
    val minimumLineGapPx: Int = 2,
    val minimumLineHeightPx: Int = 3,
    val maximumDisplayLines: Int = 3,
    val centeredFraction: Double = 0.7,
    val centeredMarginFraction: Double = 0.25,
    val fractionBarMaxHeightFraction: Double = 0.05,
    val fractionBarMinWidthFraction: Double = 0.4,
)

data class EquationVerdict(
    val isEquation: Boolean,
    val lineCount: Int,
    val centeredFraction: Double,
    val fractionBarDetected: Boolean,
    val reasons: List<String>,
)

object EquationRegionDetector {
    fun detect(
        binary: BinaryPage,
        region: PixelBox,
        thresholds: EquationThresholds = EquationThresholds(),
    ): EquationVerdict {
        val horizontal = binary.horizontalProjection(region)
        val bands = ProjectionRuns.inkBands(
            counts = horizontal,
            inkThreshold = 0,
            minimumGap = thresholds.minimumLineGapPx,
            minimumSize = thresholds.minimumLineHeightPx,
        )
        if (bands.isEmpty()) {
            return EquationVerdict(false, 0, 0.0, false, listOf("EMPTY_REGION"))
        }

        var centered = 0
        var fractionBar = false
        val reasons = ArrayList<String>()
        val fractionBarMaxHeight = maxOf(4, ceil(thresholds.fractionBarMaxHeightFraction * region.height).toInt())

        for (band in bands) {
            val search = PixelBox(region.left, region.top + band.first, region.right, region.top + band.last + 1)
            val lineBox = binary.tightInkBox(search) ?: continue
            val leftMargin = lineBox.left - region.left
            val rightMargin = region.right - lineBox.right
            if (abs(leftMargin - rightMargin) <= thresholds.centeredMarginFraction * region.width) centered++
            val bandHeight = band.last - band.first + 1
            if (bandHeight <= fractionBarMaxHeight &&
                lineBox.width >= thresholds.fractionBarMinWidthFraction * region.width
            ) {
                fractionBar = true
            }
        }

        val centeredFraction = centered.toDouble() / bands.size
        if (fractionBar) reasons += "FRACTION_BAR"
        if (centeredFraction >= thresholds.centeredFraction) reasons += "CENTERED"
        if (bands.size <= thresholds.maximumDisplayLines) reasons += "FEW_LINES"

        val isEquation = fractionBar ||
            (bands.size <= thresholds.maximumDisplayLines && centeredFraction >= thresholds.centeredFraction)
        if (!isEquation) reasons += "TEXT_LIKE"
        return EquationVerdict(isEquation, bands.size, centeredFraction, fractionBar, reasons)
    }
}
