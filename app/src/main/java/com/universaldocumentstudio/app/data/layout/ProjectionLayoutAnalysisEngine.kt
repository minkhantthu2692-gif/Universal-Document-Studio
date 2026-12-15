package com.universaldocumentstudio.app.data.layout

import com.universaldocumentstudio.app.domain.layout.LayoutAnalysisEngine
import com.universaldocumentstudio.app.domain.layout.LayoutAnalysisEngineRequest
import com.universaldocumentstudio.app.domain.layout.LayoutAnalysisLimits
import com.universaldocumentstudio.app.domain.layout.LayoutAnalysisOutcome
import com.universaldocumentstudio.app.domain.layout.LayoutDiagnostic
import com.universaldocumentstudio.app.domain.layout.LayoutDiagnosticCode
import com.universaldocumentstudio.app.domain.layout.LayoutEngineId
import com.universaldocumentstudio.app.domain.layout.LayoutFailureReason
import com.universaldocumentstudio.app.domain.layout.LayoutLine
import com.universaldocumentstudio.app.domain.layout.LayoutPage
import com.universaldocumentstudio.app.domain.layout.LayoutReadingOrderResolver
import com.universaldocumentstudio.app.domain.layout.LayoutRect
import com.universaldocumentstudio.app.domain.layout.LayoutRegion
import com.universaldocumentstudio.app.domain.layout.LayoutRegionCandidate
import com.universaldocumentstudio.app.domain.layout.LayoutRegionClassification
import com.universaldocumentstudio.app.domain.layout.LayoutRegionClassifier
import com.universaldocumentstudio.app.domain.layout.LayoutRegionKind
import com.universaldocumentstudio.app.domain.layout.LayoutRegionZone
import com.universaldocumentstudio.app.domain.layout.LayoutUnsupportedFeature
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Provisional thresholds ported from the P0.12 projection baseline plus P2.10 classification
 * thresholds. They are calibrated only on the committed synthetic corpus and must be recalibrated
 * before real-world claims.
 */
data class ProjectionLayoutThresholds(
    val bodyBandTopFraction: Double = 0.09,
    val bodyBandBottomFraction: Double = 0.90,
    val gutterEmptyFraction: Double = 0.002,
    val minimumGutterWidthPx: Int = 24,
    val minimumColumnWidthPx: Int = 8,
    val minimumLineGapPx: Int = 2,
    val minimumLineHeightPx: Int = 4,
    val marginLineGapPx: Int = 6,
    val blockGapMultiplier: Double = 2.5,
    val minimumBlockGapPx: Int = 40,
    val tableRowCenterToleranceLineHeightFraction: Double = 0.5,
    val tableMinimumRowGapLineHeightMultiplier: Double = 1.5,
    val maximumEquationWidthFraction: Double = 0.55,
    val equationCenterToleranceFraction: Double = 0.10,
    val equationLineCenterToleranceFraction: Double = 0.25,
    val minimumEquationCenteredLineFraction: Double = 0.6,
    val maximumEquationLineCount: Int = 8,
) {
    init {
        require(bodyBandTopFraction in 0.0..1.0) { "bodyBandTopFraction must be within 0..1" }
        require(bodyBandBottomFraction in 0.0..1.0) { "bodyBandBottomFraction must be within 0..1" }
        require(bodyBandTopFraction < bodyBandBottomFraction) {
            "bodyBandTopFraction must be below bodyBandBottomFraction"
        }
        require(gutterEmptyFraction in 0.0..1.0) { "gutterEmptyFraction must be within 0..1" }
        require(minimumGutterWidthPx >= 0) { "minimumGutterWidthPx must not be negative" }
        require(minimumColumnWidthPx >= 1) { "minimumColumnWidthPx must be positive" }
        require(minimumLineGapPx >= 0) { "minimumLineGapPx must not be negative" }
        require(minimumLineHeightPx >= 1) { "minimumLineHeightPx must be positive" }
        require(marginLineGapPx >= 0) { "marginLineGapPx must not be negative" }
        require(blockGapMultiplier.isFinite() && blockGapMultiplier > 0.0) {
            "blockGapMultiplier must be positive and finite"
        }
        require(minimumBlockGapPx >= 0) { "minimumBlockGapPx must not be negative" }
        require(tableRowCenterToleranceLineHeightFraction in 0.0..1.0) {
            "tableRowCenterToleranceLineHeightFraction must be within 0..1"
        }
        require(
            tableMinimumRowGapLineHeightMultiplier.isFinite() &&
                tableMinimumRowGapLineHeightMultiplier > 0.0,
        ) {
            "tableMinimumRowGapLineHeightMultiplier must be positive and finite"
        }
        require(maximumEquationWidthFraction in 0.0..1.0) {
            "maximumEquationWidthFraction must be within 0..1"
        }
        require(equationCenterToleranceFraction in 0.0..1.0) {
            "equationCenterToleranceFraction must be within 0..1"
        }
        require(equationLineCenterToleranceFraction in 0.0..1.0) {
            "equationLineCenterToleranceFraction must be within 0..1"
        }
        require(minimumEquationCenteredLineFraction in 0.0..1.0) {
            "minimumEquationCenteredLineFraction must be within 0..1"
        }
        require(maximumEquationLineCount >= 1) { "maximumEquationLineCount must be positive" }
    }
}

/**
 * Pure-Kotlin production layout engine: page margins, body columns, whitespace-grid tables,
 * display-equation priors, tight lines and explicit reading order.
 *
 * It reuses the P0.12 projection baseline shape: binarize, project ink over page zones, split at
 * empty gutters, recover tight text lines and classify candidates through a replaceable
 * [LayoutRegionClassifier]. [LayoutReadingOrderResolver] turns classified regions into a total
 * zero-based reading order. Region/line ids are reassigned in that final order. Every result
 * carries explicit [com.universaldocumentstudio.app.domain.layout.LayoutConfidence.Unknown]
 * confidence and states the capabilities it does not provide; it never recognizes text or maths,
 * invents scores or emits an unverified ruled/nested table.
 */
class ProjectionLayoutAnalysisEngine(
    private val decoder: LayoutImageDecoder,
    private val thresholds: ProjectionLayoutThresholds = ProjectionLayoutThresholds(),
    private val classifier: LayoutRegionClassifier = ProjectionRegionClassifier(thresholds),
    private val readingOrderResolver: LayoutReadingOrderResolver = ProjectionReadingOrderResolver(),
) : LayoutAnalysisEngine {
    override val engineId: LayoutEngineId = LayoutEngineId("projection-layout-analysis")

    override val engineVersion: String = ENGINE_VERSION

    override fun analyze(
        request: LayoutAnalysisEngineRequest,
        checkCancellation: () -> Unit,
    ): LayoutAnalysisOutcome {
        checkCancellation()
        val dimensions = decoder.probeDimensions(request.imageFile)
            ?: return LayoutAnalysisOutcome.Failure(LayoutFailureReason.IMAGE_DECODE_FAILED)
        val limits = request.limits
        if (dimensions.width > limits.maxDimensionPx ||
            dimensions.height > limits.maxDimensionPx ||
            dimensions.width.toLong() * dimensions.height > limits.maxPixelCount
        ) {
            return LayoutAnalysisOutcome.Failure(LayoutFailureReason.IMAGE_TOO_LARGE)
        }
        checkCancellation()
        val raster = decoder.decodeLuma(request.imageFile, checkCancellation)
            ?: return LayoutAnalysisOutcome.Failure(LayoutFailureReason.IMAGE_DECODE_FAILED)
        if (raster.width != dimensions.width || raster.height != dimensions.height) {
            return LayoutAnalysisOutcome.Failure(LayoutFailureReason.IMAGE_DECODE_FAILED)
        }
        checkCancellation()
        val binary = LayoutBinarizer.binarize(raster, checkCancellation)
        checkCancellation()

        return analyzeBinary(binary, limits, checkCancellation)
    }

    private fun analyzeBinary(
        binary: BinaryPage,
        limits: LayoutAnalysisLimits,
        checkCancellation: () -> Unit,
    ): LayoutAnalysisOutcome {
        val bodyTop = (binary.height * thresholds.bodyBandTopFraction).roundToInt()
        val bodyBottom = (binary.height * thresholds.bodyBandBottomFraction).roundToInt()
        if (bodyBottom <= bodyTop) return success(emptyList(), emptyList(), binary)

        val classifications = ArrayList<LayoutRegionClassification>()
        var collectedLineCount = 0
        fun addRegion(
            zone: LayoutRegionZone,
            columnIndex: Int,
            regionLines: List<LayoutRect>,
            kindOverride: LayoutRegionKind? = null,
        ): Boolean {
            if (regionLines.isEmpty()) return true
            if (classifications.size >= limits.maxRegions) return false
            if (collectedLineCount + regionLines.size > limits.maxLines) return false
            val candidate = LayoutRegionCandidate(
                bounds = regionLines.reduce { left, right -> left.union(right) },
                lines = regionLines,
                zone = zone,
                columnIndex = columnIndex,
            )
            val kind = kindOverride ?: classifier.classify(candidate, binary.width, binary.height)
            classifications += LayoutRegionClassification(candidate = candidate, kind = kind)
            collectedLineCount += regionLines.size
            return true
        }

        val headingLines = marginLineBoxes(binary, 0, bodyTop, checkCancellation)
        if (!addRegion(LayoutRegionZone.TOP_MARGIN, 0, headingLines)) {
            return LayoutAnalysisOutcome.Failure(LayoutFailureReason.OUTPUT_TOO_LARGE)
        }
        val footerLines = marginLineBoxes(binary, bodyBottom, binary.height, checkCancellation)
        if (!addRegion(LayoutRegionZone.BOTTOM_MARGIN, 0, footerLines)) {
            return LayoutAnalysisOutcome.Failure(LayoutFailureReason.OUTPUT_TOO_LARGE)
        }

        val body = LayoutRect(0, bodyTop, binary.width, bodyBottom)
        val vertical = binary.verticalProjection(body)
        val maxCount = vertical.maxOrNull() ?: 0
        if (maxCount <= 0) {
            return finalizePage(classifications, binary, checkCancellation)
        }

        val emptyThreshold = ProjectionRuns.emptyThreshold(maxCount, thresholds.gutterEmptyFraction)
        val columnBands = ProjectionRuns.inkBands(
            counts = vertical,
            inkThreshold = emptyThreshold,
            minimumGap = thresholds.minimumGutterWidthPx,
            minimumSize = thresholds.minimumColumnWidthPx,
        )
        if (columnBands.isEmpty()) {
            return finalizePage(classifications, binary, checkCancellation)
        }
        if (columnBands.size > limits.maxRegions) {
            // Column count is only a lower bound on body region count, but rejecting early avoids
            // unnecessary row scanning for callers with a tiny cap.
            return LayoutAnalysisOutcome.Failure(LayoutFailureReason.OUTPUT_TOO_LARGE)
        }

        val bodyColumns = ArrayList<BodyColumn>()
        var totalBodyLines = 0
        columnBands.forEachIndexed { bandIndex, band ->
            checkCancellation()
            val columnLeft = band.first
            val columnRight = band.last + 1
            val columnBox = LayoutRect(columnLeft, bodyTop, columnRight, bodyBottom)
            val horizontal = binary.horizontalProjection(columnBox)
            val lineBands = ProjectionRuns.inkBands(
                counts = horizontal,
                inkThreshold = 0,
                minimumGap = thresholds.minimumLineGapPx,
                minimumSize = thresholds.minimumLineHeightPx,
            )
            val lines = ArrayList<LayoutRect>()
            for (lineBand in lineBands) {
                val search = LayoutRect(
                    columnLeft,
                    bodyTop + lineBand.first,
                    columnRight,
                    bodyTop + lineBand.last + 1,
                )
                val tight = binary.tightInkBox(search) ?: continue
                lines += tight
            }
            if (lines.isEmpty()) return@forEachIndexed
            totalBodyLines += lines.size
            if (collectedLineCount + totalBodyLines > limits.maxLines) {
                return LayoutAnalysisOutcome.Failure(LayoutFailureReason.OUTPUT_TOO_LARGE)
            }
            bodyColumns += BodyColumn(columnIndex = bandIndex, lines = lines)
        }

        val tableBounds = detectTableBounds(bodyColumns)
        if (tableBounds != null) {
            val tableLines = bodyColumns.flatMap { it.lines }
            if (!addRegion(LayoutRegionZone.BODY, 0, tableLines, LayoutRegionKind.TABLE)) {
                return LayoutAnalysisOutcome.Failure(LayoutFailureReason.OUTPUT_TOO_LARGE)
            }
        } else {
            bodyColumns.forEach { column ->
                checkCancellation()
                val blocks = splitBlocks(column.lines)
                val mergedBlocks = ArrayList<Pair<List<LayoutRect>, LayoutRegionKind>>()
                for (blockLines in blocks) {
                    val candidate = LayoutRegionCandidate(
                        bounds = blockLines.reduce { left, right -> left.union(right) },
                        lines = blockLines,
                        zone = LayoutRegionZone.BODY,
                        columnIndex = column.columnIndex,
                    )
                    val kind = classifier.classify(candidate, binary.width, binary.height)
                    val previous = mergedBlocks.lastOrNull()
                    if (kind == LayoutRegionKind.EQUATION &&
                        previous != null &&
                        previous.second == LayoutRegionKind.EQUATION
                    ) {
                        mergedBlocks[mergedBlocks.size - 1] =
                            (previous.first + blockLines) to LayoutRegionKind.EQUATION
                    } else {
                        mergedBlocks += blockLines to kind
                    }
                }
                for ((blockLines, kind) in mergedBlocks) {
                    if (!addRegion(LayoutRegionZone.BODY, column.columnIndex, blockLines, kind)) {
                        return LayoutAnalysisOutcome.Failure(LayoutFailureReason.OUTPUT_TOO_LARGE)
                    }
                }
            }
        }
        return finalizePage(classifications, binary, checkCancellation)
    }

    private fun marginLineBoxes(
        binary: BinaryPage,
        top: Int,
        bottom: Int,
        checkCancellation: () -> Unit,
    ): List<LayoutRect> {
        if (bottom <= top) return emptyList()
        checkCancellation()
        val search = LayoutRect(0, top, binary.width, bottom)
        val horizontal = binary.horizontalProjection(search)
        val lineBands = ProjectionRuns.inkBands(
            counts = horizontal,
            inkThreshold = 0,
            minimumGap = thresholds.marginLineGapPx,
            minimumSize = thresholds.minimumLineHeightPx,
        )
        val result = ArrayList<LayoutRect>(lineBands.size)
        for (lineBand in lineBands) {
            checkCancellation()
            val lineSearch = LayoutRect(
                0,
                top + lineBand.first,
                binary.width,
                top + lineBand.last + 1,
            )
            val tight = binary.tightInkBox(lineSearch) ?: continue
            result += tight
        }
        return result
    }

    private fun splitBlocks(lines: List<LayoutRect>): List<List<LayoutRect>> {
        if (lines.isEmpty()) return emptyList()
        val gaps = ArrayList<Double>(maxOf(0, lines.size - 1))
        for (index in 0 until lines.size - 1) {
            gaps += (lines[index + 1].top - lines[index].bottom).toDouble()
        }
        val threshold = maxOf(
            thresholds.minimumBlockGapPx.toDouble(),
            thresholds.blockGapMultiplier * median(gaps),
        )
        val blocks = ArrayList<List<LayoutRect>>()
        var current = ArrayList<LayoutRect>()
        current += lines.first()
        for (index in 1 until lines.size) {
            val gap = lines[index].top - lines[index - 1].bottom
            if (gap > threshold) {
                blocks += current
                current = ArrayList()
            }
            current += lines[index]
        }
        blocks += current
        return blocks
    }

    private fun detectTableBounds(columns: List<BodyColumn>): LayoutRect? {
        if (columns.size < 2) return null
        if (columns.any { it.lines.size < 2 }) return null
        val allLines = columns.flatMap { it.lines }
        if (allLines.size < 4) return null
        val medianHeight = median(allLines.map { it.height.toDouble() })
        if (medianHeight <= 0.0) return null
        val tolerance = maxOf(
            2,
            (medianHeight * thresholds.tableRowCenterToleranceLineHeightFraction).roundToInt(),
        )
        val placements = columns.flatMap { column ->
            column.lines.map { line -> LinePlacement(column.columnIndex, line) }
        }.sortedWith(
            compareBy<LinePlacement>(
                { centerY(it.line) },
                { it.line.left },
                { it.columnIndex },
            ),
        )
        val rows = ArrayList<RowCluster>()
        for (placement in placements) {
            val center = centerY(placement.line)
            val last = rows.lastOrNull()
            if (last != null && abs(center - last.centerY) <= tolerance) {
                last.add(placement, center)
            } else {
                rows += RowCluster(placement, center)
            }
        }
        if (rows.size < 2) return null
        if (rows.any { row -> row.placements.map { it.columnIndex }.toSet().size < 2 }) return null
        val rowGaps = (0 until rows.size - 1).map { index ->
            (rows[index + 1].top() - rows[index].bottom()).toDouble()
        }
        if (median(rowGaps) < thresholds.tableMinimumRowGapLineHeightMultiplier * medianHeight) {
            return null
        }
        return allLines.reduce { left, right -> left.union(right) }
    }

    private fun finalizePage(
        classifications: List<LayoutRegionClassification>,
        binary: BinaryPage,
        checkCancellation: () -> Unit,
    ): LayoutAnalysisOutcome {
        val order = readingOrderResolver.resolve(classifications)
        if (order.size != classifications.size || order.toSet() != classifications.indices.toSet()) {
            return LayoutAnalysisOutcome.Failure(
                LayoutFailureReason.UNKNOWN,
                "reading-order resolver returned an invalid permutation",
            )
        }
        val regions = ArrayList<LayoutRegion>(classifications.size)
        val lines = ArrayList<LayoutLine>()
        order.forEachIndexed { finalIndex, sourceIndex ->
            checkCancellation()
            val classification = classifications[sourceIndex]
            val candidate = classification.candidate
            val regionLines = candidate.lines.sortedWith(
                compareBy<LayoutRect>(
                    { it.top },
                    { it.left },
                    { it.right },
                    { it.bottom },
                ),
            )
            regions += LayoutRegion(
                id = finalIndex,
                kind = classification.kind,
                bounds = candidate.bounds,
                readingOrder = finalIndex,
                lineCount = regionLines.size,
            )
            for (line in regionLines) {
                lines += LayoutLine(
                    bounds = line,
                    regionId = finalIndex,
                    readingOrder = lines.size,
                )
            }
        }
        return success(regions, lines, binary)
    }

    private fun success(
        regions: List<LayoutRegion>,
        lines: List<LayoutLine>,
        binary: BinaryPage,
    ): LayoutAnalysisOutcome = LayoutAnalysisOutcome.Success(
        LayoutPage(
            imageWidthPx = binary.width,
            imageHeightPx = binary.height,
            regions = regions,
            lines = lines,
            diagnostics = overlappingRegionDiagnostics(regions),
            engine = engineId,
            engineVersion = engineVersion,
            unsupportedFeatures = UNSUPPORTED_FEATURES,
        ),
    )

    private fun overlappingRegionDiagnostics(regions: List<LayoutRegion>): List<LayoutDiagnostic> {
        if (regions.size < 2) return emptyList()
        val diagnostics = ArrayList<LayoutDiagnostic>()
        for (i in regions.indices) {
            for (j in i + 1 until regions.size) {
                if (regions[i].bounds.intersects(regions[j].bounds)) {
                    diagnostics += LayoutDiagnostic(
                        code = LayoutDiagnosticCode.OVERLAPPING_REGIONS,
                        regionIds = listOf(regions[i].id, regions[j].id),
                    )
                }
            }
        }
        return diagnostics
    }

    private data class BodyColumn(
        val columnIndex: Int,
        val lines: List<LayoutRect>,
    )

    private data class LinePlacement(
        val columnIndex: Int,
        val line: LayoutRect,
    )

    private class RowCluster(first: LinePlacement, firstCenter: Double) {
        val placements = ArrayList<LinePlacement>()
        private var centerSum = 0.0
        private var count = 0
        var centerY: Double = firstCenter
            private set

        init {
            add(first, firstCenter)
        }

        fun add(placement: LinePlacement, center: Double) {
            placements += placement
            centerSum += center
            count++
            centerY = centerSum / count
        }

        fun top(): Int = placements.minOf { it.line.top }

        fun bottom(): Int = placements.maxOf { it.line.bottom }
    }

    companion object {
        const val ENGINE_VERSION: String = "2"

        val UNSUPPORTED_FEATURES: Set<LayoutUnsupportedFeature> = setOf(
            LayoutUnsupportedFeature.TEXT_BLOCK_CLASSIFICATION,
            LayoutUnsupportedFeature.FIGURE_REGION_DETECTION,
            LayoutUnsupportedFeature.HEADER_FOOTER_CLASSIFICATION,
            LayoutUnsupportedFeature.SKEW_AND_ROTATION,
            LayoutUnsupportedFeature.VERTICAL_TEXT,
            LayoutUnsupportedFeature.CALIBRATED_CONFIDENCE,
        )
    }
}

private fun centerY(rect: LayoutRect): Double = (rect.top + rect.bottom) / 2.0

private fun median(values: List<Double>): Double {
    if (values.isEmpty()) return 0.0
    val sorted = values.sorted()
    val middle = sorted.size / 2
    return if (sorted.size % 2 == 1) {
        sorted[middle]
    } else {
        (sorted[middle - 1] + sorted[middle]) / 2.0
    }
}
