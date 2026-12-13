package com.universaldocumentstudio.app.spike.pptx

import com.universaldocumentstudio.app.domain.ir.DocumentIr

/** Limits for the P0.7 spike package reader; same safety intent as the DOCX spike. */
data class PptxReadLimits(
    val maxEntryCount: Int = 4_096,
    val maxEntryBytes: Long = 64L * 1024 * 1024,
    val maxTotalUncompressedBytes: Long = 256L * 1024 * 1024,
    val maxCompressionRatio: Double = 200.0,
    val compressionRatioCheckThresholdBytes: Long = 1024L * 1024,
    val maxXmlCharacters: Int = 32 * 1024 * 1024,
    val maxSlideCount: Int = 2_000,
)

sealed class PptxSpikeException(message: String, cause: Throwable? = null) : Exception(message, cause)

class NotAPptxPackageException(message: String, cause: Throwable? = null) :
    PptxSpikeException(message, cause)

class MalformedPptxPackageException(message: String, cause: Throwable? = null) :
    PptxSpikeException(message, cause)

class UnsafePptxPackageException(message: String) : PptxSpikeException(message)

data class PptxPackagePart(
    val name: String,
    val contentType: String?,
    val compressedBytes: Long,
    val uncompressedBytes: Long,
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
    val textElementCount: Int,
    val imageCount: Int,
    val chartCount: Int,
    val tableCount: Int,
    val characterCount: Int,
    val elapsedMs: Long,
)

data class PreservedPptxPart(
    val entryName: String,
    val relativePath: String,
    val byteSize: Long,
    val sha256: String,
)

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
