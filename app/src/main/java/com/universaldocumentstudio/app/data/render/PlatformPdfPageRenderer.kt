package com.universaldocumentstudio.app.data.render

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import com.universaldocumentstudio.app.domain.render.PageRenderFailureReason
import com.universaldocumentstudio.app.domain.render.PageRenderLimits
import com.universaldocumentstudio.app.domain.render.PageRenderRequest
import com.universaldocumentstudio.app.domain.render.PageRenderResult
import com.universaldocumentstudio.app.domain.render.PageRenderUnsupportedReason
import com.universaldocumentstudio.app.domain.render.PageRenderer
import com.universaldocumentstudio.app.domain.render.RenderedPage
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Source-page rasterizer backed by the platform `android.graphics.pdf.PdfRenderer`.
 *
 * Rendering (not text extraction) is available on every supported API level, so this renderer uses
 * the base platform API for API 26+. It opens the document and exactly one page per call, renders
 * into an owned bitmap, and closes the page/renderer and file descriptor in `finally`. Work runs on
 * [ioDispatcher]; cancellation is propagated. Password-protected files are reported as typed
 * outcomes because this renderer does not retain passwords.
 *
 * Opening the document per call trades throughput for simple, leak-resistant ownership. A future
 * session-based renderer can keep one `PdfRenderer` open behind a bounded cache without changing the
 * domain contract.
 */
class PlatformPdfPageRenderer(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val limits: PageRenderLimits = PageRenderLimits(),
) : PageRenderer {
    override val rendererId: String = "platform-pdf-page-renderer"

    override suspend fun render(request: PageRenderRequest): PageRenderResult =
        withContext(ioDispatcher) { renderOnBackground(request) }

    @Suppress("DEPRECATION")
    private suspend fun renderOnBackground(request: PageRenderRequest): PageRenderResult {
        val file = request.sourceFile
        if (!file.exists() || !file.isFile) {
            return PageRenderResult.Failure(PageRenderFailureReason.SOURCE_NOT_FOUND, "source-not-found")
        }
        if (file.length() == 0L) {
            return PageRenderResult.Failure(PageRenderFailureReason.EMPTY_DOCUMENT)
        }
        if (!limits.permits(request.targetWidthPx, request.targetHeightPx)) {
            return PageRenderResult.Failure(
                PageRenderFailureReason.RENDER_LIMIT_EXCEEDED,
                "render-target-too-large",
            )
        }

        val descriptor = try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        } catch (notFound: FileNotFoundException) {
            return PageRenderResult.Failure(
                PageRenderFailureReason.SOURCE_NOT_FOUND,
                notFound.javaClass.simpleName,
            )
        } catch (denied: SecurityException) {
            return PageRenderResult.Failure(
                PageRenderFailureReason.IO_ERROR,
                denied.javaClass.simpleName,
            )
        } catch (io: IOException) {
            return PageRenderResult.Failure(
                PageRenderFailureReason.IO_ERROR,
                io.javaClass.simpleName,
            )
        }

        return try {
            val renderer = try {
                PdfRenderer(descriptor)
            } catch (security: SecurityException) {
                return passwordFailure(request)
            } catch (io: IOException) {
                return PageRenderResult.Failure(
                    PageRenderFailureReason.CORRUPT_OR_INVALID,
                    io.javaClass.simpleName,
                )
            } catch (illegal: IllegalArgumentException) {
                return PageRenderResult.Failure(
                    PageRenderFailureReason.CORRUPT_OR_INVALID,
                    illegal.javaClass.simpleName,
                )
            }

            renderer.use { pdf ->
                coroutineContext.ensureActive()
                if (request.pageIndex >= pdf.pageCount) {
                    PageRenderResult.Unsupported(
                        PageRenderUnsupportedReason.PAGE_OUT_OF_RANGE,
                        "page-index=${request.pageIndex};page-count=${pdf.pageCount}",
                    )
                } else {
                    try {
                        pdf.openPage(request.pageIndex).use { page ->
                            renderPage(page, request)
                        }
                    } catch (io: IOException) {
                        PageRenderResult.Failure(
                            PageRenderFailureReason.CORRUPT_OR_INVALID,
                            io.javaClass.simpleName,
                        )
                    }
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (security: SecurityException) {
            passwordFailure(request)
        } catch (io: IOException) {
            PageRenderResult.Failure(
                PageRenderFailureReason.CORRUPT_OR_INVALID,
                io.javaClass.simpleName,
            )
        } catch (error: Exception) {
            PageRenderResult.Failure(
                PageRenderFailureReason.RENDER_FAILED,
                error.javaClass.simpleName,
            )
        } finally {
            runCatching { descriptor.close() }
        }
    }

    private suspend fun renderPage(
        page: PdfRenderer.Page,
        request: PageRenderRequest,
    ): PageRenderResult {
        if (page.width <= 0 || page.height <= 0) {
            return PageRenderResult.Failure(
                PageRenderFailureReason.CORRUPT_OR_INVALID,
                "invalid-page-size",
            )
        }
        val bitmap = try {
            createBitmap(request.targetWidthPx, request.targetHeightPx, Bitmap.Config.ARGB_8888)
        } catch (outOfMemory: OutOfMemoryError) {
            return PageRenderResult.Failure(
                PageRenderFailureReason.RENDER_LIMIT_EXCEEDED,
                "bitmap-allocation-failed",
            )
        } catch (illegal: IllegalArgumentException) {
            return PageRenderResult.Failure(
                PageRenderFailureReason.RENDER_LIMIT_EXCEEDED,
                illegal.javaClass.simpleName,
            )
        }

        return try {
            bitmap.eraseColor(Color.WHITE)
            coroutineContext.ensureActive()
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            coroutineContext.ensureActive()
            PageRenderResult.Success(
                RenderedPage(request.pageIndex, AndroidRenderedImage(bitmap)),
            )
        } catch (cancel: CancellationException) {
            if (!bitmap.isRecycled) bitmap.recycle()
            throw cancel
        } catch (error: Exception) {
            if (!bitmap.isRecycled) bitmap.recycle()
            PageRenderResult.Failure(
                PageRenderFailureReason.RENDER_FAILED,
                error.javaClass.simpleName,
            )
        }
    }

    private fun passwordFailure(request: PageRenderRequest): PageRenderResult =
        if (request.password.isNullOrEmpty()) {
            PageRenderResult.Failure(PageRenderFailureReason.PASSWORD_REQUIRED)
        } else {
            PageRenderResult.Failure(PageRenderFailureReason.PASSWORD_INVALID)
        }
}
