package com.universaldocumentstudio.app.spike.layout

import com.universaldocumentstudio.app.spike.image.LumaImage
import kotlin.math.roundToInt

/**
 * P0.12 baseline layout analysis: body-column detection and column-major reading order for clean,
 * horizontal, single-script-runs on a light page.
 *
 * Algorithm: binarize, measure the vertical ink projection over the body band, split at empty
 * gutters wide enough to be real column gaps, then measure horizontal ink projection inside each
 * column to recover text lines. This is deliberately simple and explainable; it is not a model.
 *
 * Documented limitations (measured in `docs/spikes/LAYOUT_TABLE_MATH_FEASIBILITY.md`):
 * - ignores the top/bottom margins, so a running header/footer is not a body region;
 * - assumes horizontal text with clear line and gutter whitespace;
 * - a full-width paragraph inside the body band can bridge a gutter and merge columns;
 * - overlapping columns, drop caps, rotated or skewed pages are not handled;
 * - it does not type headings, tables, figures or equations — those use separate detectors/engines.
 */
object LayoutAnalyzer {
    fun analyze(
        image: LumaImage,
        thresholds: LayoutThresholds = LayoutThresholds(),
    ): LayoutAnalysisResult {
        val binary = Binarizer.binarize(image)
        return analyze(binary, thresholds)
    }

    fun analyze(
        binary: BinaryPage,
        thresholds: LayoutThresholds = LayoutThresholds(),
    ): LayoutAnalysisResult {
        val bodyTop = (binary.height * thresholds.bodyBandTopFraction).roundToInt()
        val bodyBottom = (binary.height * thresholds.bodyBandBottomFraction).roundToInt()
        val body = PixelBox(0, bodyTop, binary.width, bodyBottom)
        if (body.height <= 0) return empty()

        val vertical = binary.verticalProjection(body)
        val maxCount = vertical.maxOrNull() ?: 0
        if (maxCount <= 0) return empty()

        val emptyThreshold = ProjectionRuns.emptyThreshold(maxCount, thresholds.gutterEmptyFraction)
        val columnBands = ProjectionRuns.inkBands(
            counts = vertical,
            inkThreshold = emptyThreshold,
            minimumGap = thresholds.minimumGutterWidthPx,
            minimumSize = 8,
        )
        if (columnBands.isEmpty()) return empty()

        val lines = ArrayList<LineSegment>()
        val detected = ArrayList<Pair<Int, PixelBox>>()
        columnBands.forEachIndexed { columnIndex, band ->
            val columnLeft = band.first
            val columnRight = band.last + 1
            val columnBox = PixelBox(columnLeft, bodyTop, columnRight, bodyBottom)
            val horizontal = binary.horizontalProjection(columnBox)
            val lineBands = ProjectionRuns.inkBands(
                counts = horizontal,
                inkThreshold = 0,
                minimumGap = thresholds.minimumLineGapPx,
                minimumSize = thresholds.minimumLineHeightPx,
            )
            val columnLines = ArrayList<PixelBox>()
            for (lineBand in lineBands) {
                val search = PixelBox(
                    columnLeft,
                    bodyTop + lineBand.first,
                    columnRight,
                    bodyTop + lineBand.last + 1,
                )
                val tight = binary.tightInkBox(search) ?: continue
                lines += LineSegment(tight, columnIndex)
                columnLines += tight
            }
            PixelBox.bounding(columnLines)?.let { detected += columnIndex to it }
        }

        val regions = detected.mapIndexed { order, (columnIndex, bounds) ->
            LayoutRegion(
                id = order,
                kind = RegionKind.COLUMN,
                bounds = bounds,
                readingOrder = order,
                lineCount = lines.count { it.columnIndex == columnIndex },
            )
        }
        return LayoutAnalysisResult(
            regions = regions,
            lines = lines,
            columnBounds = detected.map { it.second },
        )
    }

    private fun empty(): LayoutAnalysisResult =
        LayoutAnalysisResult(regions = emptyList(), lines = emptyList(), columnBounds = emptyList())
}
