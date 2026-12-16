package com.universaldocumentstudio.app.data.render

import com.universaldocumentstudio.app.domain.ir.SourceType
import com.universaldocumentstudio.app.domain.render.PageRenderUnsupportedReason
import com.universaldocumentstudio.app.domain.render.PageRenderer
import com.universaldocumentstudio.app.domain.render.UnsupportedPageRenderer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Selects the source-page renderer for a document format.
 *
 * Only PDF has a platform raster source on every supported API level. Other formats are IR-only
 * today (their extracted content is reconstructed, not rasterized), so they return a typed
 * unsupported outcome instead of a fabricated page image.
 */
object AndroidPageRenderers {
    fun create(
        sourceType: SourceType,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): PageRenderer = when (sourceType) {
        SourceType.PDF -> PlatformPdfPageRenderer(ioDispatcher)
        else -> UnsupportedPageRenderer(
            reason = PageRenderUnsupportedReason.SOURCE_TYPE_UNSUPPORTED,
            detail = "source-type=${sourceType.name}",
        )
    }
}
