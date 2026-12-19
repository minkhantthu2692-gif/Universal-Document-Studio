package com.universaldocumentstudio.app.ui.render

import com.universaldocumentstudio.app.domain.ir.LengthUnit
import com.universaldocumentstudio.app.domain.ir.PageSize
import com.universaldocumentstudio.app.domain.render.BoundedPageCache
import com.universaldocumentstudio.app.domain.render.PageCacheKey
import com.universaldocumentstudio.app.domain.render.PageRenderLimits
import com.universaldocumentstudio.app.domain.render.RenderedImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VirtualizedPageViewerLayoutTest {

    @Test
    fun pageMetricsPreserveAspectRatioAtTheTargetWidth() {
        val metrics = computeViewerPageMetrics(
            pageSizes = listOf(
                PageSize(width = 300.0, height = 600.0, unit = LengthUnit.PIXEL),
                PageSize(width = 800.0, height = 400.0, unit = LengthUnit.PIXEL),
            ),
            renderWidthPx = 400,
            densityDpi = 420,
            unavailableHeightPx = 140,
        )

        assertEquals(2, metrics.size)
        assertEquals(400, metrics[0].widthPx)
        assertEquals(800, metrics[0].heightPx)
        assertEquals(0, metrics[0].target?.pageIndex)
        assertEquals(400, metrics[1].widthPx)
        assertEquals(200, metrics[1].heightPx)
        assertEquals(1, metrics[1].target?.pageIndex)
        assertFalse(metrics.any { it.sizeUnavailable || it.exceedsRenderLimit })
    }

    @Test
    fun unknownPageSizeBecomesAnExplicitUnavailablePlaceholder() {
        val metrics = computeViewerPageMetrics(
            pageSizes = listOf(PageSize(width = 100.0, height = 200.0, unit = LengthUnit.UNKNOWN)),
            renderWidthPx = 360,
            densityDpi = 420,
            unavailableHeightPx = 120,
        )

        val metric = metrics.single()
        assertTrue(metric.sizeUnavailable)
        assertNull(metric.target)
        assertEquals(360, metric.widthPx)
        assertEquals(120, metric.heightPx)
        assertFalse(metric.exceedsRenderLimit)
    }

    @Test
    fun pagesBeyondRenderLimitsHaveNoRenderTarget() {
        val metrics = computeViewerPageMetrics(
            pageSizes = listOf(
                PageSize(width = 300.0, height = 600.0, unit = LengthUnit.PIXEL),
                PageSize(width = 800.0, height = 400.0, unit = LengthUnit.PIXEL),
            ),
            renderWidthPx = 400,
            densityDpi = 420,
            unavailableHeightPx = 120,
            limits = PageRenderLimits(
                maxWidthPx = 400,
                maxHeightPx = 400,
                maxPixels = 160_000L,
            ),
        )

        assertTrue(metrics[0].exceedsRenderLimit)
        assertNull(metrics[0].target)
        assertEquals(800, metrics[0].heightPx)
        assertNotNull(metrics[1].target)
        assertFalse(metrics[1].exceedsRenderLimit)
    }

    @Test
    fun renderWidthScalesWithZoomAndNeverDropsBelowOnePixel() {
        assertEquals(600, viewerRenderWidthPx(viewportWidthPx = 400, zoom = 1.5f))
        assertEquals(200, viewerRenderWidthPx(viewportWidthPx = 400, zoom = 0.5f))
        assertEquals(1, viewerRenderWidthPx(viewportWidthPx = 1, zoom = 0.25f))
    }

    @Test
    fun releasingTheViewerCacheClosesRetainedRasters() {
        var released = 0
        val cache = BoundedPageCache(maxBytes = 1_024L, onEvicted = {})
        val image = object : RenderedImage {
            override val widthPx: Int = 10
            override val heightPx: Int = 20
            override val byteSize: Int = 800
            override fun close() {
                released += 1
            }
        }
        cache.put(PageCacheKey(pageIndex = 0, scaleBucket = 400), image)

        releasePageCache(cache)

        assertEquals(0, cache.size)
        assertEquals(1, released)
    }
}
