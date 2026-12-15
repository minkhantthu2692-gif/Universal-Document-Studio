package com.universaldocumentstudio.app.data.layout

import java.io.File

/** Decoded pixel dimensions of a local image. */
data class LayoutImageDimensions(
    val width: Int,
    val height: Int,
) {
    init {
        require(width > 0) { "width must be positive" }
        require(height > 0) { "height must be positive" }
    }
}

/** Decoded grayscale raster used by the pure projection engines. */
class LayoutRaster(
    val width: Int,
    val height: Int,
    private val luma: ByteArray,
) {
    init {
        require(width > 0) { "width must be positive" }
        require(height > 0) { "height must be positive" }
        require(luma.size == width * height) { "luma buffer does not match dimensions" }
    }

    /** Unsigned 8-bit luminance in `0..255`; dark pixels are ink. */
    fun lumaAt(x: Int, y: Int): Int = luma[y * width + x].toInt() and 0xFF
}

/**
 * Replaceable image decoder boundary for the layout/table engines.
 *
 * [probeDimensions] must read dimensions without decoding pixels; [decodeLuma] must only read the
 * file and must check [checkCancellation] between chunks. Returning `null` means the image could
 * not be decoded; cancellation must be thrown as [kotlinx.coroutines.CancellationException].
 */
interface LayoutImageDecoder {
    fun probeDimensions(file: File): LayoutImageDimensions?

    fun decodeLuma(
        file: File,
        checkCancellation: () -> Unit,
    ): LayoutRaster?
}
