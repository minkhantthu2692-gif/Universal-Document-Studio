package com.universaldocumentstudio.app.data.export

import com.universaldocumentstudio.app.domain.editor.ChartPreview
import com.universaldocumentstudio.app.domain.editor.EditableChart
import com.universaldocumentstudio.app.domain.editor.EditableChartSeries
import com.universaldocumentstudio.app.domain.editor.chartPreview
import com.universaldocumentstudio.app.domain.export.ExportFailureReason
import com.universaldocumentstudio.app.domain.export.ExportFormat
import com.universaldocumentstudio.app.domain.export.ExportNotice
import com.universaldocumentstudio.app.domain.export.ExportNoticeKind
import com.universaldocumentstudio.app.domain.export.ExportReport
import com.universaldocumentstudio.app.domain.export.ExportedImage
import com.universaldocumentstudio.app.domain.export.PdfExportLimits
import com.universaldocumentstudio.app.domain.export.PdfExportRequest
import com.universaldocumentstudio.app.domain.export.PdfExportResult
import com.universaldocumentstudio.app.domain.export.PdfExporter
import com.universaldocumentstudio.app.domain.ir.Bounds
import com.universaldocumentstudio.app.domain.ir.ChartKind
import com.universaldocumentstudio.app.domain.ir.ChartPayload
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.DocumentIrValidator
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.ImageFit
import com.universaldocumentstudio.app.domain.ir.LengthUnit
import com.universaldocumentstudio.app.domain.ir.ListItem
import com.universaldocumentstudio.app.domain.ir.PageSize
import com.universaldocumentstudio.app.domain.ir.ShapeKind
import com.universaldocumentstudio.app.domain.ir.ShapePayload
import com.universaldocumentstudio.app.domain.ir.TableCell
import com.universaldocumentstudio.app.domain.ir.TablePayload
import com.universaldocumentstudio.app.domain.ir.TableRow
import com.universaldocumentstudio.app.domain.ir.TextAlignment
import com.universaldocumentstudio.app.domain.ir.TextDirection
import com.universaldocumentstudio.app.domain.ir.TextPayload
import com.universaldocumentstudio.app.domain.ir.TextRun
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Pure-Kotlin PDF 1.4 exporter for Document IR v2.
 *
 * The engine renders flow sections onto paginated A4/IR-sized pages and fixed pages at their source
 * bounds. It uses base-14 Helvetica fonts and WinAnsi text, base vector shapes/tables/charts and
 * caller-supplied raster images. Unsupported or approximated content is reported in
 * [ExportReport.notices]; nothing is silently dropped or invented. Output is checked by
 * [PdfOutputValidator] before returning success.
 */
class PdfExportEngine(
    private val workDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val limits: PdfExportLimits = PdfExportLimits(),
) : PdfExporter {
    override suspend fun export(request: PdfExportRequest): PdfExportResult = withContext(workDispatcher) {
        ensureActive()
        val document = request.document
        val validationIssues = DocumentIrValidator.validate(document)
        if (validationIssues.isNotEmpty()) {
            val issue = validationIssues.first()
            return@withContext PdfExportResult.Failure(
                reason = ExportFailureReason.INVALID_DOCUMENT,
                detail = "${issue.path}: ${issue.message}",
            )
        }
        val totalElements = document.pages.sumOf { it.elements.size } + document.sections.sumOf { it.elements.size }
        if (totalElements > limits.maxElements) {
            return@withContext PdfExportResult.Failure(
                reason = ExportFailureReason.ELEMENT_LIMIT_EXCEEDED,
                detail = "element count $totalElements exceeds ${limits.maxElements}",
            )
        }
        if (document.pages.isEmpty() && totalElements == 0) {
            return@withContext PdfExportResult.Failure(
                reason = ExportFailureReason.EMPTY_DOCUMENT,
                detail = "document has no pages or section elements",
            )
        }
        val builder = PdfLayoutBuilder(document, request.images, limits)
        try {
            builder.render()
            currentCoroutineContext().ensureActive()
            val bytes = builder.buildBytes()
            if (bytes.size > limits.maxOutputBytes) {
                return@withContext PdfExportResult.Failure(
                    reason = ExportFailureReason.OUTPUT_TOO_LARGE,
                    detail = "PDF output ${bytes.size} bytes exceeds ${limits.maxOutputBytes}",
                    report = builder.report(bytes.size, outputValidated = false),
                )
            }
            val outputIssues = PdfOutputValidator.validate(bytes, expectedPageCount = builder.pages.size)
            val report = builder.report(bytes.size, outputValidated = outputIssues.isEmpty())
            if (outputIssues.isNotEmpty()) {
                PdfExportResult.Failure(
                    reason = ExportFailureReason.OUTPUT_VALIDATION_FAILED,
                    detail = outputIssues.first(),
                    report = report,
                )
            } else {
                PdfExportResult.Success(bytes, report)
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (limit: PdfExportLimitException) {
            PdfExportResult.Failure(limit.reason, limit.message, builder.report(0, outputValidated = false))
        } catch (error: Exception) {
            PdfExportResult.Failure(
                reason = ExportFailureReason.EXPORT_FAILED,
                detail = error.javaClass.simpleName,
                report = builder.report(0, outputValidated = false),
            )
        }
    }
}

private class PdfExportLimitException(
    val reason: ExportFailureReason,
    message: String,
) : Exception(message)

private data class PageSizePt(val width: Double, val height: Double)

private data class LayoutRect(val left: Double, val top: Double, val width: Double, val height: Double) {
    val right: Double get() = left + width
    val bottom: Double get() = top + height
}

private data class TextStyle(
    val font: PdfFont,
    val sizePt: Double,
    val colorArgb: Long,
    val alignment: TextAlignment,
)

private class PdfPageCanvas(
    val width: Double,
    val height: Double,
    backgroundArgb: Long?,
) {
    val operations = StringBuilder()
    val resourceImages = LinkedHashMap<String, ExportedImage>()

    init {
        if (backgroundArgb != null) {
            fillRect(0.0, 0.0, width, height, backgroundArgb)
        }
    }

    fun fillRect(left: Double, top: Double, rectWidth: Double, rectHeight: Double, colorArgb: Long) {
        if (rectWidth <= 0.0 || rectHeight <= 0.0) return
        val (r, g, b) = PdfDocumentWriter.pdfRgb(colorArgb)
        operations.append("q $r $g $b rg ")
        operations.append("${num(left)} ${num(height - top - rectHeight)} ${num(rectWidth)} ${num(rectHeight)} re f Q\n")
    }

    fun strokeRect(
        left: Double,
        top: Double,
        rectWidth: Double,
        rectHeight: Double,
        colorArgb: Long,
        lineWidth: Double,
    ) {
        if (rectWidth <= 0.0 || rectHeight <= 0.0) return
        val (r, g, b) = PdfDocumentWriter.pdfRgb(colorArgb)
        operations.append("q $r $g $b RG ${num(lineWidth)} w ")
        operations.append("${num(left)} ${num(height - top - rectHeight)} ${num(rectWidth)} ${num(rectHeight)} re S Q\n")
    }

    fun line(
        x1: Double,
        top1: Double,
        x2: Double,
        top2: Double,
        colorArgb: Long,
        lineWidth: Double,
    ) {
        val (r, g, b) = PdfDocumentWriter.pdfRgb(colorArgb)
        operations.append("q $r $g $b RG ${num(lineWidth)} w ")
        operations.append("${num(x1)} ${num(height - top1)} m ${num(x2)} ${num(height - top2)} l S Q\n")
    }

    fun ellipse(
        left: Double,
        top: Double,
        rectWidth: Double,
        rectHeight: Double,
        fillColorArgb: Long?,
        strokeColorArgb: Long?,
        lineWidth: Double,
    ) {
        if (rectWidth <= 0.0 || rectHeight <= 0.0) return
        val cx = left + rectWidth / 2.0
        val cy = height - (top + rectHeight / 2.0)
        val rx = rectWidth / 2.0
        val ry = rectHeight / 2.0
        val kappa = 0.5522847498
        for ((color, isFill) in listOf(fillColorArgb to true, strokeColorArgb to false)) {
            if (color == null) continue
            val (r, g, b) = PdfDocumentWriter.pdfRgb(color)
            operations.append("q ")
            if (isFill) {
                operations.append("$r $g $b rg ")
            } else {
                operations.append("$r $g $b RG ${num(lineWidth)} w ")
            }
            val kx = rx * kappa
            val ky = ry * kappa
            operations.append("${num(cx + rx)} ${num(cy)} m ")
            operations.append("${num(cx + rx)} ${num(cy + ky)} ${num(cx + kx)} ${num(cy + ry)} ${num(cx)} ${num(cy + ry)} c ")
            operations.append("${num(cx - kx)} ${num(cy + ry)} ${num(cx - rx)} ${num(cy + ky)} ${num(cx - rx)} ${num(cy)} c ")
            operations.append("${num(cx - rx)} ${num(cy - ky)} ${num(cx - kx)} ${num(cy - ry)} ${num(cx)} ${num(cy - ry)} c ")
            operations.append("${num(cx + kx)} ${num(cy - ry)} ${num(cx + rx)} ${num(cy - ky)} ${num(cx + rx)} ${num(cy)} c h ")
            operations.append(if (isFill) "f Q\n" else "S Q\n")
        }
    }

    /** Fills a polygon whose points are in top-down page coordinates. */
    fun fillPolygon(points: List<Pair<Double, Double>>, colorArgb: Long) {
        if (points.size < 3) return
        val (r, g, b) = PdfDocumentWriter.pdfRgb(colorArgb)
        operations.append("q $r $g $b rg ")
        points.forEachIndexed { index, (x, top) ->
            operations.append("${num(x)} ${num(height - top)} ")
            operations.append(if (index == 0) "m " else "l ")
        }
        operations.append("h f Q\n")
    }

    fun text(left: Double, top: Double, encoded: String, font: PdfFont, sizePt: Double, colorArgb: Long) {
        val (r, g, b) = PdfDocumentWriter.pdfRgb(colorArgb)
        val baseline = height - top - sizePt
        operations.append("BT /${font.resourceName} ${num(sizePt)} Tf $r $g $b rg ")
        operations.append("1 0 0 1 ${num(left)} ${num(baseline)} Tm (${PdfText.escape(encoded)}) Tj ET\n")
    }

    fun image(resourceName: String, left: Double, top: Double, rectWidth: Double, rectHeight: Double) {
        if (rectWidth <= 0.0 || rectHeight <= 0.0) return
        operations.append(
            "q ${num(rectWidth)} 0 0 ${num(rectHeight)} ${num(left)} ${num(height - top - rectHeight)} cm /$resourceName Do Q\n",
        )
    }

    fun content(): String = operations.toString()

    private fun num(value: Double): String = PdfDocumentWriter.pdfNumber(value)
}

private class FlowCursor(
    val pageSize: PageSizePt,
    private val builder: PdfLayoutBuilder,
    initialCanvas: PdfPageCanvas? = null,
) {
    val margin: Double get() = builder.limits.marginPt
    val left: Double get() = margin
    val right: Double get() = pageSize.width - margin
    val contentWidth: Double get() = (right - left).coerceAtLeast(1.0)
    val top: Double get() = margin
    val bottom: Double get() = pageSize.height - margin
    val contentHeight: Double get() = (bottom - top).coerceAtLeast(1.0)
    var page: PdfPageCanvas? = initialCanvas
    var cursorY: Double = top

    fun ensurePage() {
        if (page == null) newPage()
    }

    fun newPage() {
        page = builder.addPage(pageSize, backgroundArgb = null)
        cursorY = top
    }

    /** Ensures [needed] fits on the current page; returns false when it had to start a new page. */
    fun ensureSpace(needed: Double): Boolean {
        ensurePage()
        if (cursorY + needed > bottom + 0.001) {
            newPage()
            return false
        }
        return true
    }
}

private class PdfLayoutBuilder(
    private val document: DocumentIr,
    private val images: Map<String, ExportedImage>,
    val limits: PdfExportLimits,
) {
    val pages = mutableListOf<PdfPageCanvas>()
    private val notices = mutableListOf<ExportNotice>()
    private val exportedCounts = linkedMapOf<ElementType, Int>()
    private val assetResourceNames = mutableMapOf<String, String>()
    private val imageByResource = linkedMapOf<String, ExportedImage>()
    private val defaultPageSize = PageSizePt(limits.defaultPageWidthPt, limits.defaultPageHeightPt)

    suspend fun render() {
        val flowPageSize = document.documentSettings.pageSize?.let { size ->
            pageSizeOrFallback(size, "document page size")
        } ?: defaultPageSize
        val fixedPages = document.pages.sortedBy { it.index }
        val flowSections = document.sections.sortedBy { it.order }
        if (fixedPages.isNotEmpty() && flowSections.any { it.elements.isNotEmpty() }) {
            notice(ExportNoticeKind.LAYOUT_APPROXIMATION, detail = "hybrid document: fixed pages exported before flow sections")
        }
        fixedPages.forEach { page ->
            currentCoroutineContext().ensureActive()
            val size = pageSizeOrFallback(page.size, "page ${page.id}")
            val canvas = addPage(size, page.backgroundColorArgb)
            renderFixedElements(page.elements, canvas, size)
        }
        flowSections.forEach { section ->
            if (section.elements.isEmpty()) return@forEach
            val flow = FlowCursor(flowPageSize, this)
            flow.newPage()
            section.elements.sortedBy { it.order }.forEach { element ->
                currentCoroutineContext().ensureActive()
                renderFlowElement(element, flow)
            }
        }
    }

    fun addPage(size: PageSizePt, backgroundArgb: Long?): PdfPageCanvas {
        if (pages.size + 1 > limits.maxPages) {
            throw PdfExportLimitException(
                ExportFailureReason.PAGE_LIMIT_EXCEEDED,
                "page count exceeds ${limits.maxPages}",
            )
        }
        val canvas = PdfPageCanvas(size.width, size.height, backgroundArgb)
        pages += canvas
        return canvas
    }

    fun report(outputByteCount: Int, outputValidated: Boolean): ExportReport = ExportReport(
        format = ExportFormat.PDF,
        pageCount = pages.size,
        exportedElementCount = exportedCounts.values.sum(),
        exportedElementCounts = exportedCounts.toMap(),
        notices = notices.toList(),
        outputByteCount = outputByteCount,
        outputValidated = outputValidated,
    )

    fun buildBytes(): ByteArray {
        val writer = PdfDocumentWriter()
        val catalogId = writer.reserveObject()
        val pagesId = writer.reserveObject()
        val fontIds = PdfFont.values().associateWith { font ->
            writer.addObject(
                "<< /Type /Font /Subtype /Type1 /BaseFont /${font.baseFont} /Encoding /WinAnsiEncoding >>",
            )
        }
        val infoId = writer.addObject(
            "<< /Producer (Universal Document Studio) /Title ${PdfDocumentWriter.pdfTextString(document.title)} >>",
        )
        val imageIds = linkedMapOf<String, Int>()
        imageByResource.forEach { (name, image) ->
            val rgb = imageToRgb(image)
            imageIds[name] = writer.addObjectBytes(PdfDocumentWriter.imageStream(image.widthPx, image.heightPx, rgb))
        }
        val pageIds = mutableListOf<Int>()
        pages.forEach { canvas ->
            val resources = StringBuilder()
            resources.append("/Font << ")
            fontIds.forEach { (font, id) -> resources.append("/${font.resourceName} $id 0 R ") }
            resources.append(">>")
            if (canvas.resourceImages.isNotEmpty()) {
                resources.append(" /XObject << ")
                canvas.resourceImages.keys.forEach { name ->
                    val id = imageIds[name] ?: error("missing image object for $name")
                    resources.append("/$name $id 0 R ")
                }
                resources.append(">>")
            }
            val contentId = writer.addObjectBytes(PdfDocumentWriter.contentStream(canvas.content()))
            val pageId = writer.addObject(
                "<< /Type /Page /Parent $pagesId 0 R /MediaBox [0 0 " +
                    "${PdfDocumentWriter.pdfNumber(canvas.width)} ${PdfDocumentWriter.pdfNumber(canvas.height)}] " +
                    "/Resources << $resources >> /Contents $contentId 0 R >>",
            )
            pageIds += pageId
        }
        val pagesBody = "<< /Type /Pages /Kids [${pageIds.joinToString(" ") { "$it 0 R" }}] /Count ${pageIds.size} >>"
        writer.setObject(pagesId, pagesBody.toByteArray(Charsets.ISO_8859_1))
        writer.setObject(catalogId, "<< /Type /Catalog /Pages $pagesId 0 R >>".toByteArray(Charsets.ISO_8859_1))
        return writer.build(catalogId, infoId)
    }

    private fun imageToRgb(image: ExportedImage): ByteArray {
        val bytes = ByteArray(image.argbPixels.size * 3)
        image.argbPixels.forEachIndexed { index, argb ->
            val alpha = (argb ushr 24) and 0xFF
            val red = (argb ushr 16) and 0xFF
            val green = (argb ushr 8) and 0xFF
            val blue = argb and 0xFF
            val offset = index * 3
            if (alpha == 255) {
                bytes[offset] = red.toByte()
                bytes[offset + 1] = green.toByte()
                bytes[offset + 2] = blue.toByte()
            } else {
                bytes[offset] = ((red * alpha + 255 * (255 - alpha)) / 255).toByte()
                bytes[offset + 1] = ((green * alpha + 255 * (255 - alpha)) / 255).toByte()
                bytes[offset + 2] = ((blue * alpha + 255 * (255 - alpha)) / 255).toByte()
            }
        }
        return bytes
    }

    // ---- pages and elements ----

    private fun pageSizeOrFallback(size: PageSize, context: String): PageSizePt {
        val converted = convertPageSize(size)
        if (converted != null) return converted
        notice(
            ExportNoticeKind.LAYOUT_APPROXIMATION,
            detail = "$context cannot be converted; default page size used",
        )
        return defaultPageSize
    }

    private fun convertPageSize(size: PageSize): PageSizePt? {
        if (!size.width.isFinite() || !size.height.isFinite()) return null
        if (size.width <= 0.0 || size.height <= 0.0) return null
        val factor = when (size.unit) {
            LengthUnit.POINT -> 1.0
            LengthUnit.EMU -> 1.0 / 12_700.0
            LengthUnit.PIXEL -> 72.0 / 96.0
            LengthUnit.PERCENT, LengthUnit.UNKNOWN -> return null
        }
        val width = size.width * factor
        val height = size.height * factor
        if (!width.isFinite() || !height.isFinite()) return null
        if (width < 1.0 || height < 1.0) return null
        if (width > limits.maxPageDimensionPt || height > limits.maxPageDimensionPt) return null
        return PageSizePt(width, height)
    }

    private fun boundsToRect(bounds: Bounds?): LayoutRect? {
        if (bounds == null) return null
        if (!bounds.x.isFinite() || !bounds.y.isFinite()) return null
        if (!bounds.width.isFinite() || !bounds.height.isFinite()) return null
        if (bounds.width <= 0.0 || bounds.height <= 0.0) return null
        val factor = when (bounds.unit) {
            LengthUnit.POINT -> 1.0
            LengthUnit.EMU -> 1.0 / 12_700.0
            LengthUnit.PIXEL -> 72.0 / 96.0
            LengthUnit.PERCENT, LengthUnit.UNKNOWN -> return null
        }
        return LayoutRect(bounds.x * factor, bounds.y * factor, bounds.width * factor, bounds.height * factor)
    }

    private fun renderFixedElements(elements: List<DocumentElement>, canvas: PdfPageCanvas, pageSize: PageSizePt) {
        val fallbackFlow = FlowCursor(pageSize, this, initialCanvas = canvas)
        elements.sortedBy { it.order }.forEach { element ->
            val rect = boundsToRect(element.bounds)
            if (rect == null) {
                notice(
                    ExportNoticeKind.LAYOUT_APPROXIMATION,
                    element.id,
                    "bounds missing or not convertible; element flowed on fixed page",
                )
                renderFlowElement(element, fallbackFlow)
            } else {
                if (rect.left < -0.01 || rect.top < -0.01 ||
                    rect.right > pageSize.width + 0.01 || rect.bottom > pageSize.height + 0.01
                ) {
                    notice(
                        ExportNoticeKind.LAYOUT_APPROXIMATION,
                        element.id,
                        "element extends beyond page bounds",
                    )
                }
                renderElementInRect(element, canvas, rect)
            }
        }
    }

    private fun renderFlowElement(element: DocumentElement, flow: FlowCursor) {
        when (element.type) {
            ElementType.PARAGRAPH,
            ElementType.HEADING,
            ElementType.HEADER,
            ElementType.FOOTER,
            ElementType.FOOTNOTE,
            -> renderTextFlow(element, flow)

            ElementType.LIST -> renderListFlow(element, flow)
            ElementType.TABLE -> renderTableFlow(element, flow)
            ElementType.IMAGE, ElementType.FIGURE -> renderImageOrFigureFlow(element, flow)
            ElementType.EQUATION -> renderEquationFlow(element, flow)
            ElementType.CHART -> renderChartFlow(element, flow)
            ElementType.SHAPE -> renderShapeFlow(element, flow)
            ElementType.CONNECTOR -> notice(ExportNoticeKind.UNSUPPORTED_ELEMENT, element.id, "connector")
            ElementType.GROUP -> notice(
                ExportNoticeKind.LAYOUT_APPROXIMATION,
                element.id,
                "group membership not represented in PDF; child elements are exported separately",
            )
            ElementType.COMMENT, ElementType.HIGHLIGHT, ElementType.NOTE -> notice(
                ExportNoticeKind.UNSUPPORTED_ANNOTATION,
                element.id,
                element.type.name.lowercase(),
            )
            ElementType.UNKNOWN -> notice(ExportNoticeKind.UNSUPPORTED_ELEMENT, element.id, "unknown element")
        }
    }

    private fun renderElementInRect(element: DocumentElement, canvas: PdfPageCanvas, rect: LayoutRect) {
        when (element.type) {
            ElementType.PARAGRAPH,
            ElementType.HEADING,
            ElementType.HEADER,
            ElementType.FOOTER,
            ElementType.FOOTNOTE,
            -> renderTextInRect(element, canvas, rect)

            ElementType.LIST -> renderListInRect(element, canvas, rect)
            ElementType.TABLE -> renderTableInRect(element, canvas, rect)
            ElementType.IMAGE, ElementType.FIGURE -> renderImageOrFigureInRect(element, canvas, rect)
            ElementType.EQUATION -> renderEquationInRect(element, canvas, rect)
            ElementType.CHART -> renderChartInRect(element, canvas, rect)
            ElementType.SHAPE -> renderShapeInRect(element, canvas, rect)
            ElementType.CONNECTOR -> notice(ExportNoticeKind.UNSUPPORTED_ELEMENT, element.id, "connector")
            ElementType.GROUP -> notice(
                ExportNoticeKind.LAYOUT_APPROXIMATION,
                element.id,
                "group membership not represented in PDF; child elements are exported separately",
            )
            ElementType.COMMENT, ElementType.HIGHLIGHT, ElementType.NOTE -> notice(
                ExportNoticeKind.UNSUPPORTED_ANNOTATION,
                element.id,
                element.type.name.lowercase(),
            )
            ElementType.UNKNOWN -> notice(ExportNoticeKind.UNSUPPORTED_ELEMENT, element.id, "unknown element")
        }
    }

    // ---- text ----

    private fun resolveTextStyle(element: DocumentElement, forceItalic: Boolean = false): TextStyle {
        val inline = element.style?.inline
        val defaultBold = element.type == ElementType.HEADING
        val defaultItalic = element.type == ElementType.FIGURE || forceItalic
        val defaultSize = when (element.type) {
            ElementType.HEADING -> 16.0
            ElementType.HEADER, ElementType.FOOTER, ElementType.FOOTNOTE -> 9.0
            ElementType.FIGURE -> 9.0
            else -> 11.0
        }
        val bold = inline?.bold ?: defaultBold
        val italic = inline?.italic ?: defaultItalic
        val requestedFamily = inline?.fontFamily?.trim()?.takeIf { it.isNotEmpty() }
        if (requestedFamily != null && !isHelveticaFamily(requestedFamily)) {
            notice(
                ExportNoticeKind.FONT_SUBSTITUTED,
                element.id,
                "$requestedFamily -> ${PdfFont.of(bold, italic).baseFont}",
            )
        }
        if (element.style?.reference != null) {
            notice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "named style reference not resolved")
        }
        val requestedSize = inline?.fontSizePt
        val sizePt = if (requestedSize != null && requestedSize.isFinite() && requestedSize > 0.0) {
            val clamped = requestedSize.coerceIn(4.0, 144.0)
            if (abs(clamped - requestedSize) > 0.001) {
                notice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "font size clamped to 4..144 pt")
            }
            clamped
        } else {
            defaultSize
        }
        if (inline?.underline == true || inline?.strikeThrough == true) {
            notice(
                ExportNoticeKind.LAYOUT_APPROXIMATION,
                element.id,
                "underline/strikethrough decoration not rendered",
            )
        }
        if (element.text?.direction == TextDirection.RTL) {
            notice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "right-to-left text direction not applied")
        }
        val alignment = when (val requested = inline?.alignment) {
            null, TextAlignment.UNKNOWN, TextAlignment.JUSTIFY -> TextAlignment.START
            else -> requested
        }
        if (inline?.alignment == TextAlignment.JUSTIFY) {
            notice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "justified alignment approximated as start")
        }
        return TextStyle(
            font = PdfFont.of(bold, italic),
            sizePt = sizePt,
            colorArgb = inline?.colorArgb ?: 0xFF000000,
            alignment = alignment,
        )
    }

    private fun isHelveticaFamily(family: String): Boolean {
        val normalized = family.trim().lowercase()
        return normalized == "helvetica" || normalized == "sans-serif" || normalized == "sans serif"
    }

    private fun textContent(element: DocumentElement, payload: TextPayload?): String {
        if (payload == null) return ""
        inspectRuns(element, payload.runs)
        val text = if (payload.plainText.isNotEmpty()) {
            payload.plainText
        } else {
            payload.runs.joinToString("") { it.text }
        }
        return text
    }

    private fun inspectRuns(element: DocumentElement, runs: List<TextRun>) {
        val hasFormatting = runs.any { run ->
            val style = run.style
            style != null && (
                style.fontFamily != null || style.fontSizePt != null || style.bold != null ||
                    style.italic != null || style.underline != null || style.strikeThrough != null ||
                    style.colorArgb != null || style.alignment != null
                )
        }
        if (hasFormatting) {
            notice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "inline text run formatting not applied")
        }
        val links = runs.count { it.hyperlink != null }
        if (links > 0) {
            notice(ExportNoticeKind.UNSUPPORTED_HYPERLINK, element.id, "$links hyperlink(s) not embedded in PDF")
        }
    }

    private fun encodeText(element: DocumentElement, text: String): PdfText.Encoded {
        val encoded = PdfText.encode(text)
        if (encoded.unsupportedCharacters > 0) {
            notice(
                ExportNoticeKind.UNSUPPORTED_GLYPH,
                element.id,
                "${encoded.unsupportedCharacters} unsupported character(s) replaced with '?'",
            )
        }
        return encoded
    }

    private fun drawWrappedLinesInRect(
        canvas: PdfPageCanvas,
        rect: LayoutRect,
        lines: List<String>,
        style: TextStyle,
        elementId: String,
    ): Double {
        val lineHeight = style.sizePt * 1.35
        lines.forEachIndexed { index, line ->
            val lineWidth = PdfText.widthPt(line, style.font, style.sizePt)
            val x = rect.left + when (style.alignment) {
                TextAlignment.CENTER -> ((rect.width - lineWidth) / 2.0).coerceAtLeast(0.0)
                TextAlignment.END -> (rect.width - lineWidth).coerceAtLeast(0.0)
                else -> 0.0
            }
            canvas.text(x, rect.top + index * lineHeight, line, style.font, style.sizePt, style.colorArgb)
        }
        val height = lines.size * lineHeight
        if (height > rect.height + 0.01) {
            notice(ExportNoticeKind.LAYOUT_APPROXIMATION, elementId, "text overflows source bounds")
        }
        return height
    }

    private fun renderTextFlow(element: DocumentElement, flow: FlowCursor) {
        val payload = element.text ?: TextPayload()
        val text = textContent(element, payload)
        val style = resolveTextStyle(element)
        val lines = PdfText.wrap(encodeText(element, text).text, style.font, style.sizePt, flow.contentWidth)
        val lineHeight = style.sizePt * 1.35
        lines.forEach { line ->
            flow.ensureSpace(lineHeight)
            val lineWidth = PdfText.widthPt(line, style.font, style.sizePt)
            val x = flow.left + when (style.alignment) {
                TextAlignment.CENTER -> ((flow.contentWidth - lineWidth) / 2.0).coerceAtLeast(0.0)
                TextAlignment.END -> (flow.contentWidth - lineWidth).coerceAtLeast(0.0)
                else -> 0.0
            }
            flow.page!!.text(x, flow.cursorY, line, style.font, style.sizePt, style.colorArgb)
            flow.cursorY += lineHeight
        }
        flow.cursorY += if (element.type == ElementType.HEADING) 6.0 else 3.0
        markExported(element)
    }

    private fun renderTextInRect(element: DocumentElement, canvas: PdfPageCanvas, rect: LayoutRect) {
        val payload = element.text ?: TextPayload()
        val text = textContent(element, payload)
        val style = resolveTextStyle(element)
        val lines = PdfText.wrap(encodeText(element, text).text, style.font, style.sizePt, rect.width)
        drawWrappedLinesInRect(canvas, rect, lines, style, element.id)
        markExported(element)
    }

    private fun renderListFlow(element: DocumentElement, flow: FlowCursor) {
        val payload = element.list
        val items = flattenListItems(payload?.ordered ?: false, 1, payload?.items.orEmpty())
        if (items.isEmpty()) {
            notice(ExportNoticeKind.UNSUPPORTED_ELEMENT, element.id, "list has no items")
            return
        }
        inspectRuns(element, collectListRuns(payload?.items.orEmpty()))
        val style = resolveTextStyle(element)
        val lineHeight = style.sizePt * 1.35
        items.forEach { item ->
            val marker = encodeText(element, item.marker).text
            val indent = item.level * 14.0
            val markerWidth = PdfText.widthPt(marker, style.font, style.sizePt) + 4.0
            val textWidth = (flow.contentWidth - indent - markerWidth).coerceAtLeast(8.0)
            val lines = PdfText.wrap(encodeText(element, item.text).text, style.font, style.sizePt, textWidth)
            lines.forEachIndexed { index, line ->
                flow.ensureSpace(lineHeight)
                if (index == 0) {
                    flow.page!!.text(flow.left + indent, flow.cursorY, marker, style.font, style.sizePt, style.colorArgb)
                }
                flow.page!!.text(flow.left + indent + markerWidth, flow.cursorY, line, style.font, style.sizePt, style.colorArgb)
                flow.cursorY += lineHeight
            }
        }
        flow.cursorY += 3.0
        markExported(element)
    }

    private fun renderListInRect(element: DocumentElement, canvas: PdfPageCanvas, rect: LayoutRect) {
        val payload = element.list
        val items = flattenListItems(payload?.ordered ?: false, 1, payload?.items.orEmpty())
        if (items.isEmpty()) {
            notice(ExportNoticeKind.UNSUPPORTED_ELEMENT, element.id, "list has no items")
            return
        }
        inspectRuns(element, collectListRuns(payload?.items.orEmpty()))
        val style = resolveTextStyle(element)
        val lineHeight = style.sizePt * 1.35
        var y = rect.top
        items.forEach { item ->
            val marker = encodeText(element, item.marker).text
            val indent = item.level * 14.0
            val markerWidth = PdfText.widthPt(marker, style.font, style.sizePt) + 4.0
            val textWidth = (rect.width - indent - markerWidth).coerceAtLeast(8.0)
            val lines = PdfText.wrap(encodeText(element, item.text).text, style.font, style.sizePt, textWidth)
            lines.forEachIndexed { index, line ->
                if (index == 0) {
                    canvas.text(rect.left + indent, y, marker, style.font, style.sizePt, style.colorArgb)
                }
                canvas.text(rect.left + indent + markerWidth, y, line, style.font, style.sizePt, style.colorArgb)
                y += lineHeight
            }
        }
        if (y - rect.top > rect.height + 0.01) {
            notice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "list overflows source bounds")
        }
        markExported(element)
    }

    private data class FlatListItem(val level: Int, val marker: String, val text: String)

    private fun collectListRuns(items: List<ListItem>): List<TextRun> = buildList {
        items.forEach { item ->
            addAll(item.runs)
            addAll(collectListRuns(item.children))
        }
    }

    private fun flattenListItems(ordered: Boolean, start: Int, items: List<ListItem>): List<FlatListItem> {
        val out = mutableListOf<FlatListItem>()
        fun visit(level: Int, list: List<ListItem>, orderedList: Boolean, orderedStart: Int) {
            list.forEachIndexed { index, item ->
                val marker = if (orderedList) "${orderedStart + index}." else "\u2022"
                val text = item.runs.joinToString("") { it.text }
                out += FlatListItem(level, marker, text)
                if (item.children.isNotEmpty()) {
                    visit(level + 1, item.children, orderedList, 1)
                }
            }
        }
        visit(0, items, ordered, start)
        return out
    }

    // ---- images and figures ----

    private fun renderImageOrFigureFlow(element: DocumentElement, flow: FlowCursor) {
        val payload = element.image ?: element.figure
        val assetId = element.image?.assetId ?: element.figure?.assetId
        val rotation = element.image?.rotationDegrees ?: element.figure?.rotationDegrees ?: 0.0
        val caption = element.figure?.caption?.takeIf { it.isNotBlank() }
        if (assetId == null) {
            notice(ExportNoticeKind.UNSUPPORTED_ELEMENT, element.id, "image/figure has no asset id")
            return
        }
        val image = resolveImage(element, assetId)
        if (image == null) {
            flow.ensureSpace(52.0)
            drawPlaceholder(flow.page!!, LayoutRect(flow.left, flow.cursorY, min(flow.contentWidth, 240.0), 48.0), "[Image unavailable]")
            flow.cursorY += 54.0
            if (caption != null) {
                renderCaptionFlow(element, caption, flow)
            }
            return
        }
        if (rotation != 0.0) {
            notice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "image rotation not applied")
        }
        if (element.image?.fit?.let { it != ImageFit.CONTAIN } == true) {
            notice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "image fit approximated as contain")
        }
        var width = min(flow.contentWidth, image.widthPx * 0.75)
        var height = width * image.heightPx / image.widthPx
        val maxHeight = flow.contentHeight.coerceAtLeast(20.0)
        if (height > maxHeight) {
            val scale = maxHeight / height
            width *= scale
            height *= scale
        }
        val resourceName = registerImage(element, assetId, image, flow.page!!)
        flow.ensureSpace(height)
        if (flow.page!!.resourceImages[resourceName] == null) {
            flow.page!!.resourceImages[resourceName] = image
        }
        flow.page!!.image(resourceName, flow.left, flow.cursorY, width, height)
        flow.cursorY += height + 4.0
        if (caption != null) {
            renderCaptionFlow(element, caption, flow)
        }
        markExported(element)
    }

    private fun renderCaptionFlow(element: DocumentElement, caption: String, flow: FlowCursor) {
        val style = TextStyle(PdfFont.ITALIC, 9.0, 0xFF404040, TextAlignment.START)
        val lines = PdfText.wrap(encodeText(element, caption).text, style.font, style.sizePt, flow.contentWidth)
        val lineHeight = style.sizePt * 1.35
        lines.forEach { line ->
            flow.ensureSpace(lineHeight)
            flow.page!!.text(flow.left, flow.cursorY, line, style.font, style.sizePt, style.colorArgb)
            flow.cursorY += lineHeight
        }
        flow.cursorY += 4.0
    }

    private fun renderImageOrFigureInRect(element: DocumentElement, canvas: PdfPageCanvas, rect: LayoutRect) {
        val assetId = element.image?.assetId ?: element.figure?.assetId
        val rotation = element.image?.rotationDegrees ?: element.figure?.rotationDegrees ?: 0.0
        val caption = element.figure?.caption?.takeIf { it.isNotBlank() }
        if (assetId == null) {
            notice(ExportNoticeKind.UNSUPPORTED_ELEMENT, element.id, "image/figure has no asset id")
            return
        }
        val captionHeight = if (caption != null) 12.0 else 0.0
        val imageRect = LayoutRect(rect.left, rect.top, rect.width, (rect.height - captionHeight).coerceAtLeast(1.0))
        val image = resolveImage(element, assetId)
        if (image == null) {
            drawPlaceholder(canvas, imageRect, "[Image unavailable]")
            if (caption != null) {
                drawCaptionInRect(element, caption, canvas, LayoutRect(rect.left, rect.bottom - 12.0, rect.width, 12.0))
            }
            return
        }
        if (rotation != 0.0) {
            notice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "image rotation not applied")
        }
        if (element.image?.fit?.let { it != ImageFit.CONTAIN } == true) {
            notice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "image fit approximated as contain")
        }
        val scale = min(imageRect.width / image.widthPx, imageRect.height / image.heightPx)
        val drawWidth = image.widthPx * scale
        val drawHeight = image.heightPx * scale
        val left = imageRect.left + (imageRect.width - drawWidth) / 2.0
        val top = imageRect.top + (imageRect.height - drawHeight) / 2.0
        val resourceName = registerImage(element, assetId, image, canvas)
        canvas.image(resourceName, left, top, drawWidth, drawHeight)
        if (caption != null) {
            drawCaptionInRect(element, caption, canvas, LayoutRect(rect.left, rect.bottom - 12.0, rect.width, 12.0))
        }
        markExported(element)
    }

    private fun drawCaptionInRect(element: DocumentElement, caption: String, canvas: PdfPageCanvas, rect: LayoutRect) {
        val style = TextStyle(PdfFont.ITALIC, 9.0, 0xFF404040, TextAlignment.START)
        val encoded = encodeText(element, caption).text
        val line = PdfText.fitSingleLine(encoded, style.font, style.sizePt, rect.width)
        if (line != encoded) {
            notice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "caption truncated to source bounds")
        }
        canvas.text(rect.left, rect.top, line, style.font, style.sizePt, style.colorArgb)
    }

    private fun resolveImage(element: DocumentElement, assetId: String): ExportedImage? {
        val image = images[assetId]
        if (image == null) {
            notice(ExportNoticeKind.MISSING_ASSET, element.id, "asset $assetId")
            return null
        }
        val pixels = image.widthPx.toLong() * image.heightPx.toLong()
        if (pixels > limits.maxImagePixels) {
            notice(ExportNoticeKind.ASSET_LIMIT_EXCEEDED, element.id, "asset $assetId exceeds pixel limit")
            return null
        }
        val hasAlpha = image.argbPixels.any { ((it ushr 24) and 0xFF) != 0xFF }
        if (hasAlpha) {
            notice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "image alpha flattened onto white")
        }
        return image
    }

    private fun registerImage(
        element: DocumentElement,
        assetId: String,
        image: ExportedImage,
        canvas: PdfPageCanvas,
    ): String {
        val existing = assetResourceNames[assetId]
        if (existing != null) {
            canvas.resourceImages[existing] = image
            return existing
        }
        val name = "Im${assetResourceNames.size}"
        assetResourceNames[assetId] = name
        imageByResource[name] = image
        canvas.resourceImages[name] = image
        return name
    }

    private fun drawPlaceholder(canvas: PdfPageCanvas, rect: LayoutRect, label: String) {
        canvas.fillRect(rect.left, rect.top, rect.width, rect.height, 0xFFF2F2F2)
        canvas.strokeRect(rect.left, rect.top, rect.width, rect.height, 0xFF808080, 0.5)
        val style = TextStyle(PdfFont.REGULAR, 9.0, 0xFF606060, TextAlignment.START)
        val encoded = PdfText.encode(label).text
        if (rect.height >= style.sizePt * 1.35) {
            canvas.text(rect.left + 4.0, rect.top + 4.0, encoded, style.font, style.sizePt, style.colorArgb)
        }
    }

    // ---- equations ----

    private fun renderEquationFlow(element: DocumentElement, flow: FlowCursor) {
        val payload = element.equation
        val text = payload?.plainText?.takeIf { it.isNotBlank() }
            ?: payload?.latex?.takeIf { it.isNotBlank() }
            ?: payload?.mathMl?.takeIf { it.isNotBlank() }
        if (text != null) {
            notice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "equation rendered as plain text, not typeset")
            val style = resolveTextStyle(element, forceItalic = true)
            val lines = PdfText.wrap(encodeText(element, text).text, style.font, style.sizePt, flow.contentWidth)
            val lineHeight = style.sizePt * 1.35
            lines.forEach { line ->
                flow.ensureSpace(lineHeight)
                flow.page!!.text(flow.left, flow.cursorY, line, style.font, style.sizePt, style.colorArgb)
                flow.cursorY += lineHeight
            }
            flow.cursorY += 4.0
            markExported(element)
            return
        }
        val assetId = payload?.sourceAssetId
        val image = assetId?.let { resolveImage(element, it) }
        if (image != null) {
            notice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "equation rendered from source image")
            var width = min(flow.contentWidth, image.widthPx * 0.75)
            var height = width * image.heightPx / image.widthPx
            val maxHeight = flow.contentHeight.coerceAtLeast(20.0)
            if (height > maxHeight) {
                val scale = maxHeight / height
                width *= scale
                height *= scale
            }
            val resourceName = registerImage(element, assetId!!, image, flow.page!!)
            flow.ensureSpace(height)
            if (flow.page!!.resourceImages[resourceName] == null) {
                flow.page!!.resourceImages[resourceName] = image
            }
            flow.page!!.image(resourceName, flow.left, flow.cursorY, width, height)
            flow.cursorY += height + 4.0
            markExported(element)
            return
        }
        notice(ExportNoticeKind.UNSUPPORTED_ELEMENT, element.id, "equation has no renderable text or image")
    }

    private fun renderEquationInRect(element: DocumentElement, canvas: PdfPageCanvas, rect: LayoutRect) {
        val payload = element.equation
        val text = payload?.plainText?.takeIf { it.isNotBlank() }
            ?: payload?.latex?.takeIf { it.isNotBlank() }
            ?: payload?.mathMl?.takeIf { it.isNotBlank() }
        if (text != null) {
            notice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "equation rendered as plain text, not typeset")
            val style = resolveTextStyle(element, forceItalic = true)
            val lines = PdfText.wrap(encodeText(element, text).text, style.font, style.sizePt, rect.width)
            drawWrappedLinesInRect(canvas, rect, lines, style, element.id)
            markExported(element)
            return
        }
        val assetId = payload?.sourceAssetId
        val image = assetId?.let { resolveImage(element, it) }
        if (image != null) {
            notice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "equation rendered from source image")
            val scale = min(rect.width / image.widthPx, rect.height / image.heightPx)
            val drawWidth = image.widthPx * scale
            val drawHeight = image.heightPx * scale
            val resourceName = registerImage(element, assetId!!, image, canvas)
            canvas.image(
                resourceName,
                rect.left + (rect.width - drawWidth) / 2.0,
                rect.top + (rect.height - drawHeight) / 2.0,
                drawWidth,
                drawHeight,
            )
            markExported(element)
            return
        }
        notice(ExportNoticeKind.UNSUPPORTED_ELEMENT, element.id, "equation has no renderable text or image")
    }

    // ---- tables ----

    private data class TableCellLayout(val lines: List<String>, val font: PdfFont)

    private data class TableRowLayout(
        val cells: List<TableCellLayout>,
        val height: Double,
        val isHeader: Boolean,
    )

    private data class TableLayout(
        val columnWidths: List<Double>,
        val rows: List<TableRowLayout>,
        val headerRowCount: Int,
    )

    private fun buildTableLayout(element: DocumentElement, payload: TablePayload, maxWidth: Double): TableLayout? {
        val rows = payload.rows
        if (rows.isEmpty()) {
            notice(ExportNoticeKind.UNSUPPORTED_ELEMENT, element.id, "table has no rows")
            return null
        }
        val maxRowCells = rows.maxOfOrNull { it.cells.size } ?: 0
        val columnCount = maxOf(payload.columnCount?.coerceAtLeast(0) ?: 0, maxRowCells)
        if (columnCount == 0) {
            notice(ExportNoticeKind.UNSUPPORTED_ELEMENT, element.id, "table has no cells or columns")
            return null
        }
        if (payload.columnCount != null && maxRowCells > payload.columnCount) {
            notice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "table rows contain more cells than columnCount")
        }
        if (rows.any { it.cells.size != columnCount }) {
            notice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "table row cell counts do not match columns")
        }
        if (rows.any { row -> row.cells.any { it.rowSpan > 1 || it.columnSpan > 1 } }) {
            notice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "table cell spans approximated without merging")
        }
        val headerRowCount = payload.headerRowCount.coerceAtLeast(0)
        val fontSize = 10.0
        val padding = 4.0
        val encodedRows: List<List<PdfText.Encoded>> = rows.map { row ->
            (0 until columnCount).map { column ->
                val cell = row.cells.getOrNull(column)
                encodeText(element, tableCellText(cell))
            }
        }
        val naturalWidths = DoubleArray(columnCount) { column ->
            var maxWidthForColumn = 0.0
            rows.forEachIndexed { rowIndex, row ->
                val isHeader = row.isHeader || rowIndex < headerRowCount
                val font = if (isHeader) PdfFont.BOLD else PdfFont.REGULAR
                val encoded = encodedRows[rowIndex][column]
                encoded.text.split('\n').forEach { line ->
                    maxWidthForColumn = maxOf(maxWidthForColumn, PdfText.widthPt(line, font, fontSize))
                }
            }
            (maxWidthForColumn + padding * 2.0).coerceAtLeast(16.0)
        }
        val totalNatural = naturalWidths.sum().coerceAtLeast(1.0)
        val available = maxWidth.coerceAtLeast(16.0 * columnCount.coerceAtLeast(1))
        val scale = available / totalNatural
        val columnWidths = naturalWidths.map { it * scale }
        val rowsLayout = rows.mapIndexed { rowIndex, row ->
            val isHeader = row.isHeader || rowIndex < headerRowCount
            val font = if (isHeader) PdfFont.BOLD else PdfFont.REGULAR
            val cells = (0 until columnCount).map { column ->
                val cellWidth = (columnWidths[column] - padding * 2.0).coerceAtLeast(4.0)
                val lines = PdfText.wrap(encodedRows[rowIndex][column].text, font, fontSize, cellWidth)
                TableCellLayout(lines, font)
            }
            val lineHeight = fontSize * 1.3
            val lineCount = cells.maxOfOrNull { it.lines.size }?.coerceAtLeast(1) ?: 1
            val height = lineCount * lineHeight + padding * 2.0
            TableRowLayout(cells, height, isHeader)
        }
        // Recompute column widths from the final wrapped line metrics is unnecessary for this
        // approximation; header rows are bold in the layout and grid.
        return TableLayout(columnWidths, rowsLayout, headerRowCount)
    }

    private fun tableCellText(cell: TableCell?): String {
        val payload = cell?.text ?: return ""
        return if (payload.plainText.isNotEmpty()) payload.plainText else payload.runs.joinToString("") { it.text }
    }

    private fun drawTableRow(
        canvas: PdfPageCanvas,
        left: Double,
        top: Double,
        layout: TableLayout,
        rowIndex: Int,
        borderless: Boolean,
    ) {
        val row = layout.rows[rowIndex]
        val fontSize = 10.0
        val padding = 4.0
        val lineHeight = fontSize * 1.3
        var x = left
        row.cells.forEachIndexed { column, cell ->
            val width = layout.columnWidths[column]
            if (!borderless && row.isHeader) {
                canvas.fillRect(x, top, width, row.height, 0xFFF2F2F2)
            }
            encodeTableLines(cell, canvas, x + padding, top + padding, lineHeight, fontSize)
            if (!borderless) {
                canvas.strokeRect(x, top, width, row.height, 0xFF808080, 0.5)
            }
            x += width
        }
    }

    private fun encodeTableLines(
        cell: TableCellLayout,
        canvas: PdfPageCanvas,
        left: Double,
        top: Double,
        lineHeight: Double,
        fontSize: Double,
    ) {
        cell.lines.forEachIndexed { index, line ->
            canvas.text(left, top + index * lineHeight, line, cell.font, fontSize, 0xFF000000)
        }
    }

    private fun renderTableFlow(element: DocumentElement, flow: FlowCursor) {
        val payload = element.table
        if (payload == null) {
            notice(ExportNoticeKind.UNSUPPORTED_ELEMENT, element.id, "table payload missing")
            return
        }
        payload.caption?.takeIf { it.isNotBlank() }?.let { caption ->
            val style = TextStyle(PdfFont.ITALIC, 9.0, 0xFF404040, TextAlignment.START)
            val lineHeight = style.sizePt * 1.35
            PdfText.wrap(encodeText(element, caption).text, style.font, style.sizePt, flow.contentWidth).forEach { line ->
                flow.ensureSpace(lineHeight)
                flow.page!!.text(flow.left, flow.cursorY, line, style.font, style.sizePt, style.colorArgb)
                flow.cursorY += lineHeight
            }
        }
        val layout = buildTableLayout(element, payload, flow.contentWidth) ?: return
        var headerNotified = false
        layout.rows.forEachIndexed { rowIndex, row ->
            val previousPage = flow.page
            val fitExisting = flow.ensureSpace(row.height)
            if (!fitExisting && previousPage != null && rowIndex > 0 && !headerNotified && layout.headerRowCount > 0) {
                notice(
                    ExportNoticeKind.LAYOUT_APPROXIMATION,
                    element.id,
                    "table header not repeated on continuation page",
                )
                headerNotified = true
            }
            if (row.height > flow.contentHeight + 0.01) {
                notice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "table row exceeds page height; drawn beyond bottom margin")
            }
            drawTableRow(flow.page!!, flow.left, flow.cursorY, layout, rowIndex, payload.borderless)
            flow.cursorY += row.height
        }
        flow.cursorY += 6.0
        markExported(element)
    }

    private fun renderTableInRect(element: DocumentElement, canvas: PdfPageCanvas, rect: LayoutRect) {
        val payload = element.table
        if (payload == null) {
            notice(ExportNoticeKind.UNSUPPORTED_ELEMENT, element.id, "table payload missing")
            return
        }
        var top = rect.top
        payload.caption?.takeIf { it.isNotBlank() }?.let { caption ->
            val style = TextStyle(PdfFont.ITALIC, 9.0, 0xFF404040, TextAlignment.START)
            val encoded = encodeText(element, caption).text
            canvas.text(rect.left, top, PdfText.fitSingleLine(encoded, style.font, style.sizePt, rect.width), style.font, style.sizePt, style.colorArgb)
            top += 12.0
        }
        val layout = buildTableLayout(element, payload, rect.width) ?: return
        layout.rows.forEachIndexed { rowIndex, row ->
            drawTableRow(canvas, rect.left, top, layout, rowIndex, payload.borderless)
            top += row.height
        }
        if (top - rect.top > rect.height + 0.01) {
            notice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "table overflows source bounds")
        }
        markExported(element)
    }

    // ---- shapes ----

    private fun renderShapeFlow(element: DocumentElement, flow: FlowCursor) {
        val payload = element.shape
        val rect = boundsToRect(element.bounds)
        if (payload == null || rect == null) {
            notice(ExportNoticeKind.UNSUPPORTED_SHAPE, element.id, "shape has no usable bounds or payload")
            return
        }
        val width = min(rect.width, flow.contentWidth)
        val height = rect.height
        flow.ensureSpace(height + 6.0)
        val drawRect = LayoutRect(flow.left, flow.cursorY, width, height)
        if (drawShape(element, payload, flow.page!!, drawRect)) {
            markExported(element)
        }
        flow.cursorY += height + 6.0
    }

    private fun renderShapeInRect(element: DocumentElement, canvas: PdfPageCanvas, rect: LayoutRect) {
        val payload = element.shape
        if (payload == null) {
            notice(ExportNoticeKind.UNSUPPORTED_SHAPE, element.id, "shape payload missing")
            return
        }
        if (drawShape(element, payload, canvas, rect)) {
            markExported(element)
        }
    }

    private fun drawShape(
        element: DocumentElement,
        payload: ShapePayload,
        canvas: PdfPageCanvas,
        rect: LayoutRect,
    ): Boolean {
        if (payload.rotationDegrees != 0.0) {
            notice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "shape rotation not applied")
        }
        if (payload.zIndex != 0) {
            // Document order is preserved; z-index reordering is not applied.
            notice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "shape z-index not applied")
        }
        return when (payload.kind) {
            ShapeKind.RECTANGLE -> {
                drawShapeFillStroke(
                    fill = payload.fillColorArgb,
                    stroke = payload.strokeColorArgb,
                    strokeWidthPt = payload.strokeWidthPt,
                    fillOp = { color -> canvas.fillRect(rect.left, rect.top, rect.width, rect.height, color) },
                    strokeOp = { color, width -> canvas.strokeRect(rect.left, rect.top, rect.width, rect.height, color, width) },
                )
                true
            }

            ShapeKind.ELLIPSE -> {
                val fill = payload.fillColorArgb
                val stroke = payload.strokeColorArgb
                if (fill == null && stroke == null) {
                    canvas.ellipse(rect.left, rect.top, rect.width, rect.height, null, 0xFF000000, 0.5)
                } else {
                    canvas.ellipse(
                        rect.left,
                        rect.top,
                        rect.width,
                        rect.height,
                        fill,
                        stroke,
                        payload.strokeWidthPt?.takeIf { it > 0.0 } ?: 1.0,
                    )
                }
                true
            }

            ShapeKind.LINE -> {
                val color = payload.strokeColorArgb ?: 0xFF000000
                val width = payload.strokeWidthPt?.takeIf { it > 0.0 } ?: 1.0
                canvas.line(rect.left, rect.top, rect.right, rect.bottom, color, width)
                true
            }

            ShapeKind.PATH, ShapeKind.TEXT_BOX, ShapeKind.OTHER, ShapeKind.UNKNOWN -> {
                notice(ExportNoticeKind.UNSUPPORTED_SHAPE, element.id, "shape kind ${payload.kind.name}")
                false
            }
        }
    }

    private inline fun drawShapeFillStroke(
        fill: Long?,
        stroke: Long?,
        strokeWidthPt: Double?,
        fillOp: (Long) -> Unit,
        strokeOp: (Long, Double) -> Unit,
    ) {
        if (fill == null && stroke == null) {
            strokeOp(0xFF000000, 0.5)
            return
        }
        if (fill != null) fillOp(fill)
        if (stroke != null) strokeOp(stroke, strokeWidthPt?.takeIf { it > 0.0 } ?: 1.0)
    }

    // ---- charts ----

    private val chartPalette = listOf(
        0xFF4F81BD,
        0xFFC0504D,
        0xFF9BBB59,
        0xFF8064A2,
        0xFF4BACC6,
        0xFFF79646,
    )

    private fun toEditableChart(element: DocumentElement, payload: ChartPayload): EditableChart = EditableChart(
        elementId = element.id,
        kind = payload.kind,
        title = payload.title.orEmpty(),
        categories = payload.categories,
        series = payload.series.map { series ->
            EditableChartSeries(
                name = series.name,
                values = series.values,
                unit = series.unit.orEmpty(),
                sourceSeries = series,
            )
        },
        sourceChart = payload,
    )

    private fun renderChartFlow(element: DocumentElement, flow: FlowCursor) {
        val payload = element.chart
        if (payload == null) {
            notice(ExportNoticeKind.UNSUPPORTED_CHART, element.id, "chart payload missing")
            return
        }
        val preview = chartPreview(toEditableChart(element, payload))
        if (!preview.drawable) {
            notice(
                ExportNoticeKind.UNSUPPORTED_CHART,
                element.id,
                "chart kind ${payload.kind.name} or data is not drawable",
            )
            flow.ensureSpace(40.0)
            drawPlaceholder(flow.page!!, LayoutRect(flow.left, flow.cursorY, min(flow.contentWidth, 240.0), 36.0), "[Chart unavailable]")
            flow.cursorY += 42.0
            return
        }
        val height = min(180.0, flow.contentHeight)
        flow.ensureSpace(height + 6.0)
        drawChart(element, preview, flow.page!!, LayoutRect(flow.left, flow.cursorY, flow.contentWidth, height))
        flow.cursorY += height + 6.0
        markExported(element)
    }

    private fun renderChartInRect(element: DocumentElement, canvas: PdfPageCanvas, rect: LayoutRect) {
        val payload = element.chart
        if (payload == null) {
            notice(ExportNoticeKind.UNSUPPORTED_CHART, element.id, "chart payload missing")
            return
        }
        val preview = chartPreview(toEditableChart(element, payload))
        if (!preview.drawable) {
            notice(
                ExportNoticeKind.UNSUPPORTED_CHART,
                element.id,
                "chart kind ${payload.kind.name} or data is not drawable",
            )
            drawPlaceholder(canvas, rect, "[Chart unavailable]")
            return
        }
        drawChart(element, preview, canvas, rect)
        markExported(element)
    }

    private fun drawChart(
        element: DocumentElement,
        preview: ChartPreview,
        canvas: PdfPageCanvas,
        rect: LayoutRect,
    ) {
        notice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "chart styling, axes and labels approximated")
        var top = rect.top
        preview.title?.takeIf { it.isNotBlank() }?.let { title ->
            val encoded = encodeText(element, title).text
            val font = PdfFont.BOLD
            val size = 11.0
            val line = PdfText.fitSingleLine(encoded, font, size, rect.width)
            canvas.text(rect.left, top, line, font, size, 0xFF000000)
            if (line != encoded) {
                notice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "chart title truncated to bounds")
            }
            top += 16.0
        }
        if (preview.series.isNotEmpty() && top + 12.0 <= rect.bottom) {
            var x = rect.left
            preview.series.forEachIndexed { seriesIndex, series ->
                val color = chartPalette[seriesIndex % chartPalette.size]
                val label = PdfText.fitSingleLine(
                    encodeText(element, series.name).text,
                    PdfFont.REGULAR,
                    8.0,
                    rect.width,
                )
                val labelWidth = PdfText.widthPt(label, PdfFont.REGULAR, 8.0) + 14.0
                if (x + labelWidth <= rect.right || x == rect.left) {
                    canvas.fillRect(x, top + 1.0, 8.0, 8.0, color)
                    canvas.text(x + 11.0, top, label, PdfFont.REGULAR, 8.0, 0xFF000000)
                    x += labelWidth
                }
            }
            top += 12.0
        }
        val plot = LayoutRect(
            left = rect.left + 28.0,
            top = top + 4.0,
            width = (rect.right - rect.left - 34.0).coerceAtLeast(8.0),
            height = (rect.bottom - top - 22.0).coerceAtLeast(8.0),
        )
        val categoryCount = preview.categoryCount.coerceAtLeast(1)
        if (preview.kind == ChartKind.PIE) {
            drawPie(canvas, plot, element, preview)
        } else {
            preview.baselineFraction?.let { baselineFraction ->
                val baselineY = plot.top + (1.0 - baselineFraction.toDouble()) * plot.height
                canvas.line(plot.left, baselineY, plot.right, baselineY, 0xFFBBBBBB, 0.5)
            }
            val slotWidth = plot.width / categoryCount
            preview.categories.forEachIndexed { index, category ->
                if (index < categoryCount) {
                    val label = PdfText.fitSingleLine(
                        encodeText(element, category).text,
                        PdfFont.REGULAR,
                        7.0,
                        (slotWidth - 2.0).coerceAtLeast(4.0),
                    )
                    val centerX = plot.left + (index + 0.5) * slotWidth
                    canvas.text(centerX - PdfText.widthPt(label, PdfFont.REGULAR, 7.0) / 2.0, plot.bottom + 3.0, label, PdfFont.REGULAR, 7.0, 0xFF404040)
                }
            }
            when (preview.kind) {
                ChartKind.BAR -> {
                    preview.series.forEachIndexed { seriesIndex, series ->
                        val color = chartPalette[seriesIndex % chartPalette.size]
                        val barGroupWidth = slotWidth * 0.72
                        val barWidth = (barGroupWidth / preview.series.size.coerceAtLeast(1)).coerceAtLeast(0.5)
                        series.values.forEach { value ->
                            val topFraction = maxOf(value.valueFraction, preview.baselineFraction ?: 0f).toDouble()
                            val bottomFraction = minOf(value.valueFraction, preview.baselineFraction ?: 0f).toDouble()
                            val x = plot.left + value.categoryIndex * slotWidth + (slotWidth - barGroupWidth) / 2.0 + seriesIndex * barWidth
                            val yTop = plot.top + (1.0 - topFraction) * plot.height
                            val yBottom = plot.top + (1.0 - bottomFraction) * plot.height
                            canvas.fillRect(x, yTop, barWidth, (yBottom - yTop).coerceAtLeast(0.5), color)
                        }
                    }
                }

                ChartKind.LINE, ChartKind.SCATTER, ChartKind.AREA -> {
                    if (preview.kind == ChartKind.AREA) {
                        notice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "area chart fill approximated as line")
                    }
                    preview.series.forEachIndexed { seriesIndex, series ->
                        val color = chartPalette[seriesIndex % chartPalette.size]
                        val byCategory = series.values.associateBy { it.categoryIndex }
                        var previous: Pair<Int, Pair<Double, Double>>? = null
                        for (index in 0 until categoryCount) {
                            val value = byCategory[index] ?: continue
                            val x = plot.left + (index + 0.5) * slotWidth
                            val y = plot.top + (1.0 - value.valueFraction.toDouble()) * plot.height
                            if (preview.kind == ChartKind.LINE || preview.kind == ChartKind.AREA) {
                                previous?.let { (prevIndex, prevPoint) ->
                                    if (prevIndex == index - 1) {
                                        canvas.line(prevPoint.first, prevPoint.second, x, y, color, 1.2)
                                    }
                                }
                            }
                            if (preview.kind == ChartKind.SCATTER) {
                                canvas.ellipse(x - 2.5, y - 2.5, 5.0, 5.0, color, null, 0.0)
                            }
                            previous = index to (x to y)
                        }
                    }
                }

                else -> Unit
            }
        }
    }

    private fun drawPie(
        canvas: PdfPageCanvas,
        plot: LayoutRect,
        element: DocumentElement,
        preview: ChartPreview,
    ) {
        val series = preview.series.firstOrNull() ?: return
        val centerX = plot.left + plot.width / 2.0
        val centerY = plot.top + plot.height / 2.0
        val radius = min(plot.width, plot.height) / 2.0 - 2.0
        if (radius <= 0.0) return
        var startDegrees = -90.0
        series.values.forEach { value ->
            val fraction = value.pieFraction?.toDouble() ?: return@forEach
            val sweep = fraction * 360.0
            if (sweep <= 0.0) return@forEach
            val color = chartPalette[value.categoryIndex % chartPalette.size]
            if (sweep >= 359.999) {
                canvas.ellipse(centerX - radius, centerY - radius, radius * 2.0, radius * 2.0, color, null, 0.0)
            } else {
                val steps = maxOf(6, ceil(sweep / 10.0).toInt())
                val points = mutableListOf(centerX to centerY)
                for (step in 0..steps) {
                    val degrees = startDegrees + sweep * step / steps
                    val radians = Math.toRadians(degrees)
                    points += (centerX + radius * cos(radians)) to (centerY + radius * sin(radians))
                }
                canvas.fillPolygon(points, color)
            }
            startDegrees += sweep
        }
    }

    // ---- bookkeeping ----

    private fun notice(kind: ExportNoticeKind, elementId: String? = null, detail: String? = null) {
        notices += ExportNotice(kind, elementId, detail)
    }

    private fun markExported(element: DocumentElement) {
        exportedCounts[element.type] = (exportedCounts[element.type] ?: 0) + 1
    }
}
