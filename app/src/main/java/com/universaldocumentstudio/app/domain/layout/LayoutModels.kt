package com.universaldocumentstudio.app.domain.layout

import java.io.File

/** A rectangle in source-image pixels. [right] and [bottom] are exclusive. */
data class LayoutRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    init {
        require(left >= 0) { "left must not be negative" }
        require(top >= 0) { "top must not be negative" }
        require(right > left) { "right must be greater than left" }
        require(bottom > top) { "bottom must be greater than top" }
    }

    val width: Int get() = right - left

    val height: Int get() = bottom - top

    fun intersects(other: LayoutRect): Boolean =
        left < other.right && other.left < right && top < other.bottom && other.top < bottom

    fun intersectionArea(other: LayoutRect): Long {
        val w = minOf(right, other.right) - maxOf(left, other.left)
        val h = minOf(bottom, other.bottom) - maxOf(top, other.top)
        return if (w > 0 && h > 0) w.toLong() * h else 0L
    }

    fun union(other: LayoutRect): LayoutRect =
        LayoutRect(
            left = minOf(left, other.left),
            top = minOf(top, other.top),
            right = maxOf(right, other.right),
            bottom = maxOf(bottom, other.bottom),
        )

    /** Intersection-over-union in `0..1`; `0` when there is no overlap. */
    fun iou(other: LayoutRect): Double {
        val intersection = intersectionArea(other).toDouble()
        val union = width.toLong() * height + other.width.toLong() * other.height - intersection
        return if (union <= 0.0) 0.0 else intersection / union
    }

    companion object {
        fun of(x: Int, y: Int, width: Int, height: Int): LayoutRect =
            LayoutRect(x, y, x + width, y + height)
    }
}

/** Identifies a replaceable layout/table engine without leaking implementation types. */
@JvmInline
value class LayoutEngineId(val value: String) {
    init {
        require(value.isNotBlank()) { "engine id must not be blank" }
        require(value.length <= MAX_ENGINE_ID_LENGTH) {
            "engine id must be at most $MAX_ENGINE_ID_LENGTH characters"
        }
    }

    companion object {
        const val MAX_ENGINE_ID_LENGTH: Int = 80
    }
}

/**
 * Structural role of a detected region.
 *
 * P2.8 modelled every role but the projection baseline emitted only [COLUMN]. P2.10 extends the
 * projection engine to top-margin [HEADING], bottom-margin [FOOTER], whitespace-grid [TABLE] and
 * centred [EQUATION] candidates; other roles remain modelled for replaceable engines without being
 * guessed.
 */
enum class LayoutRegionKind {
    HEADING,
    TEXT_BLOCK,
    COLUMN,
    TABLE,
    EQUATION,
    FIGURE,
    HEADER,
    FOOTER,
    UNKNOWN,
}

enum class LayoutConfidenceScale {
    PROBABILITY_0_1,
    PERCENT_0_100,
}

/**
 * Confidence for a layout/table structure.
 *
 * [Unknown] is explicit: the projection baseline has no calibrated probability, so it must not
 * invent one. [Reported] is reserved for engines that expose a score with a documented scale.
 */
sealed interface LayoutConfidence {
    data object Unknown : LayoutConfidence

    data class Reported(
        val value: Float,
        val scale: LayoutConfidenceScale,
    ) : LayoutConfidence {
        init {
            require(value.isFinite()) { "confidence must be finite" }
            val max = when (scale) {
                LayoutConfidenceScale.PROBABILITY_0_1 -> 1f
                LayoutConfidenceScale.PERCENT_0_100 -> 100f
            }
            require(value in 0f..max) { "confidence must be within its scale" }
        }
    }

    companion object {
        /** Builds a percentage confidence, treating invalid scores as [Unknown]. */
        fun percentOrUnknown(value: Float): LayoutConfidence =
            if (value.isFinite() && value in 0f..100f) {
                Reported(value, LayoutConfidenceScale.PERCENT_0_100)
            } else {
                Unknown
            }
    }
}

/** A region detected on one page. [readingOrder] is explicit and zero-based. */
data class LayoutRegion(
    val id: Int,
    val kind: LayoutRegionKind,
    val bounds: LayoutRect,
    val readingOrder: Int,
    val lineCount: Int,
    val confidence: LayoutConfidence = LayoutConfidence.Unknown,
    val parentId: Int? = null,
) {
    init {
        require(id >= 0) { "region id must not be negative" }
        require(readingOrder >= 0) { "readingOrder must not be negative" }
        require(lineCount >= 0) { "lineCount must not be negative" }
        require(parentId != id) { "a region cannot be its own parent" }
        require(parentId == null || parentId >= 0) { "parentId must not be negative" }
    }
}

/** One text line recovered inside a region, with its own explicit reading order. */
data class LayoutLine(
    val bounds: LayoutRect,
    val regionId: Int,
    val readingOrder: Int,
) {
    init {
        require(regionId >= 0) { "regionId must not be negative" }
        require(readingOrder >= 0) { "readingOrder must not be negative" }
    }
}

/** Machine-readable diagnostics that callers must surface instead of silently fixing. */
enum class LayoutDiagnosticCode {
    /** Two detected regions overlap; reading order between them must be reviewed. */
    OVERLAPPING_REGIONS,
}

data class LayoutDiagnostic(
    val code: LayoutDiagnosticCode,
    val regionIds: List<Int> = emptyList(),
)

/** Capabilities the layout engine explicitly does not provide for a result. */
enum class LayoutUnsupportedFeature {
    HEADING_CLASSIFICATION,
    TEXT_BLOCK_CLASSIFICATION,
    TABLE_REGION_DETECTION,
    FIGURE_REGION_DETECTION,
    EQUATION_REGION_DETECTION,
    HEADER_FOOTER_CLASSIFICATION,
    SKEW_AND_ROTATION,
    VERTICAL_TEXT,
    CALIBRATED_CONFIDENCE,
}

/** Complete, immutable output of a page layout analysis. */
data class LayoutPage(
    val imageWidthPx: Int,
    val imageHeightPx: Int,
    val regions: List<LayoutRegion>,
    val lines: List<LayoutLine>,
    val diagnostics: List<LayoutDiagnostic>,
    val engine: LayoutEngineId,
    val engineVersion: String?,
    val unsupportedFeatures: Set<LayoutUnsupportedFeature>,
) {
    init {
        require(imageWidthPx > 0) { "imageWidthPx must be positive" }
        require(imageHeightPx > 0) { "imageHeightPx must be positive" }
        require(engineVersion == null || engineVersion.length <= MAX_ENGINE_VERSION_LENGTH) {
            "engineVersion must be at most $MAX_ENGINE_VERSION_LENGTH characters"
        }
        val regionIds = regions.map { it.id }
        require(regionIds.size == regionIds.toSet().size) { "region ids must be unique" }
        require(regions.all { it.bounds.right <= imageWidthPx && it.bounds.bottom <= imageHeightPx }) {
            "regions must lie within the image"
        }
        require(regions.map { it.readingOrder }.sorted() == regions.indices.toList()) {
            "region readingOrder must be a total zero-based order"
        }
        require(regions.all { it.parentId == null || it.parentId in regionIds }) {
            "region parentId must reference a region on the same page"
        }
        require(lines.all { it.regionId in regionIds }) {
            "line regionId must reference a region on the same page"
        }
        require(lines.all { it.bounds.right <= imageWidthPx && it.bounds.bottom <= imageHeightPx }) {
            "lines must lie within the image"
        }
        require(lines.map { it.readingOrder }.sorted() == lines.indices.toList()) {
            "line readingOrder must be a total zero-based order"
        }
        require(diagnostics.all { diagnostic -> diagnostic.regionIds.all { it in regionIds } }) {
            "diagnostic regionIds must reference regions on the same page"
        }
    }

    companion object {
        const val MAX_ENGINE_VERSION_LENGTH: Int = 80
    }
}

/**
 * Resource bounds enforced before and during layout/table analysis.
 *
 * Decoded images above the dimension or pixel caps are rejected, not silently downscaled, so
 * source coordinates stay exact and memory stays bounded. Output caps reject a result instead of
 * dropping content.
 */
data class LayoutAnalysisLimits(
    val maxImageBytes: Long = 64L * 1024 * 1024,
    val maxDimensionPx: Int = 12_000,
    val maxPixelCount: Long = 8_000_000L,
    val maxRegions: Int = 2_000,
    val maxLines: Int = 20_000,
    val maxTableCells: Int = 10_000,
) {
    init {
        require(maxImageBytes > 0) { "maxImageBytes must be positive" }
        require(maxDimensionPx > 0) { "maxDimensionPx must be positive" }
        require(maxPixelCount > 0) { "maxPixelCount must be positive" }
        require(maxRegions > 0) { "maxRegions must be positive" }
        require(maxLines > 0) { "maxLines must be positive" }
        require(maxTableCells > 0) { "maxTableCells must be positive" }
    }
}

/** A request to analyze layout on one local image. The source file is read-only. */
data class LayoutAnalysisRequest(
    val imageFile: File,
)

/** A request handed from the coordinator to a concrete layout engine. */
data class LayoutAnalysisEngineRequest(
    val imageFile: File,
    val limits: LayoutAnalysisLimits,
)

enum class LayoutUnsupportedReason {
    /** The engine cannot run on this device. */
    ENGINE_UNAVAILABLE,
}

enum class LayoutFailureReason {
    IMAGE_MISSING,
    IMAGE_NOT_A_FILE,
    IMAGE_EMPTY,
    IMAGE_TOO_LARGE,
    IMAGE_DECODE_FAILED,
    OUTPUT_TOO_LARGE,
    IO_ERROR,
    UNKNOWN,
}

/** Typed outcome of layout analysis. A failure is never an empty page. */
sealed interface LayoutAnalysisOutcome {
    data class Success(val page: LayoutPage) : LayoutAnalysisOutcome

    data class Unsupported(
        val reason: LayoutUnsupportedReason,
        val detail: String? = null,
    ) : LayoutAnalysisOutcome {
        init {
            require(detail == null || detail.length <= MAX_DETAIL_LENGTH) {
                "detail must be at most $MAX_DETAIL_LENGTH characters"
            }
        }
    }

    data class Failure(
        val reason: LayoutFailureReason,
        val detail: String? = null,
    ) : LayoutAnalysisOutcome {
        init {
            require(detail == null || detail.length <= MAX_DETAIL_LENGTH) {
                "detail must be at most $MAX_DETAIL_LENGTH characters"
            }
        }
    }

    companion object {
        /** Guards against surfacing large exception messages or document content. */
        const val MAX_DETAIL_LENGTH: Int = 200
    }
}
