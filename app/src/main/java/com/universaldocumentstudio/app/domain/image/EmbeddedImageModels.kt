package com.universaldocumentstudio.app.domain.image

import java.io.File
import java.io.InputStream

/**
 * Bounds applied while extracting one embedded image.
 *
 * `maxImageBytes` limits the stored original bytes. `maxTotalImageBytes` is enforced by the
 * format engines across all images of a single import. Pixel limits reject decompression bombs
 * that advertise an implausibly large raster without decoding it.
 */
data class EmbeddedImageLimits(
    val maxImageBytes: Long = 32L * 1024 * 1024,
    val maxTotalImageBytes: Long = 128L * 1024 * 1024,
    val maxDimensionPx: Int = 20_000,
    val maxPixelCount: Long = 100_000_000L,
) {
    init {
        require(maxImageBytes > 0) { "maxImageBytes must be positive" }
        require(maxTotalImageBytes > 0) { "maxTotalImageBytes must be positive" }
        require(maxDimensionPx > 0) { "maxDimensionPx must be positive" }
        require(maxPixelCount > 0) { "maxPixelCount must be positive" }
    }
}

/** Metadata for bytes that were written outside the IR. */
data class ExtractedEmbeddedImage(
    val storageRef: String,
    val mediaType: String,
    val byteSize: Long,
    val sha256: String,
    val widthPx: Int?,
    val heightPx: Int?,
)

sealed class EmbeddedImageException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

/** A known image header is truncated or inconsistent, so no metadata can be trusted. */
class MalformedEmbeddedImageException(message: String, cause: Throwable? = null) :
    EmbeddedImageException(message, cause)

/** The image exceeds a byte or pixel limit and must not be stored. */
class OversizedEmbeddedImageException(message: String) : EmbeddedImageException(message)

/**
 * Replaceable, Compose-free contract for writing embedded image bytes to external storage and
 * reporting their metadata. Implementations must never overwrite an existing file.
 */
interface EmbeddedImageExtractor {
    /**
     * Streams [input] to [destinationDirectory] and returns the stored file's relative name.
     *
     * [declaredMediaType] comes from the package content types and is used only when the byte
     * signature is not recognized. The caller must close [input].
     */
    fun extract(
        input: InputStream,
        destinationDirectory: File,
        baseName: String,
        declaredMediaType: String?,
        limits: EmbeddedImageLimits,
        checkCancellation: () -> Unit,
    ): ExtractedEmbeddedImage
}
