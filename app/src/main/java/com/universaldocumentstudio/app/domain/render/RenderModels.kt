package com.universaldocumentstudio.app.domain.render

import java.io.File

/**
 * A raster produced by a [PageRenderer].
 *
 * The contract is deliberately Compose- and Android-free so rendering can be faked on the host JVM.
 * Implementations own the backing memory; [close] releases it. Callers must never use an image after
 * it has been closed or evicted from a cache.
 */
interface RenderedImage {
    val widthPx: Int
    val heightPx: Int

    /** Approximate retained bytes, used for memory-aware cache budgeting. */
    val byteSize: Int

    /** Releases the backing raster. Implementations must tolerate repeated calls. */
    fun close()
}

/** Why a source page cannot be rendered for the current build. */
enum class PageRenderUnsupportedReason {
    /** No renderer is installed for the requested source or API tier. */
    RENDERER_UNAVAILABLE,

    /** The source format has no raster source renderer (for example DOCX/PPTX/OCR pages). */
    SOURCE_TYPE_UNSUPPORTED,

    /** The requested page index is outside the source document. */
    PAGE_OUT_OF_RANGE,
}

/** Why a render attempt failed. These are engine failures, not content claims. */
enum class PageRenderFailureReason {
    SOURCE_NOT_FOUND,
    EMPTY_DOCUMENT,
    IO_ERROR,
    CORRUPT_OR_INVALID,
    PASSWORD_REQUIRED,
    PASSWORD_INVALID,
    RENDER_LIMIT_EXCEEDED,
    RENDER_FAILED,
    UNKNOWN,
}

/** How much raster a single page render may allocate. */
data class PageRenderLimits(
    val maxWidthPx: Int = 8_192,
    val maxHeightPx: Int = 8_192,
    val maxPixels: Long = 16_000_000L,
) {
    init {
        require(maxWidthPx > 0) { "maxWidthPx must be positive" }
        require(maxHeightPx > 0) { "maxHeightPx must be positive" }
        require(maxPixels > 0) { "maxPixels must be positive" }
    }

    fun permits(widthPx: Int, heightPx: Int): Boolean =
        widthPx in 1..maxWidthPx &&
            heightPx in 1..maxHeightPx &&
            widthPx.toLong() * heightPx.toLong() <= maxPixels
}

/**
 * One page render request. The target size is chosen by the caller from the Document IR page size
 * and the current view scale; the renderer never guesses a size.
 */
data class PageRenderRequest(
    val sourceFile: File,
    val pageIndex: Int,
    val targetWidthPx: Int,
    val targetHeightPx: Int,
    val password: String? = null,
) {
    init {
        require(pageIndex >= 0) { "pageIndex must be non-negative" }
        require(targetWidthPx > 0) { "targetWidthPx must be positive" }
        require(targetHeightPx > 0) { "targetHeightPx must be positive" }
    }
}

data class RenderedPage(
    val pageIndex: Int,
    val image: RenderedImage,
) {
    init {
        require(pageIndex >= 0) { "pageIndex must be non-negative" }
    }
}

sealed interface PageRenderResult {
    data class Success(val page: RenderedPage) : PageRenderResult

    data class Unsupported(
        val reason: PageRenderUnsupportedReason,
        val detail: String? = null,
    ) : PageRenderResult

    data class Failure(
        val reason: PageRenderFailureReason,
        val detail: String? = null,
    ) : PageRenderResult
}

/**
 * Replaceable source-page rasterizer.
 *
 * Implementations must run off the main thread (or be called from an IO-dispatched coordinator),
 * enforce their own pixel caps, propagate coroutine cancellation and return typed outcomes instead of
 * inventing content or dimensions.
 */
interface PageRenderer {
    val rendererId: String

    suspend fun render(request: PageRenderRequest): PageRenderResult
}

/**
 * Renderer used when no real source rasterizer is available. It always reports a typed unsupported
 * outcome so callers show an honest placeholder instead of an empty or fabricated page.
 */
class UnsupportedPageRenderer(
    private val reason: PageRenderUnsupportedReason = PageRenderUnsupportedReason.RENDERER_UNAVAILABLE,
    private val detail: String? = null,
) : PageRenderer {
    override val rendererId: String = "unsupported-page-renderer"

    override suspend fun render(request: PageRenderRequest): PageRenderResult =
        PageRenderResult.Unsupported(reason, detail)
}
