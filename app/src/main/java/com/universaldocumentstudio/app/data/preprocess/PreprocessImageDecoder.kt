package com.universaldocumentstudio.app.data.preprocess

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.universaldocumentstudio.app.domain.preprocess.GrayscaleImage
import java.io.File
import kotlinx.coroutines.CancellationException

/** Decoded pixel dimensions of a local image. */
data class PreprocessImageDimensions(
    val width: Int,
    val height: Int,
) {
    init {
        require(width > 0) { "width must be positive" }
        require(height > 0) { "height must be positive" }
    }
}

/**
 * Replaceable image decoder boundary for quality/preprocessing engines.
 *
 * [probeDimensions] must read dimensions without decoding pixels. [decodeLuma] must only read the
 * file, check [checkCancellation] between chunks, and throw [CancellationException] when cancelled.
 */
interface PreprocessImageDecoder {
    fun probeDimensions(file: File): PreprocessImageDimensions?

    fun decodeLuma(
        file: File,
        checkCancellation: () -> Unit,
    ): GrayscaleImage?
}

/**
 * Production decoder using Android's platform [BitmapFactory].
 *
 * Dimensions are probed with `inJustDecodeBounds` so oversized images are rejected before a
 * bitmap is allocated. Luminance is extracted row by row using Rec. 601 weights (matching the
 * P0.11 baseline) into a one-byte-per-pixel immutable [GrayscaleImage]; the bitmap is recycled in
 * `finally` and the source file is only read.
 */
class AndroidBitmapPreprocessImageDecoder : PreprocessImageDecoder {
    override fun probeDimensions(file: File): PreprocessImageDimensions? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        try {
            BitmapFactory.decodeFile(file.absolutePath, options)
        } catch (_: OutOfMemoryError) {
            return null
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            return null
        }
        val width = options.outWidth
        val height = options.outHeight
        if (width <= 0 || height <= 0) return null
        return PreprocessImageDimensions(width, height)
    }

    override fun decodeLuma(file: File, checkCancellation: () -> Unit): GrayscaleImage? {
        checkCancellation()
        val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val bitmap = try {
            BitmapFactory.decodeFile(file.absolutePath, options)
        } catch (_: OutOfMemoryError) {
            return null
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            return null
        } ?: return null

        try {
            val width = bitmap.width
            val height = bitmap.height
            if (width <= 0 || height <= 0) return null
            val luma = ByteArray(width * height)
            val row = IntArray(width)
            for (y in 0 until height) {
                if (y and 63 == 0) checkCancellation()
                bitmap.getPixels(row, 0, width, 0, y, width, 1)
                val base = y * width
                for (x in 0 until width) {
                    val color = row[x]
                    val red = (color shr 16) and 0xFF
                    val green = (color shr 8) and 0xFF
                    val blue = color and 0xFF
                    val value = (red * 299 + green * 587 + blue * 114) / 1000
                    luma[base + x] = value.toByte()
                }
            }
            return GrayscaleImage.ofBytes(width, height, luma)
        } finally {
            bitmap.recycle()
        }
    }
}
