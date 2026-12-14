package com.universaldocumentstudio.app.domain.docx

import com.universaldocumentstudio.app.domain.image.EmbeddedImageLimits
import com.universaldocumentstudio.app.domain.ir.DocumentIr

sealed class DocxImportException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

/** The file is not a readable ZIP/OOXML package (empty, truncated, not a zip). */
class NotADocxPackageException(message: String, cause: Throwable? = null) :
    DocxImportException(message, cause)

/** A required OOXML part is missing or its XML is malformed. */
class MalformedDocxPackageException(message: String, cause: Throwable? = null) :
    DocxImportException(message, cause)

/** The package violates a safety limit: entry count, size, compression ratio or path rules. */
class UnsafeDocxPackageException(message: String) : DocxImportException(message)

data class DocxReadLimits(
    val maxSourceBytes: Long = 200L * 1024 * 1024,
    val maxEntryCount: Int = 4_096,
    val maxEntryBytes: Long = 64L * 1024 * 1024,
    val maxTotalUncompressedBytes: Long = 256L * 1024 * 1024,
    val maxCompressionRatio: Double = 200.0,
    val compressionRatioCheckThresholdBytes: Long = 1024L * 1024,
    val maxXmlCharacters: Int = 32 * 1024 * 1024,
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
    }
}

/** One ZIP entry as observed by the reader. */
data class DocxPackagePart(
    val name: String,
    val contentType: String?,
    val compressedBytes: Long,
    val uncompressedBytes: Long,
    /** True when the current reader recognizes or consumes the part. */
    val isKnown: Boolean,
)

data class DocxUnsupportedFeature(
    val code: String,
    val detail: String,
    val packagePart: String? = null,
)

data class DocxImportStats(
    val partCount: Int,
    val unknownPartCount: Int,
    val paragraphCount: Int,
    val tableCount: Int,
    val imageCount: Int,
    val characterCount: Int,
    val elapsedMs: Long,
)

data class PreservedDocxPart(
    val entryName: String,
    val relativePath: String,
    val byteSize: Long,
    val sha256: String,
)

/**
 * Successful DOCX extraction with source package inventory and any unsupported structures.
 */
data class DocxImportResult(
    val document: DocumentIr,
    val parts: List<DocxPackagePart>,
    val unsupportedFeatures: List<DocxUnsupportedFeature>,
    val warnings: List<String>,
    val stats: DocxImportStats,
    val preservedUnknownParts: List<PreservedDocxPart> = emptyList(),
) {
    val unknownParts: List<DocxPackagePart> get() = parts.filter { !it.isKnown }
}

enum class DocxUnsupportedReason {
    NOT_A_DOCX_PACKAGE,
}

enum class DocxFailureReason {
    SOURCE_NOT_FOUND,
    SOURCE_TOO_LARGE,
    NOT_A_READABLE_PACKAGE,
    MALFORMED_PACKAGE,
    UNSAFE_PACKAGE,
    IO_ERROR,
    UNKNOWN,
}

data class DocxImportRequest(
    val sourceFile: java.io.File,
    val preserveUnknownPartsTo: java.io.File,
    /** Destination for extracted embedded image originals. Never overwrites existing files. */
    val embeddedAssetsTo: java.io.File,
    val limits: DocxReadLimits = DocxReadLimits(),
    val progressReporter: DocxImportProgressReporter = DocxImportProgressReporter {},
)

enum class DocxImportStage {
    VALIDATING,
    EXTRACTING,
    COMPLETED,
}

data class DocxImportProgress(val stage: DocxImportStage)

fun interface DocxImportProgressReporter {
    suspend fun report(progress: DocxImportProgress)
}

sealed interface DocxImportOutcome {
    data class Success(val extraction: DocxImportResult) : DocxImportOutcome

    data class Unsupported(
        val reason: DocxUnsupportedReason,
    ) : DocxImportOutcome

    data class Failure(
        val reason: DocxFailureReason,
        val detail: String? = null,
    ) : DocxImportOutcome {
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
