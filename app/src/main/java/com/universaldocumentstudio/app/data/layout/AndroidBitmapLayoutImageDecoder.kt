package com.universaldocumentstudio.app.data.layout

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import kotlinx.coroutines.CancellationException

/**
 * Production decoder using Android's platform [BitmapFactory].
 *
 * Dimensions are probed with `inJustDecodeBounds` so oversized images are rejected before a
 * bitmap is allocated. Decoding extracts luminance row by row into a one-byte-per-pixel buffer
 * and recycles the bitmap in `finally`; the source file is only read.
 */
class AndroidBitmapLayoutImageDecoder : LayoutImageDecoder {
    override fun probeDimensions(file: File): LayoutImageDimensions? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        try {
            BitmapFactory.decodeFile(file.absolutePath, options)
        } catch (_: OutOfMemoryError) {
            return null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        }
        val width = options.outWidth
        val height = options.outHeight
        if (width <= 0 || height <= 0) return null
        return LayoutImageDimensions(width, height)
    }

    override fun decodeLuma(file: File, checkCancellation: () -> Unit): LayoutRaster? {
        checkCancellation()
        val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val bitmap = try {
            BitmapFactory.decodeFile(file.absolutePath, options)
        } catch (_: OutOfMemoryError) {
            return null
        } catch (e: CancellationException) {
            throw e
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
                    val value = (77 * red + 150 * green + 29 * blue) shr 8
                    luma[base + x] = value.toByte()
                }
            }
            return LayoutRaster(width, height, luma)
        } finally {
            bitmap.recycle()
        }
    }
}
