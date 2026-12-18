package com.universaldocumentstudio.app.data.export

import com.universaldocumentstudio.app.domain.export.ExportFailureReason
import com.universaldocumentstudio.app.domain.export.ExportFormat
import com.universaldocumentstudio.app.domain.export.ExportNotice
import com.universaldocumentstudio.app.domain.export.ExportNoticeKind
import com.universaldocumentstudio.app.domain.export.ExportNoticeKind.ASSET_LIMIT_EXCEEDED
import com.universaldocumentstudio.app.domain.export.ExportNoticeKind.FONT_SUBSTITUTED
import com.universaldocumentstudio.app.domain.export.ExportNoticeKind.LAYOUT_APPROXIMATION
import com.universaldocumentstudio.app.domain.export.ExportNoticeKind.MISSING_ASSET
import com.universaldocumentstudio.app.domain.export.ExportReport
import com.universaldocumentstudio.app.domain.export.ExportedImage
import com.universaldocumentstudio.app.domain.export.PptxExportLimits
import com.universaldocumentstudio.app.domain.export.PptxExportRequest
import com.universaldocumentstudio.app.domain.export.PptxExportResult
import com.universaldocumentstudio.app.domain.export.PptxExporter
import com.universaldocumentstudio.app.domain.ir.Bounds
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.DocumentIrValidator
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.LengthUnit
import com.universaldocumentstudio.app.domain.ir.ListItem
import com.universaldocumentstudio.app.domain.ir.PageSize
import com.universaldocumentstudio.app.domain.ir.TextPayload
import com.universaldocumentstudio.app.domain.ir.TextRun
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal const val NS_PPTX_P = "http://schemas.openxmlformats.org/presentationml/2006/main"
internal const val NS_PPTX_A = "http://schemas.openxmlformats.org/drawingml/2006/main"
internal const val NS_PPTX_R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
internal const val NS_PPTX_C = "http://schemas.openxmlformats.org/drawingml/2006/chart"
internal const val NS_PPTX_PKG_REL = "http://schemas.openxmlformats.org/package/2006/relationships"
internal const val NS_PPTX_CONTENT_TYPES = "http://schemas.openxmlformats.org/package/2006/content-types"
internal const val PPTX_EMU_PER_POINT = 12_700.0
internal const val REL_TYPE_PPTX_IMAGE =
    "http://schemas.openxmlformats.org/officeDocument/2006/relationships/image"
internal const val REL_TYPE_PPTX_CHART =
    "http://schemas.openxmlformats.org/officeDocument/2006/relationships/chart"
internal const val REL_TYPE_PPTX_HYPERLINK =
    "http://schemas.openxmlformats.org/officeDocument/2006/relationships/hyperlink"
internal const val REL_TYPE_PPTX_SLIDE_LAYOUT =
    "http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout"

internal fun pptxEscapeXml(value: String): String = buildString(value.length) {
    var index = 0
    while (index < value.length) {
        val char = value[index]
        when {
            char == '&' -> append("&amp;")
            char == '<' -> append("&lt;")
            char == '>' -> append("&gt;")
            char == '"' -> append("&quot;")
            char == '\'' -> append("&apos;")
            char == '\t' || char == '\n' || char == '\r' -> append(char)
            char.code < 0x20 -> append('\uFFFD')
            Character.isHighSurrogate(char) &&
                index + 1 < value.length &&
                Character.isLowSurrogate(value[index + 1]) -> {
                append(char)
                append(value[index + 1])
                index++
            }
            Character.isSurrogate(char) -> append('\uFFFD')
            else -> append(char)
        }
        index++
    }
}

internal fun pptxXmlBytes(value: String): ByteArray = value.toByteArray(Charsets.UTF_8)

internal fun pptxEmu(points: Double): Long =
    (points.coerceIn(-1_000_000.0, 1_000_000.0) * PPTX_EMU_PER_POINT).toLong()

internal fun pptxEmuNonNegative(points: Double): Long =
    (points.coerceIn(0.0, 1_000_000.0) * PPTX_EMU_PER_POINT).toLong()

private class PptxExportLimitException(
    val reason: ExportFailureReason,
    message: String,
) : Exception(message)

class PptxExportEngine(
    private val workDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val limits: PptxExportLimits = PptxExportLimits(),
) : PptxExporter {
    override suspend fun export(request: PptxExportRequest): PptxExportResult = withContext(workDispatcher) {
        ensureActive()
        val document = request.document
        val validationIssues = DocumentIrValidator.validate(document)
        if (validationIssues.isNotEmpty()) {
            val issue = validationIssues.first()
            return@withContext PptxExportResult.Failure(
                reason = ExportFailureReason.INVALID_DOCUMENT,
                detail = "${issue.path}: ${issue.message}",
            )
        }
        val elements = exportElements(document)
        if (document.pages.isEmpty() && elements.isEmpty()) {
            return@withContext PptxExportResult.Failure(
                reason = ExportFailureReason.EMPTY_DOCUMENT,
                detail = "document has no page or section elements",
            )
        }
        if (elements.size > limits.maxElements) {
            return@withContext PptxExportResult.Failure(
                reason = ExportFailureReason.ELEMENT_LIMIT_EXCEEDED,
                detail = "element count ${elements.size} exceeds ${limits.maxElements}",
            )
        }
        for (element in elements) {
            ensureActive()
            if (element.type == ElementType.TABLE) {
                val table = element.table ?: continue
                if (table.rows.size > limits.maxTableRows) {
                    return@withContext PptxExportResult.Failure(
                        reason = ExportFailureReason.ELEMENT_LIMIT_EXCEEDED,
                        detail = "table row count ${table.rows.size} exceeds ${limits.maxTableRows}",
                    )
                }
                val cells = table.rows.sumOf { it.cells.size }
                if (cells > limits.maxTableCells) {
                    return@withContext PptxExportResult.Failure(
                        reason = ExportFailureReason.ELEMENT_LIMIT_EXCEEDED,
                        detail = "table cell count $cells exceeds ${limits.maxTableCells}",
                    )
                }
            }
        }

        val context = currentCoroutineContext()
        val builder = PptxPackageBuilder(document, request.images, limits) { context.ensureActive() }
        try {
            val bytes = builder.build()
            currentCoroutineContext().ensureActive()
            if (bytes.size > limits.maxOutputBytes) {
                return@withContext PptxExportResult.Failure(
                    reason = ExportFailureReason.OUTPUT_TOO_LARGE,
                    detail = "PPTX output ${bytes.size} bytes exceeds ${limits.maxOutputBytes}",
                    report = builder.report(bytes.size, false),
                )
            }
            val issues = PptxOutputValidator.validate(bytes, limits)
            val report = builder.report(bytes.size, issues.isEmpty())
            if (issues.isNotEmpty()) {
                PptxExportResult.Failure(
                    reason = ExportFailureReason.OUTPUT_VALIDATION_FAILED,
                    detail = issues.first(),
                    report = report,
                )
            } else {
                PptxExportResult.Success(bytes, report)
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (limitError: PptxExportLimitException) {
            PptxExportResult.Failure(
                reason = limitError.reason,
                detail = limitError.message,
                report = builder.report(0, false),
            )
        } catch (error: Exception) {
            PptxExportResult.Failure(
                reason = ExportFailureReason.EXPORT_FAILED,
                detail = error.javaClass.simpleName,
                report = builder.report(0, false),
            )
        }
    }

    private fun exportElements(document: DocumentIr): List<DocumentElement> {
        val seen = mutableSetOf<String>()
        val result = mutableListOf<DocumentElement>()
        document.pages.forEach { page ->
            page.elements.forEach { element ->
                if (seen.add(element.id)) result.add(element)
            }
        }
        document.sections.forEach { section ->
            section.elements.forEach { element ->
                if (seen.add(element.id)) result.add(element)
            }
        }
        return result
    }
}

private data class PptxBoundsPt(
    val x: Double,
    val y: Double,
    val width: Double,
    val height: Double,
)

private class PptxPackageBuilder(
    override val document: DocumentIr,
    override val images: Map<String, ExportedImage>,
    override val limits: PptxExportLimits,
    private val cancellationCheck: () -> Unit,
) : PptxRenderHost {
    private val notices = mutableListOf<ExportNotice>()
    private val exportedCounts = mutableMapOf<ElementType, Int>()
    private var exportedElementCount = 0
    private val fontFamilies = mutableSetOf<String>()
    private val imageFileNames = linkedMapOf<String, String>()
    private val imageSources = linkedMapOf<String, ExportedImage>()
    private val chartXmlParts = mutableListOf<ByteArray>()
    private var plannedSlides: List<PptxSlidePlan> = emptyList()
    private var resolvedSlideWidthPt = limits.defaultSlideWidthPt
    private var resolvedSlideHeightPt = limits.defaultSlideHeightPt

    override val slideWidthPt: Double get() = resolvedSlideWidthPt
    override val slideHeightPt: Double get() = resolvedSlideHeightPt

    override fun ensureActive() = cancellationCheck()

    override fun notice(kind: ExportNoticeKind, element: DocumentElement?, detail: String?) {
        notices += ExportNotice(kind = kind, elementId = element?.id, detail = detail)
    }

    override fun markExported(element: DocumentElement) {
        exportedElementCount++
        exportedCounts[element.type] = (exportedCounts[element.type] ?: 0) + 1
    }

    override fun markFont(family: String, element: DocumentElement) {
        if (fontFamilies.add(family)) {
            notice(FONT_SUBSTITUTED, element, "$family (referenced by name; not embedded)")
        }
    }

    override fun existingImageFileName(assetId: String): String? = imageFileNames[assetId]

    override fun canAddImage(): Boolean = imageFileNames.size < limits.maxImages

    override fun internImage(assetId: String, image: ExportedImage): String {
        val fileName = imageFileNames.getOrPut(assetId) { "image${imageFileNames.size + 1}.png" }
        imageSources[assetId] = image
        return fileName
    }

    override fun internChart(xml: ByteArray): String {
        chartXmlParts += xml
        return "chart${chartXmlParts.size}.xml"
    }

    fun report(outputByteCount: Int, outputValidated: Boolean): ExportReport = ExportReport(
        format = ExportFormat.PPTX,
        pageCount = plannedSlides.size,
        exportedElementCount = exportedElementCount,
        exportedElementCounts = exportedCounts.toMap(),
        notices = notices.toList(),
        outputByteCount = outputByteCount,
        outputValidated = outputValidated,
    )

    fun build(): ByteArray {
        ensureActive()
        planSlides()
        val renderedSlides = plannedSlides.mapIndexed { index, plan ->
            ensureActive()
            val renderer = PptxSlideRenderer(this, index + 1, plan)
            PptxRenderedSlide(renderer.render(), renderer.relationshipsXml())
        }
        ensureActive()
        val encodedImages = imageSources.entries.associate { (assetId, image) ->
            ensureActive()
            imageFileNames.getValue(assetId) to ExportPngEncoder.encode(image)
        }
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zipEntry(zip, "[Content_Types].xml", contentTypesXml(renderedSlides.size))
            zipEntry(zip, "_rels/.rels", rootRelationshipsXml())
            zipEntry(zip, "docProps/core.xml", corePropertiesXml())
            zipEntry(zip, "docProps/app.xml", appPropertiesXml(renderedSlides.size))
            zipEntry(zip, "ppt/presentation.xml", presentationXml())
            zipEntry(zip, "ppt/_rels/presentation.xml.rels", presentationRelationshipsXml(renderedSlides.size))
            zipEntry(zip, "ppt/presProps.xml", presPropsXml())
            zipEntry(zip, "ppt/viewProps.xml", viewPropsXml())
            zipEntry(zip, "ppt/tableStyles.xml", tableStylesXml())
            zipEntry(zip, "ppt/slideMasters/slideMaster1.xml", slideMasterXml())
            zipEntry(zip, "ppt/slideMasters/_rels/slideMaster1.xml.rels", slideMasterRelationshipsXml())
            zipEntry(zip, "ppt/slideLayouts/slideLayout1.xml", slideLayoutXml())
            zipEntry(zip, "ppt/slideLayouts/_rels/slideLayout1.xml.rels", slideLayoutRelationshipsXml())
            zipEntry(zip, "ppt/theme/theme1.xml", themeXml())
            renderedSlides.forEachIndexed { index, slide ->
                val number = index + 1
                zipEntry(zip, "ppt/slides/slide$number.xml", slide.xml)
                zipEntry(zip, "ppt/slides/_rels/slide$number.xml.rels", slide.relsXml)
            }
            chartXmlParts.forEachIndexed { index, chart ->
                zipEntry(zip, "ppt/charts/chart${index + 1}.xml", chart)
            }
            encodedImages.forEach { (fileName, pngBytes) ->
                zipEntry(zip, "ppt/media/$fileName", pngBytes)
            }
        }
        return output.toByteArray()
    }

    private fun zipEntry(zip: ZipOutputStream, name: String, bytes: ByteArray) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(bytes)
        zip.closeEntry()
    }

    private fun sizeToPoints(size: PageSize): Pair<Double, Double>? {
        if (!size.width.isFinite() || !size.height.isFinite()) return null
        if (size.width <= 0.0 || size.height <= 0.0) return null
        val width = when (size.unit) {
            LengthUnit.POINT -> size.width
            LengthUnit.PIXEL -> size.width * 0.75
            LengthUnit.EMU -> size.width / PPTX_EMU_PER_POINT
            LengthUnit.PERCENT, LengthUnit.UNKNOWN -> return null
        }
        val height = when (size.unit) {
            LengthUnit.POINT -> size.height
            LengthUnit.PIXEL -> size.height * 0.75
            LengthUnit.EMU -> size.height / PPTX_EMU_PER_POINT
            LengthUnit.PERCENT, LengthUnit.UNKNOWN -> return null
        }
        if (!width.isFinite() || !height.isFinite() || width <= 0.0 || height <= 0.0) return null
        return width to height
    }

    private fun convertBounds(bounds: Bounds): PptxBoundsPt? {
        if (!bounds.x.isFinite() || !bounds.y.isFinite() ||
            !bounds.width.isFinite() || !bounds.height.isFinite()
        ) {
            return null
        }
        return when (bounds.unit) {
            LengthUnit.POINT -> PptxBoundsPt(bounds.x, bounds.y, bounds.width, bounds.height)
            LengthUnit.PIXEL -> PptxBoundsPt(
                bounds.x * 0.75,
                bounds.y * 0.75,
                bounds.width * 0.75,
                bounds.height * 0.75,
            )
            LengthUnit.EMU -> PptxBoundsPt(
                bounds.x / PPTX_EMU_PER_POINT,
                bounds.y / PPTX_EMU_PER_POINT,
                bounds.width / PPTX_EMU_PER_POINT,
                bounds.height / PPTX_EMU_PER_POINT,
            )
            LengthUnit.PERCENT, LengthUnit.UNKNOWN -> null
        }
    }

    private fun planSlides() {
        val sortedPages = document.pages.sortedBy { it.index }
        val requestedSize = sortedPages.firstOrNull()?.size ?: document.documentSettings.pageSize
        val resolved = requestedSize?.let { sizeToPoints(it) }
        if (requestedSize != null && resolved == null) {
            notice(
                LAYOUT_APPROXIMATION,
                null,
                "page size unit ${requestedSize.unit.name} not supported; default slide size used",
            )
        }
        if (resolved != null) {
            if (resolved.first > limits.maxSlideDimensionPt ||
                resolved.second > limits.maxSlideDimensionPt
            ) {
                throw PptxExportLimitException(
                    ExportFailureReason.PAGE_LIMIT_EXCEEDED,
                    "slide size ${resolved.first}x${resolved.second} pt exceeds " +
                        "${limits.maxSlideDimensionPt} pt",
                )
            }
            resolvedSlideWidthPt = resolved.first
            resolvedSlideHeightPt = resolved.second
        } else {
            resolvedSlideWidthPt = limits.defaultSlideWidthPt
            resolvedSlideHeightPt = limits.defaultSlideHeightPt
        }
        if (sortedPages.size > 1 && sortedPages.any { page ->
                val points = sizeToPoints(page.size)
                points == null ||
                    kotlin.math.abs(points.first - resolvedSlideWidthPt) > 0.5 ||
                    kotlin.math.abs(points.second - resolvedSlideHeightPt) > 0.5
            }
        ) {
            notice(
                LAYOUT_APPROXIMATION,
                null,
                "pages with differing sizes mapped to the first page size",
            )
        }

        val top = limits.marginPt
        val left = limits.marginPt
        val contentWidth = (resolvedSlideWidthPt - left * 2.0).coerceAtLeast(1.0)
        val contentHeight = (resolvedSlideHeightPt - top * 2.0).coerceAtLeast(1.0)
        val seen = mutableSetOf<String>()
        val planned = mutableListOf<PptxSlidePlan>()
        sortedPages.forEach { page ->
            ensureActive()
            val placed = mutableListOf<PlacedPptxElement>()
            var cursorY = top
            page.elements.forEach { element ->
                if (!seen.add(element.id)) return@forEach
                val rawBounds = element.bounds
                val converted = rawBounds?.let { convertBounds(it) }
                if (rawBounds != null && converted == null) {
                    notice(
                        LAYOUT_APPROXIMATION,
                        element,
                        "bounds unit ${rawBounds.unit.name} not supported; flow placement used",
                    )
                }
                if (converted != null && converted.width > 0.0 && converted.height > 0.0) {
                    val x = converted.x.coerceAtLeast(0.0)
                    val y = converted.y.coerceAtLeast(0.0)
                    placed += PlacedPptxElement(element, x, y, converted.width, converted.height)
                    if (y + converted.height + 4.0 > cursorY) cursorY = y + converted.height + 4.0
                    if (x + converted.width > resolvedSlideWidthPt + 0.5 ||
                        y + converted.height > resolvedSlideHeightPt + 0.5
                    ) {
                        notice(
                            LAYOUT_APPROXIMATION,
                            element,
                            "element bounds extend beyond slide; exported without clipping",
                        )
                    }
                } else {
                    var height = estimateElementHeight(element, contentWidth, contentHeight)
                    if (height > contentHeight) {
                        height = contentHeight
                        notice(
                            LAYOUT_APPROXIMATION,
                            element,
                            "element height exceeds slide content area and was clamped",
                        )
                    }
                    height = height.coerceAtLeast(1.0)
                    val maxY = (top + contentHeight - height).coerceAtLeast(top)
                    val y = cursorY.coerceAtMost(maxY)
                    if (cursorY > maxY + 0.01) {
                        notice(
                            LAYOUT_APPROXIMATION,
                            element,
                            "content exceeds fixed page bounds; positioned within slide",
                        )
                    }
                    placed += PlacedPptxElement(element, left, y, contentWidth, height)
                    cursorY = y + height + 6.0
                }
            }
            planned += PptxSlidePlan(placed, page.backgroundColorArgb)
        }
        val fixedSlideCount = planned.size
        document.sections.sortedBy { it.order }.forEach { section ->
            ensureActive()
            val sectionElements = mutableListOf<DocumentElement>()
            section.elements.forEach { if (seen.add(it.id)) sectionElements += it }
            if (sectionElements.isEmpty()) return@forEach
            var cursorY = top
            var current = mutableListOf<PlacedPptxElement>()
            fun flush() {
                if (current.isNotEmpty()) {
                    planned += PptxSlidePlan(current.toList(), null)
                    current = mutableListOf()
                }
            }
            sectionElements.forEach { element ->
                var height = estimateElementHeight(element, contentWidth, contentHeight)
                if (height > contentHeight) {
                    height = contentHeight
                    notice(
                        LAYOUT_APPROXIMATION,
                        element,
                        "element height exceeds slide content area and was clamped",
                    )
                }
                height = height.coerceAtLeast(1.0)
                if (cursorY > top + 0.01 && cursorY + height > top + contentHeight + 0.01) {
                    flush()
                    cursorY = top
                }
                current += PlacedPptxElement(element, left, cursorY, contentWidth, height)
                cursorY += height + 6.0
            }
            flush()
        }
        val flowSlideCount = planned.size - fixedSlideCount
        if (flowSlideCount > 0) {
            notice(
                LAYOUT_APPROXIMATION,
                null,
                "flow content paginated into slides with estimated element heights",
            )
        }
        if (fixedSlideCount > 0 && flowSlideCount > 0) {
            notice(
                LAYOUT_APPROXIMATION,
                null,
                "hybrid document: fixed slides exported before flow content",
            )
        }
        if (planned.isEmpty()) {
            throw PptxExportLimitException(
                ExportFailureReason.EMPTY_DOCUMENT,
                "document produced no slides",
            )
        }
        plannedSlides = planned
        if (planned.size > limits.maxSlides) {
            throw PptxExportLimitException(
                ExportFailureReason.PAGE_LIMIT_EXCEEDED,
                "slide count ${planned.size} exceeds ${limits.maxSlides}",
            )
        }
    }

    private fun estimateElementHeight(
        element: DocumentElement,
        contentWidth: Double,
        contentHeight: Double,
    ): Double = when (element.type) {
        ElementType.PARAGRAPH,
        ElementType.HEADING,
        ElementType.LIST,
        ElementType.HEADER,
        ElementType.FOOTER,
        ElementType.FOOTNOTE,
        ElementType.NOTE,
        ElementType.COMMENT,
        ElementType.HIGHLIGHT -> {
            val defaultSize = if (element.type == ElementType.HEADING) 28.0 else 18.0
            val list = element.list
            if (element.type == ElementType.LIST && list != null && list.items.isNotEmpty()) {
                estimateListHeight(list.items, 0)
            } else {
                estimateTextHeight(element.text, defaultSize, contentWidth)
            }
        }
        ElementType.TABLE -> {
            val table = element.table
            val rows = table?.rows?.size ?: 0
            val caption = if (!table?.caption.isNullOrBlank()) 18.0 else 0.0
            (rows.coerceAtLeast(1) * 22.0 + caption).coerceAtLeast(22.0)
        }
        ElementType.IMAGE, ElementType.FIGURE -> {
            val assetId = element.image?.assetId ?: element.figure?.assetId
            val image = assetId?.let { images[it] }
            val aspect = if (image != null && image.heightPx > 0) {
                image.widthPx.toDouble() / image.heightPx.toDouble()
            } else {
                1.5
            }
            val picture = (contentWidth / aspect.coerceAtLeast(0.05))
                .coerceIn(36.0, contentHeight)
            val caption = element.figure?.caption
            picture + if (!caption.isNullOrBlank()) 18.0 else 0.0
        }
        ElementType.SHAPE -> 120.0
        ElementType.CHART -> (contentHeight * 0.6).coerceIn(120.0, 360.0)
        ElementType.GROUP -> 1.0
        ElementType.CONNECTOR, ElementType.EQUATION, ElementType.UNKNOWN -> 18.0
    }

    private fun estimateListHeight(items: List<ListItem>, depth: Int): Double {
        var height = 0.0
        items.forEach { item ->
            val text = item.runs.joinToString("") { it.text }
            val lines = (text.length / 70) + 1
            height += lines.coerceAtLeast(1) * 23.0 + 4.0
            if (item.children.isNotEmpty()) {
                height += estimateListHeight(item.children, depth + 1)
            }
        }
        return height.coerceAtLeast(18.0)
    }

    private fun estimateTextHeight(
        text: TextPayload?,
        defaultSize: Double,
        contentWidth: Double,
    ): Double {
        if (text == null) return 18.0
        val plain = if (text.runs.isNotEmpty()) {
            text.runs.joinToString("") { it.text }
        } else {
            text.plainText
        }
        val charsPerLine = (contentWidth / (defaultSize * 0.55)).coerceAtLeast(1.0)
        var lines = 0
        plain.split('\n').forEach { segment ->
            lines += kotlin.math.max(1, kotlin.math.ceil(segment.length / charsPerLine).toInt())
        }
        val listInfo = text.listInfo
        val baseSize = if (listInfo != null) 18.0 else defaultSize
        val lineHeight = if (listInfo != null) 18.0 * 1.3 else defaultSize * 1.3
        return (lines.coerceAtLeast(1) * lineHeight + 6.0).coerceAtLeast(baseSize)
    }

    private fun contentTypesXml(slideCount: Int): ByteArray {
        val slideOverrides = (1..slideCount).joinToString("") { number ->
            """<Override PartName="/ppt/slides/slide$number.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>"""
        }
        val chartOverrides = (1..chartXmlParts.size).joinToString("") { number ->
            """<Override PartName="/ppt/charts/chart$number.xml" ContentType="application/vnd.openxmlformats-officedocument.drawingml.chart+xml"/>"""
        }
        return pptxXmlBytes(
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                """<Types xmlns="$NS_PPTX_CONTENT_TYPES">""" +
                """<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""" +
                """<Default Extension="xml" ContentType="application/xml"/>""" +
                """<Default Extension="png" ContentType="image/png"/>""" +
                """<Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>""" +
                """<Override PartName="/ppt/slideMasters/slideMaster1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml"/>""" +
                """<Override PartName="/ppt/slideLayouts/slideLayout1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml"/>""" +
                """<Override PartName="/ppt/theme/theme1.xml" ContentType="application/vnd.openxmlformats-officedocument.theme+xml"/>""" +
                """<Override PartName="/ppt/presProps.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presProps+xml"/>""" +
                """<Override PartName="/ppt/viewProps.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.viewProps+xml"/>""" +
                """<Override PartName="/ppt/tableStyles.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.tableStyles+xml"/>""" +
                """<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>""" +
                """<Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/>""" +
                slideOverrides +
                chartOverrides +
                "</Types>",
        )
    }

    private fun rootRelationshipsXml(): ByteArray = pptxXmlBytes(
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="$NS_PPTX_PKG_REL">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/>""" +
            """<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>""" +
            """<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/>""" +
            "</Relationships>",
    )

    private fun corePropertiesXml(): ByteArray {
        val title = pptxEscapeXml(document.title)
        val author = pptxEscapeXml(document.metadata.author.orEmpty())
        val subject = pptxEscapeXml(document.metadata.subject.orEmpty())
        return pptxXmlBytes(
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                """<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">""" +
                "<dc:title>$title</dc:title><dc:creator>$author</dc:creator><dc:subject>$subject</dc:subject>" +
                "</cp:coreProperties>",
        )
    }

    private fun appPropertiesXml(slideCount: Int): ByteArray = pptxXmlBytes(
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties" xmlns:vt="http://schemas.openxmlformats.org/officeDocument/2006/docPropsVTypes">""" +
            "<Application>Universal Document Studio</Application><Slides>$slideCount</Slides>" +
            "</Properties>",
    )

    private fun presentationXml(): ByteArray {
        val cx = pptxEmuNonNegative(resolvedSlideWidthPt).coerceAtLeast(12_700L)
        val cy = pptxEmuNonNegative(resolvedSlideHeightPt).coerceAtLeast(12_700L)
        val slideIds = plannedSlides.indices.joinToString("") { index ->
            """<p:sldId id="${256 + index}" r:id="rId${5 + index}"/>"""
        }
        return pptxXmlBytes(
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                """<p:presentation xmlns:a="$NS_PPTX_A" xmlns:r="$NS_PPTX_R" xmlns:p="$NS_PPTX_P" saveSubsetFonts="1">""" +
                """<p:sldMasterIdLst><p:sldMasterId id="2147483648" r:id="rId1"/></p:sldMasterIdLst>""" +
                "<p:sldIdLst>$slideIds</p:sldIdLst>" +
                """<p:sldSz cx="$cx" cy="$cy"/>""" +
                """<p:notesSz cx="6858000" cy="9144000"/>""" +
                "</p:presentation>",
        )
    }

    private fun presentationRelationshipsXml(slideCount: Int): ByteArray {
        val relationships = StringBuilder()
        relationships.append(
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="slideMasters/slideMaster1.xml"/>""",
        )
        relationships.append(
            """<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/presProps" Target="presProps.xml"/>""",
        )
        relationships.append(
            """<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/viewProps" Target="viewProps.xml"/>""",
        )
        relationships.append(
            """<Relationship Id="rId4" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/tableStyles" Target="tableStyles.xml"/>""",
        )
        for (index in 0 until slideCount) {
            val number = index + 1
            relationships.append(
                """<Relationship Id="rId${5 + index}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide$number.xml"/>""",
            )
        }
        return pptxXmlBytes(
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                """<Relationships xmlns="$NS_PPTX_PKG_REL">$relationships</Relationships>""",
        )
    }

    private fun presPropsXml(): ByteArray = pptxXmlBytes(
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<p:presentationPr xmlns:a="$NS_PPTX_A" xmlns:r="$NS_PPTX_R" xmlns:p="$NS_PPTX_P"/>""",
    )

    private fun viewPropsXml(): ByteArray = pptxXmlBytes(
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<p:viewPr xmlns:a="$NS_PPTX_A" xmlns:r="$NS_PPTX_R" xmlns:p="$NS_PPTX_P">""" +
            """<p:normalViewPr><p:restoredLeft sz="15620"/><p:restoredTop sz="94660"/></p:normalViewPr>""" +
            """<p:gridSpacing cx="76200" cy="76200"/>""" +
            "</p:viewPr>",
    )

    private fun tableStylesXml(): ByteArray = pptxXmlBytes(
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<a:tblStyleLst xmlns:a="$NS_PPTX_A" def="{5C22544A-7EE6-4342-B048-85BDC9FD1C3A}"/>""",
    )

    private fun slideMasterXml(): ByteArray = pptxXmlBytes(
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<p:sldMaster xmlns:a="$NS_PPTX_A" xmlns:r="$NS_PPTX_R" xmlns:p="$NS_PPTX_P">""" +
            """<p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>""" +
            """<p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>""" +
            "</p:spTree></p:cSld>" +
            """<p:clrMap bg1="lt1" tx1="dk1" bg2="lt2" tx2="dk2" accent1="accent1" accent2="accent2" accent3="accent3" accent4="accent4" accent5="accent5" accent6="accent6" hlink="hlink" folHlink="folHlink"/>""" +
            """<p:sldLayoutIdLst><p:sldLayoutId id="2147483649" r:id="rId1"/></p:sldLayoutIdLst>""" +
            "<p:txStyles><p:titleStyle/><p:bodyStyle/><p:otherStyle/></p:txStyles>" +
            "</p:sldMaster>",
    )

    private fun slideMasterRelationshipsXml(): ByteArray = pptxXmlBytes(
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="$NS_PPTX_PKG_REL">""" +
            """<Relationship Id="rId1" Type="$REL_TYPE_PPTX_SLIDE_LAYOUT" Target="../slideLayouts/slideLayout1.xml"/>""" +
            """<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme" Target="../theme/theme1.xml"/>""" +
            "</Relationships>",
    )

    private fun slideLayoutXml(): ByteArray = pptxXmlBytes(
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<p:sldLayout xmlns:a="$NS_PPTX_A" xmlns:r="$NS_PPTX_R" xmlns:p="$NS_PPTX_P" type="blank" preserve="1">""" +
            """<p:cSld name="Blank"><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>""" +
            """<p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>""" +
            "</p:spTree></p:cSld>" +
            "<p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr>" +
            "</p:sldLayout>",
    )

    private fun slideLayoutRelationshipsXml(): ByteArray = pptxXmlBytes(
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="$NS_PPTX_PKG_REL">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="../slideMasters/slideMaster1.xml"/>""" +
            "</Relationships>",
    )

    private fun themeXml(): ByteArray = pptxXmlBytes(
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<a:theme xmlns:a="$NS_PPTX_A" name="Office Theme">""" +
            "<a:themeElements>" +
            """<a:clrScheme name="Office">""" +
            """<a:dk1><a:sysClr val="windowText" lastClr="000000"/></a:dk1>""" +
            """<a:lt1><a:sysClr val="window" lastClr="FFFFFF"/></a:lt1>""" +
            """<a:dk2><a:srgbClr val="1F497D"/></a:dk2>""" +
            """<a:lt2><a:srgbClr val="EEECE1"/></a:lt2>""" +
            """<a:accent1><a:srgbClr val="4472C4"/></a:accent1>""" +
            """<a:accent2><a:srgbClr val="ED7D31"/></a:accent2>""" +
            """<a:accent3><a:srgbClr val="A5A5A5"/></a:accent3>""" +
            """<a:accent4><a:srgbClr val="FFC000"/></a:accent4>""" +
            """<a:accent5><a:srgbClr val="5B9BD5"/></a:accent5>""" +
            """<a:accent6><a:srgbClr val="70AD47"/></a:accent6>""" +
            """<a:hlink><a:srgbClr val="0563C1"/></a:hlink>""" +
            """<a:folHlink><a:srgbClr val="954F72"/></a:folHlink>""" +
            "</a:clrScheme>" +
            """<a:fontScheme name="Office">""" +
            """<a:majorFont><a:latin typeface="Calibri"/><a:ea typeface=""/><a:cs typeface=""/></a:majorFont>""" +
            """<a:minorFont><a:latin typeface="Calibri"/><a:ea typeface=""/><a:cs typeface=""/></a:minorFont>""" +
            "</a:fontScheme>" +
            """<a:fmtScheme name="Office">""" +
            "<a:fillStyleLst>" +
            """<a:solidFill><a:schemeClr val="phClr"/></a:solidFill>""" +
            """<a:solidFill><a:schemeClr val="phClr"/></a:solidFill>""" +
            """<a:solidFill><a:schemeClr val="phClr"/></a:solidFill>""" +
            "</a:fillStyleLst>" +
            "<a:lnStyleLst>" +
            """<a:ln w="9525"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln>""" +
            """<a:ln w="25400"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln>""" +
            """<a:ln w="38100"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln>""" +
            "</a:lnStyleLst>" +
            "<a:effectStyleLst>" +
            "<a:effectStyle><a:effectLst/></a:effectStyle>" +
            "<a:effectStyle><a:effectLst/></a:effectStyle>" +
            "<a:effectStyle><a:effectLst/></a:effectStyle>" +
            "</a:effectStyleLst>" +
            "<a:bgFillStyleLst>" +
            """<a:solidFill><a:schemeClr val="phClr"/></a:solidFill>""" +
            """<a:solidFill><a:schemeClr val="phClr"/></a:solidFill>""" +
            """<a:solidFill><a:schemeClr val="phClr"/></a:solidFill>""" +
            "</a:bgFillStyleLst>" +
            "</a:fmtScheme>" +
            "</a:themeElements>" +
            "<a:objectDefaults/><a:extraClrSchemeLst/>" +
            "</a:theme>",
    )
}
