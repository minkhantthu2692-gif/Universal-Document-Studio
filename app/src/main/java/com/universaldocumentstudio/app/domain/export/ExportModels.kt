package com.universaldocumentstudio.app.domain.export

import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.ElementType

/** Export formats implemented by the studio. Later P4 tasks extend this enum. */
enum class ExportFormat {
    PDF,
    DOCX,
    PPTX,
    HTML,
    MARKDOWN,
}

/** Engine-level export failures. Content that cannot be represented is reported in [ExportReport]. */
enum class ExportFailureReason {
    INVALID_DOCUMENT,
    EMPTY_DOCUMENT,
    PAGE_LIMIT_EXCEEDED,
    ELEMENT_LIMIT_EXCEEDED,
    OUTPUT_TOO_LARGE,
    OUTPUT_VALIDATION_FAILED,
    EXPORT_FAILED,
}

/** Categories of conversion loss or approximation recorded in an [ExportReport]. */
enum class ExportNoticeKind {
    FONT_SUBSTITUTED,
    UNSUPPORTED_GLYPH,
    UNSUPPORTED_ELEMENT,
    UNSUPPORTED_SHAPE,
    UNSUPPORTED_CHART,
    UNSUPPORTED_HYPERLINK,
    UNSUPPORTED_ANNOTATION,
    MISSING_ASSET,
    ASSET_LIMIT_EXCEEDED,
    LAYOUT_APPROXIMATION,
}

/**
 * One auditable loss, substitution or approximation found during export.
 *
 * [detail] carries counts, enum names or font names only and must not include private document
 * text. [elementId] links the notice to the IR element when applicable.
 */
data class ExportNotice(
    val kind: ExportNoticeKind,
    val elementId: String? = null,
    val detail: String? = null,
)

/**
 * Honest export outcome report.
 *
 * [exportedElementCounts] counts elements that produced output; unsupported or missing content
 * is listed in [notices] and is never silently presented as exported. Use
 * [fidelityReport] with the source document for the P4.5 cross-format converted/approximated/
 * preserved-only/lost breakdown.
 */
data class ExportReport(
    val format: ExportFormat,
    val pageCount: Int,
    val exportedElementCount: Int,
    val exportedElementCounts: Map<ElementType, Int> = emptyMap(),
    val notices: List<ExportNotice> = emptyList(),
    val outputByteCount: Int = 0,
    val outputValidated: Boolean = false,
) {
    val unsupportedElementCount: Int
        get() = notices.count { notice ->
            notice.kind != ExportNoticeKind.LAYOUT_APPROXIMATION &&
                notice.kind != ExportNoticeKind.FONT_SUBSTITUTED &&
                notice.kind != ExportNoticeKind.UNSUPPORTED_GLYPH
        }
}

/**
 * Decoded raster supplied by a caller for embedding in an export.
 *
 * The exporter is format-neutral and Compose-free; image decoding from app-private assets stays
 * with the caller/Android layer. Pixels are non-premultiplied ARGB.
 */
class ExportedImage(
    val widthPx: Int,
    val heightPx: Int,
    val argbPixels: IntArray,
) {
    init {
        require(widthPx > 0) { "widthPx must be positive" }
        require(heightPx > 0) { "heightPx must be positive" }
        require(argbPixels.size.toLong() == widthPx.toLong() * heightPx.toLong()) {
            "argbPixels size must equal widthPx * heightPx"
        }
    }
}

/** Limits applied before or during PDF export to keep memory and output bounded. */
data class PdfExportLimits(
    val maxPages: Int = 1_000,
    val maxElements: Int = 100_000,
    val maxImagePixels: Long = 16_000_000L,
    val maxOutputBytes: Int = 64 * 1024 * 1024,
    val maxPageDimensionPt: Double = 14_400.0,
    val defaultPageWidthPt: Double = 595.28,
    val defaultPageHeightPt: Double = 841.89,
    val marginPt: Double = 48.0,
) {
    init {
        require(maxPages > 0) { "maxPages must be positive" }
        require(maxElements > 0) { "maxElements must be positive" }
        require(maxImagePixels > 0L) { "maxImagePixels must be positive" }
        require(maxOutputBytes > 0) { "maxOutputBytes must be positive" }
        require(maxPageDimensionPt > 0.0) { "maxPageDimensionPt must be positive" }
        require(defaultPageWidthPt > 0.0) { "defaultPageWidthPt must be positive" }
        require(defaultPageHeightPt > 0.0) { "defaultPageHeightPt must be positive" }
        require(marginPt >= 0.0) { "marginPt must be non-negative" }
    }
}

/**
 * Request to export one validated Document IR document to PDF.
 *
 * [images] supplies decoded rasters keyed by [com.universaldocumentstudio.app.domain.ir.DocumentAsset.id].
 * An element that references an asset not present in this map is reported as a missing asset; the
 * exporter never invents image data or decodes files itself.
 */
data class PdfExportRequest(
    val document: DocumentIr,
    val images: Map<String, ExportedImage> = emptyMap(),
)

sealed interface PdfExportResult {
    data class Success(
        val pdfBytes: ByteArray,
        val report: ExportReport,
    ) : PdfExportResult

    data class Failure(
        val reason: ExportFailureReason,
        val detail: String? = null,
        val report: ExportReport? = null,
    ) : PdfExportResult
}

/** Replaceable, Compose-free PDF export boundary. Implementations must not block the caller's UI. */
interface PdfExporter {
    suspend fun export(request: PdfExportRequest): PdfExportResult
}

/** Limits applied before or during DOCX export to keep memory and output bounded. */
data class DocxExportLimits(
    val maxElements: Int = 100_000,
    val maxOutputBytes: Int = 64 * 1024 * 1024,
    val maxImagePixels: Long = 16_000_000L,
    val maxImages: Int = 2_000,
    val maxTableRows: Int = 10_000,
    val maxTableCells: Int = 100_000,
) {
    init {
        require(maxElements > 0) { "maxElements must be positive" }
        require(maxOutputBytes > 0) { "maxOutputBytes must be positive" }
        require(maxImagePixels > 0L) { "maxImagePixels must be positive" }
        require(maxImages > 0) { "maxImages must be positive" }
        require(maxTableRows > 0) { "maxTableRows must be positive" }
        require(maxTableCells > 0) { "maxTableCells must be positive" }
    }
}

/** Request to export one validated Document IR document to DOCX OOXML. */
data class DocxExportRequest(
    val document: DocumentIr,
    val images: Map<String, ExportedImage> = emptyMap(),
)

sealed interface DocxExportResult {
    data class Success(
        val docxBytes: ByteArray,
        val report: ExportReport,
    ) : DocxExportResult

    data class Failure(
        val reason: ExportFailureReason,
        val detail: String? = null,
        val report: ExportReport? = null,
    ) : DocxExportResult
}

/** Replaceable, Compose-free DOCX export boundary. Implementations must not block the caller's UI. */
interface DocxExporter {
    suspend fun export(request: DocxExportRequest): DocxExportResult
}

/** Limits applied before or during PPTX export to keep memory and output bounded. */
data class PptxExportLimits(
    val maxSlides: Int = 1_000,
    val maxElements: Int = 100_000,
    val maxOutputBytes: Int = 64 * 1024 * 1024,
    val maxImagePixels: Long = 16_000_000L,
    val maxImages: Int = 2_000,
    val maxTableRows: Int = 10_000,
    val maxTableCells: Int = 100_000,
    val maxSlideDimensionPt: Double = 4_032.0,
    val defaultSlideWidthPt: Double = 960.0,
    val defaultSlideHeightPt: Double = 540.0,
    val marginPt: Double = 48.0,
) {
    init {
        require(maxSlides > 0) { "maxSlides must be positive" }
        require(maxElements > 0) { "maxElements must be positive" }
        require(maxOutputBytes > 0) { "maxOutputBytes must be positive" }
        require(maxImagePixels > 0L) { "maxImagePixels must be positive" }
        require(maxImages > 0) { "maxImages must be positive" }
        require(maxTableRows > 0) { "maxTableRows must be positive" }
        require(maxTableCells > 0) { "maxTableCells must be positive" }
        require(maxSlideDimensionPt > 0.0) { "maxSlideDimensionPt must be positive" }
        require(defaultSlideWidthPt > 0.0) { "defaultSlideWidthPt must be positive" }
        require(defaultSlideHeightPt > 0.0) { "defaultSlideHeightPt must be positive" }
        require(marginPt >= 0.0) { "marginPt must be non-negative" }
    }
}

/**
 * Request to export one validated Document IR document to PPTX PresentationML.
 *
 * [images] supplies decoded rasters keyed by [com.universaldocumentstudio.app.domain.ir.DocumentAsset.id].
 * Missing assets are reported and skipped; the exporter never invents image data or decodes files.
 */
data class PptxExportRequest(
    val document: DocumentIr,
    val images: Map<String, ExportedImage> = emptyMap(),
)

sealed interface PptxExportResult {
    data class Success(
        val pptxBytes: ByteArray,
        val report: ExportReport,
    ) : PptxExportResult

    data class Failure(
        val reason: ExportFailureReason,
        val detail: String? = null,
        val report: ExportReport? = null,
    ) : PptxExportResult
}

/** Replaceable, Compose-free PPTX export boundary. Implementations must not block the caller's UI. */
interface PptxExporter {
    suspend fun export(request: PptxExportRequest): PptxExportResult
}

/** Limits applied before or during HTML export to keep memory and output bounded. */
data class HtmlExportLimits(
    val maxElements: Int = 100_000,
    val maxOutputBytes: Int = 64 * 1024 * 1024,
    val maxImagePixels: Long = 16_000_000L,
    val maxImages: Int = 2_000,
    val maxTableRows: Int = 10_000,
    val maxTableCells: Int = 100_000,
) {
    init {
        require(maxElements > 0) { "maxElements must be positive" }
        require(maxOutputBytes > 0) { "maxOutputBytes must be positive" }
        require(maxImagePixels > 0L) { "maxImagePixels must be positive" }
        require(maxImages > 0) { "maxImages must be positive" }
        require(maxTableRows > 0) { "maxTableRows must be positive" }
        require(maxTableCells > 0) { "maxTableCells must be positive" }
    }
}

/**
 * Request to export one validated Document IR document to semantic HTML.
 *
 * [images] supplies decoded rasters keyed by [com.universaldocumentstudio.app.domain.ir.DocumentAsset.id].
 * Embedded images are encoded as bounded PNG data URIs; missing assets are reported and skipped.
 */
data class HtmlExportRequest(
    val document: DocumentIr,
    val images: Map<String, ExportedImage> = emptyMap(),
)

sealed interface HtmlExportResult {
    data class Success(
        val htmlBytes: ByteArray,
        val report: ExportReport,
    ) : HtmlExportResult

    data class Failure(
        val reason: ExportFailureReason,
        val detail: String? = null,
        val report: ExportReport? = null,
    ) : HtmlExportResult
}

/** Replaceable, Compose-free HTML export boundary. Implementations must not block the caller's UI. */
interface HtmlExporter {
    suspend fun export(request: HtmlExportRequest): HtmlExportResult
}

/** Limits applied before or during Markdown export to keep memory and output bounded. */
data class MarkdownExportLimits(
    val maxElements: Int = 100_000,
    val maxOutputBytes: Int = 64 * 1024 * 1024,
    val maxImagePixels: Long = 16_000_000L,
    val maxImages: Int = 2_000,
    val maxTableRows: Int = 10_000,
    val maxTableCells: Int = 100_000,
) {
    init {
        require(maxElements > 0) { "maxElements must be positive" }
        require(maxOutputBytes > 0) { "maxOutputBytes must be positive" }
        require(maxImagePixels > 0L) { "maxImagePixels must be positive" }
        require(maxImages > 0) { "maxImages must be positive" }
        require(maxTableRows > 0) { "maxTableRows must be positive" }
        require(maxTableCells > 0) { "maxTableCells must be positive" }
    }
}

/**
 * Request to export one validated Document IR document to Markdown.
 *
 * [images] supplies decoded rasters keyed by [com.universaldocumentstudio.app.domain.ir.DocumentAsset.id].
 * Embedded images are encoded as bounded PNG data URIs; missing assets are reported and skipped.
 */
data class MarkdownExportRequest(
    val document: DocumentIr,
    val images: Map<String, ExportedImage> = emptyMap(),
)

sealed interface MarkdownExportResult {
    data class Success(
        val markdownBytes: ByteArray,
        val report: ExportReport,
    ) : MarkdownExportResult

    data class Failure(
        val reason: ExportFailureReason,
        val detail: String? = null,
        val report: ExportReport? = null,
    ) : MarkdownExportResult
}

/** Replaceable, Compose-free Markdown export boundary. Implementations must not block the caller's UI. */
interface MarkdownExporter {
    suspend fun export(request: MarkdownExportRequest): MarkdownExportResult
}
