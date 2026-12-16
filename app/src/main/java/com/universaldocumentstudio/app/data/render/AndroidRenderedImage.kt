package com.universaldocumentstudio.app.data.render

import android.graphics.Bitmap
import com.universaldocumentstudio.app.domain.render.RenderedImage

/**
 * Android [RenderedImage] backed by an owned [Bitmap].
 *
 * [close] recycles the bitmap. Callers must not draw the bitmap after close; the cache only closes
 * evicted rasters, and a UI owner should clear the cache only when it no longer displays those pages.
 */
class AndroidRenderedImage(val bitmap: Bitmap) : RenderedImage {
    override val widthPx: Int get() = bitmap.width

    override val heightPx: Int get() = bitmap.height

    override val byteSize: Int get() = bitmap.allocationByteCount

    override fun close() {
        if (!bitmap.isRecycled) {
            bitmap.recycle()
        }
    }
}
