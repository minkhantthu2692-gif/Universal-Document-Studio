package com.universaldocumentstudio.app.data.handwriting

import android.graphics.BitmapFactory
import com.universaldocumentstudio.app.domain.handwriting.HandwritingImageDecoder
import com.universaldocumentstudio.app.domain.handwriting.HandwritingImageDimensions
import java.io.File

/** Bounds-only probe. It does not decode pixels into a recognition result or write the source. */
class AndroidBitmapHandwritingImageDecoder : HandwritingImageDecoder {
    override fun probeDimensions(file: File): HandwritingImageDimensions? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val decoded = try {
            BitmapFactory.decodeFile(file.absolutePath, options)
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        }
        if (decoded == null && (options.outWidth <= 0 || options.outHeight <= 0)) return null
        val width = options.outWidth
        val height = options.outHeight
        if (width <= 0 || height <= 0) return null
        return HandwritingImageDimensions(width, height)
    }
}
