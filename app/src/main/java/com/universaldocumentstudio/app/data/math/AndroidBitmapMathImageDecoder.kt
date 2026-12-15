package com.universaldocumentstudio.app.data.math

import android.graphics.BitmapFactory
import com.universaldocumentstudio.app.domain.math.MathImageDecoder
import com.universaldocumentstudio.app.domain.math.MathImageDimensions
import java.io.File

class AndroidBitmapMathImageDecoder : MathImageDecoder {
    override fun probeDimensions(file: File): MathImageDimensions? {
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
        return MathImageDimensions(width, height)
    }
}
