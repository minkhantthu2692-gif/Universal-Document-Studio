package com.universaldocumentstudio.app.spike.docx

import com.universaldocumentstudio.app.domain.ir.DocumentIr

/**
 * P0.6 spike model. This package is an evaluation harness, not the production DOCX import engine.
 * It is Compose-free and depends only on `java.util.zip` plus the JDK/Android SAX parser, so it
 * runs unchanged on the JVM (unit tests) and on Android (instrumented probe).
 */
data class DocxReadLimits(
    val maxEntryCount: Int = 4_096,
    val maxEntryBytes: Long = 64L * 1024 * 1024,
    val maxTotalUncompressedBytes: Long = 256L * 1024 * 1024,
    /** Rejects entries whose uncompressed/compressed ratio suggests a zip bomb. */
    val maxCompressionRatio: Double = 200.0,
    /** Small entries inflate to a high ratio harmlessly; only check above this size. */
    val compressionRatioCheckThresholdBytes: Long = 1024L * 1024,
    val maxXmlCharacters: Int = 32 * 1024 * 1024,
)

sealed class DocxSpikeException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

/** The file is not a readable ZIP/OOXML package (empty, truncated, not a zip). */
class NotADocxPackageException(message: String, cause: Throwable? = null) :
    DocxSpikeException(message, cause)

/** A required OOXML part is missing or its XML is malformed. */
class MalformedDocxPackageException(message: String, cause: Throwable? = null) :
    DocxSpikeException(message, cause)

/** The package violates a safety limit: entry count, size, compression ratio or path rules. */
class UnsafeDocxPackageException(message: String) : DocxSpikeException(message)

/** One ZIP entry as observed by the reader. */
data class DocxPackagePart(
    val name: String,
    val contentType: String?,
    val compressedBytes: Long,
    val uncompressedBytes: Long,
    /** True when the part is required for reading or is a known OOXML/Word part. */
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
 * Spike import output. The document is a valid Document IR v1 tree; the rest is diagnostic
 * evidence required to judge whether native OOXML parsing is viable.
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
