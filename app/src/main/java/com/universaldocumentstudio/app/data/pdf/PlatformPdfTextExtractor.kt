package com.universaldocumentstudio.app.data.pdf

import android.graphics.RectF
import android.graphics.pdf.LoadParams
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.PdfRendererPreV
import android.graphics.pdf.models.selection.SelectionBoundary
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.ext.SdkExtensions
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresExtension
import com.universaldocumentstudio.app.domain.pdf.PdfExtractionMethod
import com.universaldocumentstudio.app.domain.pdf.PdfFailureReason
import com.universaldocumentstudio.app.domain.pdf.PdfPageSize
import com.universaldocumentstudio.app.domain.pdf.PdfPageText
import com.universaldocumentstudio.app.domain.pdf.PdfRect
import com.universaldocumentstudio.app.domain.pdf.PdfSourceMapping
import com.universaldocumentstudio.app.domain.pdf.PdfTextDocument
import com.universaldocumentstudio.app.domain.pdf.PdfTextExtractionRequest
import com.universaldocumentstudio.app.domain.pdf.PdfTextExtractionResult
import com.universaldocumentstudio.app.domain.pdf.PdfTextExtractor
import com.universaldocumentstudio.app.domain.pdf.PdfTextLines
import com.universaldocumentstudio.app.domain.pdf.PdfTextRun
import com.universaldocumentstudio.app.domain.pdf.PdfUnsupportedReason
import java.io.Closeable
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Platform [PdfTextExtractor] backed by `android.graphics.pdf.PdfRenderer`.
 *
 * API tiers (see ADR-0007 and ADR-0023):
 * - API 35+: rewritten `PdfRenderer` with `textContents` and `selectContent`.
 * - API 30-34: `PdfRendererPreV` when the S SDK extension is at least 13 (compile-verified only).
 * - API 26-29 (or an older extension): render-only; returns
 *   [PdfUnsupportedReason.TEXT_API_UNAVAILABLE] instead of empty text.
 *
 * The extractor opens one page at a time, closes pages/renderers defensively, bounds page and
 * per-page line work, runs on an IO dispatcher and rethrows [CancellationException] so coroutine
 * cancellation is never mistaken for a typed failure. It never logs document content or passwords.
 */
class PlatformPdfTextExtractor(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PdfTextExtractor {

    override suspend fun extract(request: PdfTextExtractionRequest): PdfTextExtractionResult =
        withContext(ioDispatcher) { extractOnBackground(request) }

    private suspend fun extractOnBackground(request: PdfTextExtractionRequest): PdfTextExtractionResult {
        val file = request.sourceFile
        if (!file.exists() || !file.isFile) {
            return PdfTextExtractionResult.Failure(PdfFailureReason.IO_ERROR, "source-not-found")
        }
        if (file.length() == 0L) {
            return PdfTextExtractionResult.Failure(PdfFailureReason.EMPTY_DOCUMENT)
        }

        val descriptor = try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        } catch (notFound: FileNotFoundException) {
            return PdfTextExtractionResult.Failure(
                PdfFailureReason.IO_ERROR,
                notFound.javaClass.simpleName,
            )
        } catch (io: IOException) {
            return PdfTextExtractionResult.Failure(
                PdfFailureReason.IO_ERROR,
                io.javaClass.simpleName,
            )
        } catch (denied: SecurityException) {
            return PdfTextExtractionResult.Failure(
                PdfFailureReason.IO_ERROR,
                denied.javaClass.simpleName,
            )
        }

        return try {
            extractFromDescriptor(descriptor, request)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (security: SecurityException) {
            if (request.password.isNullOrEmpty()) {
                PdfTextExtractionResult.Failure(
                    PdfFailureReason.PASSWORD_REQUIRED,
                    security.javaClass.simpleName,
                )
            } else {
                PdfTextExtractionResult.Failure(
                    PdfFailureReason.PASSWORD_INVALID,
                    security.javaClass.simpleName,
                )
            }
        } catch (io: IOException) {
            PdfTextExtractionResult.Failure(
                PdfFailureReason.CORRUPT_OR_INVALID,
                io.javaClass.simpleName,
            )
        } catch (failure: Exception) {
            PdfTextExtractionResult.Failure(
                PdfFailureReason.UNKNOWN,
                failure.javaClass.simpleName,
            )
        } finally {
            runCatching { descriptor.close() }
        }
    }

    private suspend fun extractFromDescriptor(
        descriptor: ParcelFileDescriptor,
        request: PdfTextExtractionRequest,
    ): PdfTextExtractionResult = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM ->
            extractModern(descriptor, request)

        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= PRE_V_MIN_EXTENSION ->
            extractPreV(descriptor, request)

        else -> extractLegacy(descriptor)
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private suspend fun extractModern(
        descriptor: ParcelFileDescriptor,
        request: PdfTextExtractionRequest,
    ): PdfTextExtractionResult =
        ModernPdfPageReader(descriptor, request.password).use { reader ->
            extractPages(reader, request)
        }

    @RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
    private suspend fun extractPreV(
        descriptor: ParcelFileDescriptor,
        request: PdfTextExtractionRequest,
    ): PdfTextExtractionResult =
        PreVPdfPageReader(descriptor, request.password).use { reader ->
            extractPages(reader, request)
        }

    @Suppress("DEPRECATION")
    private fun extractLegacy(descriptor: ParcelFileDescriptor): PdfTextExtractionResult {
        val pageCount = PdfRenderer(descriptor).use { it.pageCount }
        if (pageCount <= 0) {
            return PdfTextExtractionResult.Failure(PdfFailureReason.EMPTY_DOCUMENT)
        }
        return PdfTextExtractionResult.Unsupported(
            reason = PdfUnsupportedReason.TEXT_API_UNAVAILABLE,
            pageCount = pageCount,
        )
    }

    private suspend fun extractPages(
        reader: PdfPageReader,
        request: PdfTextExtractionRequest,
    ): PdfTextExtractionResult {
        val pageCount = reader.pageCount
        if (pageCount <= 0) {
            return PdfTextExtractionResult.Failure(PdfFailureReason.EMPTY_DOCUMENT)
        }
        val limit = min(pageCount, request.maxPages)
        val pages = ArrayList<PdfPageText>(limit)
        for (index in 0 until limit) {
            coroutineContext.ensureActive()
            when (val pageRead = reader.readPage(index, request.maxLinesPerPage)) {
                is PageRead.Text -> pages += pageRead.page
                PageRead.TextApiUnavailable -> return PdfTextExtractionResult.Unsupported(
                    reason = PdfUnsupportedReason.TEXT_API_UNAVAILABLE,
                    pageCount = pageCount,
                )
            }
        }
        return PdfTextExtractionResult.Success(
            PdfTextDocument(
                pageCount = pageCount,
                pages = pages,
                truncated = limit < pageCount || pages.any { it.truncated },
            ),
        )
    }

    private companion object {
        const val PRE_V_MIN_EXTENSION = 13
    }
}

private interface PdfPageReader : Closeable {
    val pageCount: Int

    /**
     * Reads one page. Implementations must open and close exactly one platform page per call and
     * must not retain the page after returning.
     */
    suspend fun readPage(index: Int, maxLines: Int): PageRead
}

private sealed interface PageRead {
    data class Text(val page: PdfPageText) : PageRead

    data object TextApiUnavailable : PageRead
}

@RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
private class ModernPdfPageReader(
    descriptor: ParcelFileDescriptor,
    password: String?,
) : PdfPageReader {
    private val renderer = PdfRenderer(
        descriptor,
        LoadParams.Builder().apply { password?.let { setPassword(it) } }.build(),
    )

    override val pageCount: Int get() = renderer.pageCount

    override suspend fun readPage(index: Int, maxLines: Int): PageRead {
        renderer.openPage(index).use { page ->
            val size = pageSizeOrThrow(page.width, page.height)
            val textContents = try {
                page.textContents
            } catch (unsupported: UnsupportedOperationException) {
                return PageRead.TextApiUnavailable
            }
            val rawText = textContents.joinToString(separator = "") { it.text }
            val lineResult = buildLineRuns(rawText, index, maxLines) { start, endExclusive ->
                page.selectContent(
                    SelectionBoundary(start),
                    SelectionBoundary(endExclusive),
                )?.selectedTextContents?.flatMap { it.bounds }
            }
            return PageRead.Text(
                PdfPageText(
                    pageIndex = index,
                    size = size,
                    rotationDegrees = 0,
                    runs = lineResult.runs,
                    truncated = lineResult.truncated,
                ),
            )
        }
    }

    override fun close() {
        renderer.close()
    }
}

@RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
private class PreVPdfPageReader(
    descriptor: ParcelFileDescriptor,
    password: String?,
) : PdfPageReader {
    private val renderer = PdfRendererPreV(
        descriptor,
        LoadParams.Builder().apply { password?.let { setPassword(it) } }.build(),
    )

    override val pageCount: Int get() = renderer.pageCount

    override suspend fun readPage(index: Int, maxLines: Int): PageRead {
        renderer.openPage(index).use { page ->
            val size = pageSizeOrThrow(page.width, page.height)
            val textContents = try {
                page.textContents
            } catch (unsupported: UnsupportedOperationException) {
                return PageRead.TextApiUnavailable
            }
            val rawText = textContents.joinToString(separator = "") { it.text }
            val lineResult = buildLineRuns(rawText, index, maxLines) { start, endExclusive ->
                page.selectContent(
                    SelectionBoundary(start),
                    SelectionBoundary(endExclusive),
                )?.selectedTextContents?.flatMap { it.bounds }
            }
            return PageRead.Text(
                PdfPageText(
                    pageIndex = index,
                    size = size,
                    rotationDegrees = 0,
                    runs = lineResult.runs,
                    truncated = lineResult.truncated,
                ),
            )
        }
    }

    override fun close() {
        renderer.close()
    }
}

private fun pageSizeOrThrow(width: Int, height: Int): PdfPageSize {
    if (width <= 0 || height <= 0) {
        throw IOException("invalid page size")
    }
    return PdfPageSize(width.toFloat(), height.toFloat())
}

/**
 * Splits [rawText] into non-blank lines and derives each line's bounds from [boundsProvider].
 *
 * A line whose selection fails keeps its text but gets null bounds and the honest
 * `PLATFORM_TEXT_CONTENTS` method, so missing geometry is never fabricated.
 */
private suspend fun buildLineRuns(
    rawText: String,
    pageIndex: Int,
    maxLines: Int,
    boundsProvider: (startIndex: Int, endIndexExclusive: Int) -> List<RectF>?,
): LineRunResult {
    if (rawText.isEmpty()) return LineRunResult(emptyList(), truncated = false)
    val split = PdfTextLines.splitBounded(rawText, maxLines)
    val runs = split.lines.map { line ->
        coroutineContext.ensureActive()
        val rects = try {
            boundsProvider(line.startIndex, line.endIndexExclusive)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (unused: Exception) {
            null
        }
        val bounds = unionOf(rects)
        PdfTextRun(
            text = line.text,
            bounds = bounds,
            mapping = PdfSourceMapping(
                pageIndex = pageIndex,
                pagePart = pagePart(pageIndex),
                method = if (bounds != null) {
                    PdfExtractionMethod.PLATFORM_SELECTION
                } else {
                    PdfExtractionMethod.PLATFORM_TEXT_CONTENTS
                },
            ),
        )
    }
    return LineRunResult(runs, truncated = split.truncated)
}

private data class LineRunResult(
    val runs: List<PdfTextRun>,
    val truncated: Boolean,
)

private fun pagePart(pageIndex: Int): String = "page:$pageIndex"

private fun unionOf(rects: List<RectF>?): PdfRect? {
    if (rects.isNullOrEmpty()) return null
    var left = Float.POSITIVE_INFINITY
    var top = Float.POSITIVE_INFINITY
    var right = Float.NEGATIVE_INFINITY
    var bottom = Float.NEGATIVE_INFINITY
    var any = false
    for (rect in rects) {
        if (!rect.left.isFinite() || !rect.top.isFinite() ||
            !rect.right.isFinite() || !rect.bottom.isFinite()
        ) {
            continue
        }
        left = min(left, rect.left)
        top = min(top, rect.top)
        right = max(right, rect.right)
        bottom = max(bottom, rect.bottom)
        any = true
    }
    if (!any || right < left || bottom < top) return null
    return PdfRect(left, top, right, bottom)
}
