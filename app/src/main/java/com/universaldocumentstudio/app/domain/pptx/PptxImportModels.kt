package com.universaldocumentstudio.app.domain.pptx

import com.universaldocumentstudio.app.domain.image.EmbeddedImageLimits
import com.universaldocumentstudio.app.domain.ir.DocumentIr

sealed class PptxImportException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

/** The file is not a readable ZIP/OOXML package (empty, truncated, not a zip). */
class NotAPptxPackageException(message: String, cause: Throwable? = null) :
    PptxImportException(message, cause)

/** A required OOXML part is missing or its XML is malformed. */
class MalformedPptxPackageException(message: String, cause: Throwable? = null) :
    PptxImportException(message, cause)

/** The package violates a safety limit: entry count, size, compression ratio or path rules. */
class UnsafePptxPackageException(message: String) : PptxImportException(message)

data class PptxReadLimits(
    val maxSourceBytes: Long = 200L * 1024 * 1024,
    val maxEntryCount: Int = 4_096,
    val maxEntryBytes: Long = 64L * 1024 * 1024,
    val maxTotalUncompressedBytes: Long = 256L * 1024 * 1024,
    val maxCompressionRatio: Double = 200.0,
    val compressionRatioCheckThresholdBytes: Long = 1024L * 1024,
    val maxXmlCharacters: Int = 32 * 1024 * 1024,
    val maxSlideCount: Int = 2_000,
    val imageLimits: EmbeddedImageLimits = EmbeddedImageLimits(),
) {
    init {
        require(maxSourceBytes > 0) { "maxSourceBytes must be positive" }
        require(maxEntryCount > 0) { "maxEntryCount must be positive" }
        require(maxEntryBytes > 0) { "maxEntryBytes must be positive" }
        require(maxTotalUncompressedBytes > 0) { "maxTotalUncompressedBytes must be positive" }
        require(maxCompressionRatio.isFinite() && maxCompressionRatio >= 1.0) {
            "maxCompressionRatio must be finite and at least 1"
        }
        require(compressionRatioCheckThresholdBytes >= 0) {
            "compressionRatioCheckThresholdBytes must not be negative"
        }
        require(maxXmlCharacters > 0) { "maxXmlCharacters must be positive" }
        require(maxSlideCount > 0) { "maxSlideCount must be positive" }
    }
}

/** One ZIP entry as observed by the reader. */
data class PptxPackagePart(
    val name: String,
    val contentType: String?,
    val compressedBytes: Long,
    val uncompressedBytes: Long,
    /** True when the current reader recognizes or consumes the part. */
    val isKnown: Boolean,
)

data class PptxUnsupportedFeature(
    val code: String,
    val detail: String,
    val packagePart: String? = null,
)

data class PptxImportStats(
    val partCount: Int,
    val unknownPartCount: Int,
    val slideCount: Int,
    val shapeCount: Int,
    val imageCount: Int,
    val textElementCount: Int,
    val characterCount: Int,
    val elapsedMs: Long,
)

data class PreservedPptxPart(
    val entryName: String,
    val relativePath: String,
    val byteSize: Long,
    val sha256: String,
)

/**
 * Successful PPTX extraction with source package inventory and any unsupported structures.
 */
data class PptxImportResult(
    val document: DocumentIr,
    val parts: List<PptxPackagePart>,
    val unsupportedFeatures: List<PptxUnsupportedFeature>,
    val warnings: List<String>,
    val stats: PptxImportStats,
    val preservedUnknownParts: List<PreservedPptxPart> = emptyList(),
) {
    val unknownParts: List<PptxPackagePart> get() = parts.filter { !it.isKnown }
}

enum class PptxUnsupportedReason {
    NOT_A_PPTX_PACKAGE,
}

enum class PptxFailureReason {
    SOURCE_NOT_FOUND,
    SOURCE_TOO_LARGE,
    NOT_A_READABLE_PACKAGE,
    MALFORMED_PACKAGE,
    UNSAFE_PACKAGE,
    IO_ERROR,
    UNKNOWN,
}

data class PptxImportRequest(
    val sourceFile: java.io.File,
    val preserveUnknownPartsTo: java.io.File,
    /** Destination for extracted embedded image originals. Never overwrites existing files. */
    val embeddedAssetsTo: java.io.File,
    val limits: PptxReadLimits = PptxReadLimits(),
    val progressReporter: PptxImportProgressReporter = PptxImportProgressReporter {},
)

enum class PptxImportStage {
    VALIDATING,
    EXTRACTING,
    COMPLETED,
}

data class PptxImportProgress(val stage: PptxImportStage)

fun interface PptxImportProgressReporter {
    suspend fun report(progress: PptxImportProgress)
}

sealed interface PptxImportOutcome {
    data class Success(val extraction: PptxImportResult) : PptxImportOutcome

    data class Unsupported(
        val reason: PptxUnsupportedReason,
    ) : PptxImportOutcome

    data class Failure(
        val reason: PptxFailureReason,
        val detail: String? = null,
    ) : PptxImportOutcome {
        init {
            require(detail == null || detail.length <= MAX_DETAIL_LENGTH) {
                "detail must be at most $MAX_DETAIL_LENGTH characters"
            }
        }
    }

    companion object {
        const val MAX_DETAIL_LENGTH = 200
    }
}
