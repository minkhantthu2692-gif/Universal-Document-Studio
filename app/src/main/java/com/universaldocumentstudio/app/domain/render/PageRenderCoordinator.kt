package com.universaldocumentstudio.app.domain.render

import java.io.File
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * One page to render in the current virtualized window. The target size comes from the Document IR
 * page size at the current scale, not from the renderer.
 */
data class PageRenderTarget(
    val pageIndex: Int,
    val widthPx: Int,
    val heightPx: Int,
) {
    init {
        require(pageIndex >= 0) { "pageIndex must be non-negative" }
        require(widthPx > 0) { "widthPx must be positive" }
        require(heightPx > 0) { "heightPx must be positive" }
    }
}

/** Immutable result of rendering one virtualized window. */
data class PageRenderWindow(
    val scaleBucket: Int,
    val results: Map<Int, PageRenderResult>,
) {
    fun result(pageIndex: Int): PageRenderResult? = results[pageIndex]

    fun image(pageIndex: Int): RenderedImage? =
        (results[pageIndex] as? PageRenderResult.Success)?.page?.image
}

/**
 * Renders a bounded window of pages through a replaceable [PageRenderer] backed by a [BoundedPageCache].
 *
 * Rendering runs on [ioDispatcher], never on the calling/UI thread. Cached pages are returned without
 * re-rendering, failures and unsupported outcomes are never cached, and coroutine cancellation is
 * propagated instead of being reported as a page failure.
 *
 * The cache owns cached rasters; a caller must not close images returned from [PageRenderWindow] while
 * they may still be needed. Call [clearCache] on teardown to release retained memory.
 */
class PageRenderCoordinator(
    private val renderer: PageRenderer,
    private val cache: BoundedPageCache,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    val rendererId: String get() = renderer.rendererId

    suspend fun renderWindow(
        sourceFile: File,
        targets: List<PageRenderTarget>,
        scaleBucket: Int,
        password: String? = null,
    ): PageRenderWindow = withContext(ioDispatcher) {
        require(scaleBucket >= 0) { "scaleBucket must be non-negative" }
        val results = LinkedHashMap<Int, PageRenderResult>(targets.size)
        for (target in targets) {
            coroutineContext.ensureActive()
            val key = PageCacheKey(target.pageIndex, scaleBucket)
            val cached = cache.get(key)
            if (cached != null) {
                results[target.pageIndex] = PageRenderResult.Success(
                    RenderedPage(target.pageIndex, cached),
                )
                continue
            }
            val result = try {
                renderer.render(
                    PageRenderRequest(
                        sourceFile = sourceFile,
                        pageIndex = target.pageIndex,
                        targetWidthPx = target.widthPx,
                        targetHeightPx = target.heightPx,
                        password = password,
                    ),
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                PageRenderResult.Failure(
                    PageRenderFailureReason.RENDER_FAILED,
                    error.javaClass.simpleName,
                )
            }
            if (result is PageRenderResult.Success) {
                cache.put(key, result.page.image)
            }
            results[target.pageIndex] = result
        }
        PageRenderWindow(scaleBucket, results)
    }

    fun cachedImage(pageIndex: Int, scaleBucket: Int): RenderedImage? =
        cache.get(PageCacheKey(pageIndex, scaleBucket))

    fun clearCache() = cache.clear()

    val cachedPageCount: Int get() = cache.size

    val cachedBytes: Long get() = cache.totalBytes
}
