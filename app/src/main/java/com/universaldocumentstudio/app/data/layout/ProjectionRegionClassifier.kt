package com.universaldocumentstudio.app.data.layout

import com.universaldocumentstudio.app.domain.layout.LayoutEngineId
import com.universaldocumentstudio.app.domain.layout.LayoutRegionCandidate
import com.universaldocumentstudio.app.domain.layout.LayoutRegionClassifier
import com.universaldocumentstudio.app.domain.layout.LayoutRegionKind
import com.universaldocumentstudio.app.domain.layout.LayoutRegionZone
import kotlin.math.abs

/**
 * Projection-backed region classifier with provisional thresholds calibrated only on the
 * committed synthetic corpus.
 *
 * Top-margin candidates become headings and bottom-margin candidates become footers. A body
 * candidate becomes an equation only when it is narrow, centred on the page and made mostly of
 * centred lines; this is a structural prior, not maths recognition. Every other body candidate
 * stays a column.
 */
class ProjectionRegionClassifier(
    private val thresholds: ProjectionLayoutThresholds = ProjectionLayoutThresholds(),
) : LayoutRegionClassifier {
    override val classifierId: LayoutEngineId = LayoutEngineId("projection-region-classifier")

    override val classifierVersion: String = ENGINE_VERSION

    override fun classify(
        candidate: LayoutRegionCandidate,
        pageWidthPx: Int,
        pageHeightPx: Int,
    ): LayoutRegionKind {
        require(pageWidthPx > 0) { "pageWidthPx must be positive" }
        require(pageHeightPx > 0) { "pageHeightPx must be positive" }
        return when (candidate.zone) {
            LayoutRegionZone.TOP_MARGIN -> LayoutRegionKind.HEADING
            LayoutRegionZone.BOTTOM_MARGIN -> LayoutRegionKind.FOOTER
            LayoutRegionZone.BODY -> {
                if (isEquationPrior(candidate, pageWidthPx)) {
                    LayoutRegionKind.EQUATION
                } else {
                    LayoutRegionKind.COLUMN
                }
            }
        }
    }

    private fun isEquationPrior(candidate: LayoutRegionCandidate, pageWidthPx: Int): Boolean {
        val bounds = candidate.bounds
        if (bounds.width > thresholds.maximumEquationWidthFraction * pageWidthPx) return false
        if (candidate.lines.size > thresholds.maximumEquationLineCount) return false
        val blockCenter = (bounds.left + bounds.right) / 2.0
        val pageCenter = pageWidthPx / 2.0
        if (abs(blockCenter - pageCenter) > thresholds.equationCenterToleranceFraction * pageWidthPx) {
            return false
        }
        val centeredLines = candidate.lines.count { line ->
            val lineCenter = (line.left + line.right) / 2.0
            abs(lineCenter - blockCenter) <= thresholds.equationLineCenterToleranceFraction * bounds.width
        }
        val centeredFraction = centeredLines.toDouble() / candidate.lines.size
        return centeredFraction >= thresholds.minimumEquationCenteredLineFraction
    }

    companion object {
        const val ENGINE_VERSION: String = "1"
    }
}
