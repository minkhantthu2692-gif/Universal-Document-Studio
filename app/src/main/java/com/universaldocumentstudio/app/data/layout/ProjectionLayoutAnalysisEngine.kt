package com.universaldocumentstudio.app.data.layout

import com.universaldocumentstudio.app.domain.layout.LayoutAnalysisEngine
import com.universaldocumentstudio.app.domain.layout.LayoutAnalysisEngineRequest
import com.universaldocumentstudio.app.domain.layout.LayoutAnalysisOutcome
import com.universaldocumentstudio.app.domain.layout.LayoutDiagnostic
import com.universaldocumentstudio.app.domain.layout.LayoutDiagnosticCode
import com.universaldocumentstudio.app.domain.layout.LayoutEngineId
import com.universaldocumentstudio.app.domain.layout.LayoutFailureReason
import com.universaldocumentstudio.app.domain.layout.LayoutLine
import com.universaldocumentstudio.app.domain.layout.LayoutPage
import com.universaldocumentstudio.app.domain.layout.LayoutRect
import com.universaldocumentstudio.app.domain.layout.LayoutRegion
import com.universaldocumentstudio.app.domain.layout.LayoutRegionKind
import com.universaldocumentstudio.app.domain.layout.LayoutUnsupportedFeature
import kotlin.math.roundToInt

/**
 * Provisional thresholds carried over from the P0.12 projection baseline. They are calibrated
 * only on the committed synthetic corpus and must be recalibrated before real-world claims.
 */
data class ProjectionLayoutThresholds(
    val bodyBandTopFraction: Double = 0.09,
    val bodyBandBottomFraction: Double = 0.90,
    val gutterEmptyFraction: Double = 0.002,
    val minimumGutterWidthPx: Int = 24,
    val minimumColumnWidthPx: Int = 8,
    val minimumLineGapPx: Int = 2,
    val minimumLineHeightPx: Int = 4,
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
    }
}

/**
 * Pure-Kotlin production layout engine: body-column detection and column-major reading order.
 *
 * It reuses the P0.12 baseline shape: binarize, project ink over the body band, split at empty
 * gutters, recover tight text lines per column and order columns left to right / lines top to
 * bottom. Only [LayoutRegionKind.COLUMN] regions are emitted. The result always states the
 * capabilities it does not provide and carries explicit [com.universaldocumentstudio.app.domain.layout.LayoutConfidence.Unknown]
 * confidence; it never invents scores or region types.
 */
class ProjectionLayoutAnalysisEngine(
    private val decoder: LayoutImageDecoder,
    private val thresholds: ProjectionLayoutThresholds = ProjectionLayoutThresholds(),
) : LayoutAnalysisEngine {
    override val engineId: LayoutEngineId = LayoutEngineId("projection-column-layout")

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
        limits: com.universaldocumentstudio.app.domain.layout.LayoutAnalysisLimits,
        checkCancellation: () -> Unit,
    ): LayoutAnalysisOutcome {
        val bodyTop = (binary.height * thresholds.bodyBandTopFraction).roundToInt()
        val bodyBottom = (binary.height * thresholds.bodyBandBottomFraction).roundToInt()
        if (bodyBottom <= bodyTop) return success(emptyList(), emptyList(), binary)

        val body = LayoutRect(0, bodyTop, binary.width, bodyBottom)
        val vertical = binary.verticalProjection(body)
        val maxCount = vertical.maxOrNull() ?: 0
        if (maxCount <= 0) return success(emptyList(), emptyList(), binary)

        val emptyThreshold = ProjectionRuns.emptyThreshold(maxCount, thresholds.gutterEmptyFraction)
        val columnBands = ProjectionRuns.inkBands(
            counts = vertical,
            inkThreshold = emptyThreshold,
            minimumGap = thresholds.minimumGutterWidthPx,
            minimumSize = thresholds.minimumColumnWidthPx,
        )
        if (columnBands.isEmpty()) return success(emptyList(), emptyList(), binary)
        if (columnBands.size > limits.maxRegions) {
            return LayoutAnalysisOutcome.Failure(LayoutFailureReason.OUTPUT_TOO_LARGE)
        }

        val regions = ArrayList<LayoutRegion>()
        val lines = ArrayList<LayoutLine>()
        columnBands.forEachIndexed { regionIndex, band ->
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
            var regionLeft = Int.MAX_VALUE
            var regionTop = Int.MAX_VALUE
            var regionRight = Int.MIN_VALUE
            var regionBottom = Int.MIN_VALUE
            var lineCount = 0
            for (lineBand in lineBands) {
                val search = LayoutRect(
                    columnLeft,
                    bodyTop + lineBand.first,
                    columnRight,
                    bodyTop + lineBand.last + 1,
                )
                val tight = binary.tightInkBox(search) ?: continue
                if (lines.size >= limits.maxLines) {
                    return LayoutAnalysisOutcome.Failure(LayoutFailureReason.OUTPUT_TOO_LARGE)
                }
                lines += LayoutLine(
                    bounds = tight,
                    regionId = regionIndex,
                    readingOrder = lines.size,
                )
                lineCount++
                if (tight.left < regionLeft) regionLeft = tight.left
                if (tight.top < regionTop) regionTop = tight.top
                if (tight.right > regionRight) regionRight = tight.right
                if (tight.bottom > regionBottom) regionBottom = tight.bottom
            }
            if (lineCount > 0) {
                regions += LayoutRegion(
                    id = regionIndex,
                    kind = LayoutRegionKind.COLUMN,
                    bounds = LayoutRect(regionLeft, regionTop, regionRight, regionBottom),
                    readingOrder = regionIndex,
                    lineCount = lineCount,
                )
            }
        }
        // Region ids are preserved as column indices; if a column had no ink and was skipped,
        // ids would not match readingOrder. Re-index defensively so page invariants stay true.
        val normalizedRegions = if (regions.size == columnBands.size) {
            regions
        } else {
            regions.mapIndexed { index, region ->
                region.copy(id = index, readingOrder = index)
            }
        }
        val normalizedLines = if (regions.size == columnBands.size) {
            lines
        } else {
            val idMap = regions.mapIndexed { newIndex, old -> old.id to newIndex }.toMap()
            lines.map { it.copy(regionId = idMap.getValue(it.regionId)) }
        }
        return success(normalizedRegions, normalizedLines, binary)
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

    companion object {
        const val ENGINE_VERSION: String = "1"

        val UNSUPPORTED_FEATURES: Set<LayoutUnsupportedFeature> = setOf(
            LayoutUnsupportedFeature.HEADING_CLASSIFICATION,
            LayoutUnsupportedFeature.TEXT_BLOCK_CLASSIFICATION,
            LayoutUnsupportedFeature.TABLE_REGION_DETECTION,
            LayoutUnsupportedFeature.FIGURE_REGION_DETECTION,
            LayoutUnsupportedFeature.EQUATION_REGION_DETECTION,
            LayoutUnsupportedFeature.HEADER_FOOTER_CLASSIFICATION,
            LayoutUnsupportedFeature.SKEW_AND_ROTATION,
            LayoutUnsupportedFeature.VERTICAL_TEXT,
            LayoutUnsupportedFeature.CALIBRATED_CONFIDENCE,
        )
    }
}
