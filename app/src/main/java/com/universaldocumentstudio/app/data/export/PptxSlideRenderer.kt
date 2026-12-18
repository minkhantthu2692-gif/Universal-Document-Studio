package com.universaldocumentstudio.app.data.export

import com.universaldocumentstudio.app.domain.export.ExportNoticeKind
import com.universaldocumentstudio.app.domain.export.ExportNoticeKind.ASSET_LIMIT_EXCEEDED
import com.universaldocumentstudio.app.domain.export.ExportNoticeKind.UNSUPPORTED_ANNOTATION
import com.universaldocumentstudio.app.domain.export.ExportNoticeKind.UNSUPPORTED_CHART
import com.universaldocumentstudio.app.domain.export.ExportNoticeKind.UNSUPPORTED_ELEMENT
import com.universaldocumentstudio.app.domain.export.ExportNoticeKind.UNSUPPORTED_HYPERLINK
import com.universaldocumentstudio.app.domain.export.ExportNoticeKind.UNSUPPORTED_SHAPE
import com.universaldocumentstudio.app.domain.export.ExportNoticeKind.LAYOUT_APPROXIMATION
import com.universaldocumentstudio.app.domain.export.ExportNoticeKind.MISSING_ASSET
import com.universaldocumentstudio.app.domain.export.ExportedImage
import com.universaldocumentstudio.app.domain.export.PptxExportLimits
import com.universaldocumentstudio.app.domain.ir.ChartKind
import com.universaldocumentstudio.app.domain.ir.ChartPayload
import com.universaldocumentstudio.app.domain.ir.ChartSeries
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.ImageFit
import com.universaldocumentstudio.app.domain.ir.InlineStyle
import com.universaldocumentstudio.app.domain.ir.ListInfo
import com.universaldocumentstudio.app.domain.ir.ListItem
import com.universaldocumentstudio.app.domain.ir.ShapeKind
import com.universaldocumentstudio.app.domain.ir.TableCell
import com.universaldocumentstudio.app.domain.ir.TablePayload
import com.universaldocumentstudio.app.domain.ir.TableRow
import com.universaldocumentstudio.app.domain.ir.TextAlignment
import com.universaldocumentstudio.app.domain.ir.TextPayload
import com.universaldocumentstudio.app.domain.ir.TextRun

internal interface PptxRenderHost {
    val limits: PptxExportLimits
    val images: Map<String, ExportedImage>
    val document: DocumentIr
    val slideWidthPt: Double
    val slideHeightPt: Double

    fun ensureActive()
    fun notice(kind: ExportNoticeKind, element: DocumentElement?, detail: String?)
    fun markExported(element: DocumentElement)
    fun markFont(family: String, element: DocumentElement)
    fun existingImageFileName(assetId: String): String?
    fun canAddImage(): Boolean
    fun internImage(assetId: String, image: ExportedImage): String
    fun internChart(xml: ByteArray): String
}

internal data class PlacedPptxElement(
    val element: DocumentElement,
    val xPt: Double,
    val yPt: Double,
    val widthPt: Double,
    val heightPt: Double,
)

internal class PptxSlidePlan(
    val placed: List<PlacedPptxElement>,
    val backgroundColorArgb: Long?,
)

internal class PptxRenderedSlide(
    val xml: ByteArray,
    val relsXml: ByteArray,
)

private data class PptxSlideRelationship(
    val id: String,
    val type: String,
    val target: String,
    val external: Boolean,
)

internal class PptxSlideRenderer(
    private val host: PptxRenderHost,
    private val slideNumber: Int,
    private val plan: PptxSlidePlan,
) {
    private val relationships = mutableListOf<PptxSlideRelationship>()
    private var nextShapeId = 2

    init {
        addRelationship(REL_TYPE_PPTX_SLIDE_LAYOUT, "../slideLayouts/slideLayout1.xml")
    }

    fun render(): ByteArray {
        val shapes = StringBuilder()
        plan.placed.forEach { placed ->
            host.ensureActive()
            shapes.append(renderElement(placed))
        }
        val background = plan.backgroundColorArgb?.let { argb ->
            "<p:bg><p:bgPr>${solidFillXml(argb)}<a:effectLst/></p:bgPr></p:bg>"
        }.orEmpty()
        val xml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<p:sld xmlns:a="$NS_PPTX_A" xmlns:r="$NS_PPTX_R" xmlns:p="$NS_PPTX_P" xmlns:c="$NS_PPTX_C">""" +
            "<p:cSld>$background<p:spTree>" +
            """<p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>""" +
            """<p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>""" +
            shapes.toString() +
            "</p:spTree></p:cSld>" +
            "<p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr>" +
            "</p:sld>"
        return pptxXmlBytes(xml)
    }

    fun relationshipsXml(): ByteArray {
        val body = relationships.joinToString("") { relationship ->
            val external = if (relationship.external) " TargetMode=\"External\"" else ""
            "<Relationship Id=\"${relationship.id}\" Type=\"${pptxEscapeXml(relationship.type)}\" " +
                "Target=\"${pptxEscapeXml(relationship.target)}\"$external/>"
        }
        return pptxXmlBytes(
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                "<Relationships xmlns=\"$NS_PPTX_PKG_REL\">$body</Relationships>",
        )
    }

    private fun addRelationship(type: String, target: String, external: Boolean = false): String {
        val id = "rId${relationships.size + 1}"
        relationships += PptxSlideRelationship(id, type, target, external)
        return id
    }

    private fun renderElement(placed: PlacedPptxElement): String {
        val element = placed.element
        return when (element.type) {
            ElementType.PARAGRAPH,
            ElementType.HEADING,
            ElementType.LIST,
            ElementType.HEADER,
            ElementType.FOOTER,
            ElementType.FOOTNOTE -> renderTextElement(placed)
            ElementType.TABLE -> renderTable(placed)
            ElementType.IMAGE, ElementType.FIGURE -> renderImage(placed)
            ElementType.SHAPE -> renderShape(placed)
            ElementType.GROUP -> {
                host.notice(LAYOUT_APPROXIMATION, element, "group exported as flattened shapes")
                ""
            }
            ElementType.CONNECTOR -> {
                host.notice(UNSUPPORTED_SHAPE, element, "CONNECTOR")
                ""
            }
            ElementType.CHART -> renderChart(placed)
            ElementType.EQUATION -> {
                host.notice(UNSUPPORTED_ELEMENT, element, "equation")
                ""
            }
            ElementType.COMMENT, ElementType.HIGHLIGHT, ElementType.NOTE -> {
                host.notice(UNSUPPORTED_ANNOTATION, element, element.type.name)
                ""
            }
            ElementType.UNKNOWN -> {
                host.notice(UNSUPPORTED_ELEMENT, element, "unknown")
                ""
            }
        }
    }

    private fun languageTag(): String =
        host.document.documentSettings.defaultLanguageTag?.takeIf { it.isNotBlank() } ?: "en-US"

    private fun solidFillXml(argb: Long): String {
        val rgb = (argb and 0xFFFFFFL).toString(16).uppercase().padStart(6, '0')
        val alpha = ((argb ushr 24) and 0xFFL).toInt()
        val alphaXml = if (alpha != 255) {
            "<a:alpha val=\"${alpha * 100_000 / 255}\"/>"
        } else {
            ""
        }
        return "<a:solidFill><a:srgbClr val=\"$rgb\">$alphaXml</a:srgbClr></a:solidFill>"
    }

    private fun rotationAttribute(degrees: Double): String {
        if (!degrees.isFinite()) return ""
        val normalized = ((degrees % 360.0) + 360.0) % 360.0
        val units = Math.round(normalized * 60_000.0)
        if (units == 0L || units >= 21_600_000L) return ""
        return " rot=\"$units\""
    }

    private fun renderTextElement(placed: PlacedPptxElement): String {
        val element = placed.element
        val heading = element.type == ElementType.HEADING
        val defaultSize = if (heading) 28.0 else 18.0
        val inherited = element.style?.inline
        val alignment = inherited?.alignment
        val language = languageTag()
        val list = element.list
        val text = element.text
        val paragraphs: String = when {
            element.type == ElementType.LIST && list != null && list.items.isNotEmpty() ->
                renderListItems(
                    element, list.items, list.ordered, 0, defaultSize, heading,
                    inherited, alignment, language,
                )
            text != null -> renderTextPayload(
                element, text, inherited, defaultSize, heading, alignment, language,
            )
            list != null -> renderListItems(
                element, list.items, list.ordered, 0, defaultSize, heading,
                inherited, alignment, language,
            )
            else -> {
                host.notice(UNSUPPORTED_ELEMENT, element, "missing text/list payload")
                return ""
            }
        }
        host.markExported(element)
        return textBoxXml(
            name = "Text ${nextShapeId}",
            paragraphsXml = paragraphs,
            xPt = placed.xPt,
            yPt = placed.yPt,
            widthPt = placed.widthPt,
            heightPt = placed.heightPt,
            rotationDegrees = 0.0,
        )
    }

    private fun renderTextPayload(
        element: DocumentElement,
        payload: TextPayload,
        inherited: InlineStyle?,
        defaultSizePt: Double,
        boldDefault: Boolean,
        alignment: TextAlignment?,
        language: String,
    ): String = renderParagraphXml(
        element = element,
        runs = payload.runs,
        plainFallback = payload.plainText,
        inherited = inherited,
        defaultSizePt = defaultSizePt,
        boldDefault = boldDefault,
        alignment = alignment ?: inherited?.alignment,
        listInfo = payload.listInfo,
        language = language,
    )

    private fun renderListItems(
        element: DocumentElement,
        items: List<ListItem>,
        ordered: Boolean,
        depth: Int,
        defaultSizePt: Double,
        boldDefault: Boolean,
        inherited: InlineStyle?,
        alignment: TextAlignment?,
        language: String,
    ): String {
        val builder = StringBuilder()
        items.forEach { item ->
            val level = (depth + item.level).coerceIn(0, 8)
            builder.append(
                renderParagraphXml(
                    element = element,
                    runs = item.runs,
                    plainFallback = "",
                    inherited = inherited,
                    defaultSizePt = defaultSizePt,
                    boldDefault = boldDefault,
                    alignment = alignment,
                    listInfo = ListInfo(ordered = ordered, level = level),
                    language = language,
                ),
            )
            if (item.children.isNotEmpty()) {
                builder.append(
                    renderListItems(
                        element, item.children, ordered, depth + 1, defaultSizePt,
                        boldDefault, inherited, alignment, language,
                    ),
                )
            }
        }
        return builder.toString()
    }

    private fun renderParagraphXml(
        element: DocumentElement,
        runs: List<TextRun>,
        plainFallback: String,
        inherited: InlineStyle?,
        defaultSizePt: Double,
        boldDefault: Boolean,
        alignment: TextAlignment?,
        listInfo: ListInfo?,
        language: String,
    ): String {
        val paragraphProperties = paragraphPropertiesXml(alignment, listInfo)
        val effectiveRuns = when {
            runs.isNotEmpty() -> runs
            plainFallback.isNotEmpty() -> listOf(TextRun(text = plainFallback))
            else -> emptyList()
        }
        val content = effectiveRuns.joinToString("") { run ->
            renderRunXml(
                element, run, inherited, defaultSizePt, boldDefault, language,
            )
        }
        return if (content.isEmpty()) {
            "<a:p>$paragraphProperties<a:endParaRPr lang=\"${pptxEscapeXml(language)}\"/></a:p>"
        } else {
            "<a:p>$paragraphProperties$content</a:p>"
        }
    }

    private fun paragraphPropertiesXml(
        alignment: TextAlignment?,
        listInfo: ListInfo?,
    ): String {
        val attributes = StringBuilder()
        val alignmentCode = when (alignment) {
            TextAlignment.START -> "l"
            TextAlignment.CENTER -> "ctr"
            TextAlignment.END -> "r"
            TextAlignment.JUSTIFY -> "just"
            TextAlignment.UNKNOWN, null -> null
        }
        if (alignmentCode != null) attributes.append(" algn=\"$alignmentCode\"")
        if (listInfo != null) {
            val level = listInfo.level.coerceIn(0, 8)
            attributes.append(" lvl=\"$level\" marL=\"${342_900 * (level + 1)}\" indent=\"-228_600\"")
        }
        if (attributes.isEmpty()) return ""
        val builder = StringBuilder()
        builder.append("<a:pPr").append(attributes).append(">")
        if (listInfo != null) {
            if (listInfo.ordered) {
                builder.append("<a:buAutoNum type=\"arabicPeriod\"/>")
            } else {
                val marker = listInfo.marker?.trim()?.take(1)?.takeIf { it.isNotEmpty() } ?: "•"
                builder.append("<a:buChar char=\"").append(pptxEscapeXml(marker)).append("\"/>")
            }
        }
        builder.append("</a:pPr>")
        return builder.toString()
    }

    private fun renderRunXml(
        element: DocumentElement,
        run: TextRun,
        inherited: InlineStyle?,
        defaultSizePt: Double,
        boldDefault: Boolean,
        language: String,
    ): String {
        val text = run.text
        if (text.isEmpty()) return ""
        val style = run.style
        val fontSize = (style?.fontSizePt ?: inherited?.fontSizePt ?: defaultSizePt)
            .takeIf { it.isFinite() && it > 0.0 } ?: defaultSizePt
        val bold = style?.bold ?: inherited?.bold ?: boldDefault
        val italic = style?.italic ?: inherited?.italic ?: false
        val underline = style?.underline ?: inherited?.underline ?: false
        val strike = style?.strikeThrough ?: inherited?.strikeThrough ?: false
        val color = style?.colorArgb ?: inherited?.colorArgb
        val family = style?.fontFamily ?: inherited?.fontFamily
        val attributes = StringBuilder()
        attributes.append(" lang=\"").append(pptxEscapeXml(language)).append("\"")
        attributes.append(" sz=\"").append((fontSize * 100.0).toInt().coerceIn(100, 40_000)).append("\"")
        if (bold) attributes.append(" b=\"1\"")
        if (italic) attributes.append(" i=\"1\"")
        if (underline) attributes.append(" u=\"sng\"")
        if (strike) attributes.append(" strike=\"sngStrike\"")
        val children = StringBuilder()
        if (color != null) children.append(solidFillXml(color))
        if (!family.isNullOrBlank()) {
            val clean = family.trim()
            host.markFont(clean, element)
            children.append("<a:latin typeface=\"").append(pptxEscapeXml(clean)).append("\"/>")
        }
        val hyperlink = run.hyperlink
        if (hyperlink != null) {
            val target = hyperlink.target.trim()
            if (target.isEmpty()) {
                host.notice(UNSUPPORTED_HYPERLINK, element, "blank hyperlink target")
            } else {
                val rid = addRelationship(REL_TYPE_PPTX_HYPERLINK, target, external = true)
                val tooltip = hyperlink.tooltip?.takeIf { it.isNotBlank() }?.let {
                    " tooltip=\"${pptxEscapeXml(it)}\""
                }.orEmpty()
                children.append("<a:hlinkClick r:id=\"").append(rid).append("\"")
                    .append(tooltip).append("/>")
            }
        }
        val runProperties = "<a:rPr$attributes>$children</a:rPr>"
        return buildString {
            text.split('\n').forEachIndexed { index, line ->
                if (index > 0) append("<a:br/>")
                if (line.isNotEmpty()) {
                    append("<a:r>").append(runProperties)
                        .append("<a:t>").append(pptxEscapeXml(line)).append("</a:t></a:r>")
                }
            }
        }
    }

    private fun textBoxXml(
        name: String,
        paragraphsXml: String,
        xPt: Double,
        yPt: Double,
        widthPt: Double,
        heightPt: Double,
        rotationDegrees: Double,
    ): String {
        val id = nextShapeId++
        val rotation = rotationAttribute(rotationDegrees)
        return "<p:sp>" +
            "<p:nvSpPr><p:cNvPr id=\"$id\" name=\"${pptxEscapeXml(name.take(128))}\"/>" +
            "<p:cNvSpPr txBox=\"1\"/><p:nvPr/></p:nvSpPr>" +
            "<p:spPr><a:xfrm$rotation><a:off x=\"${pptxEmuNonNegative(xPt)}\" " +
            "y=\"${pptxEmuNonNegative(yPt)}\"/>" +
            "<a:ext cx=\"${pptxEmuNonNegative(widthPt.coerceAtLeast(1.0))}\" " +
            "cy=\"${pptxEmuNonNegative(heightPt.coerceAtLeast(1.0))}\"/></a:xfrm>" +
            "<a:noFill/>" +
            "</p:spPr>" +
            "<p:txBody><a:bodyPr wrap=\"square\" lIns=\"91440\" tIns=\"45720\" " +
            "rIns=\"91440\" bIns=\"45720\"><a:normAutofit/></a:bodyPr><a:lstStyle/>" +
            paragraphsXml +
            "</p:txBody></p:sp>"
    }

    private fun renderShape(placed: PlacedPptxElement): String {
        val element = placed.element
        val shape = element.shape
        if (shape == null) {
            host.notice(UNSUPPORTED_SHAPE, element, "missing shape payload")
            return ""
        }
        if (shape.zIndex != 0) {
            host.notice(LAYOUT_APPROXIMATION, element, "shape z-index approximated by document order")
        }
        return when (shape.kind) {
            ShapeKind.PATH, ShapeKind.OTHER, ShapeKind.UNKNOWN -> {
                host.notice(UNSUPPORTED_SHAPE, element, shape.kind.name)
                ""
            }
            ShapeKind.TEXT_BOX -> {
                val textXml = element.text?.let { payload ->
                    renderTextPayload(
                        element, payload, element.style?.inline, 18.0, false,
                        element.style?.inline?.alignment, languageTag(),
                    )
                } ?: "<a:p><a:endParaRPr lang=\"${pptxEscapeXml(languageTag())}\"/></a:p>"
                host.markExported(element)
                textBoxXml(
                    name = "Shape ${nextShapeId}",
                    paragraphsXml = textXml,
                    xPt = placed.xPt,
                    yPt = placed.yPt,
                    widthPt = placed.widthPt,
                    heightPt = placed.heightPt,
                    rotationDegrees = shape.rotationDegrees,
                )
            }
            ShapeKind.RECTANGLE, ShapeKind.ELLIPSE, ShapeKind.LINE -> {
                host.markExported(element)
                val preset = when (shape.kind) {
                    ShapeKind.RECTANGLE -> "rect"
                    ShapeKind.ELLIPSE -> "ellipse"
                    else -> "line"
                }
                val id = nextShapeId++
                val rotation = rotationAttribute(shape.rotationDegrees)
                val fill = if (shape.kind == ShapeKind.LINE) {
                    "<a:noFill/>"
                } else {
                    shape.fillColorArgb?.let { solidFillXml(it) } ?: "<a:noFill/>"
                }
                val strokeColor = shape.strokeColorArgb
                val lineWidth = pptxEmuNonNegative((shape.strokeWidthPt ?: 1.0).coerceAtLeast(0.25))
                val lineXml = if (strokeColor != null) {
                    "<a:ln w=\"$lineWidth\">${solidFillXml(strokeColor)}</a:ln>"
                } else {
                    "<a:ln><a:noFill/></a:ln>"
                }
                "<p:sp><p:nvSpPr><p:cNvPr id=\"$id\" name=\"Shape $id\"/>" +
                    "<p:cNvSpPr/><p:nvPr/></p:nvSpPr>" +
                    "<p:spPr><a:xfrm$rotation><a:off x=\"${pptxEmuNonNegative(placed.xPt)}\" " +
                    "y=\"${pptxEmuNonNegative(placed.yPt)}\"/>" +
                    "<a:ext cx=\"${pptxEmuNonNegative(placed.widthPt.coerceAtLeast(1.0))}\" " +
                    "cy=\"${pptxEmuNonNegative(placed.heightPt.coerceAtLeast(1.0))}\"/></a:xfrm>" +
                    "<a:prstGeom prst=\"$preset\"><a:avLst/></a:prstGeom>$fill$lineXml</p:spPr></p:sp>"
            }
        }
    }

    private fun renderTable(placed: PlacedPptxElement): String {
        val element = placed.element
        val table = element.table
        if (table == null) {
            host.notice(UNSUPPORTED_ELEMENT, element, "missing table payload")
            return ""
        }
        if (table.rows.isEmpty()) {
            host.notice(UNSUPPORTED_ELEMENT, element, "empty table")
            return ""
        }
        val columns = maxOf(
            table.columnCount ?: 0,
            table.rows.maxOf { row -> row.cells.sumOf { it.columnSpan.coerceAtLeast(1) } },
            table.rows.maxOf { it.cells.size },
            1,
        )
        val hasSpans = table.rows.any { row -> row.cells.any { it.rowSpan > 1 || it.columnSpan > 1 } }
        if (hasSpans) {
            host.notice(LAYOUT_APPROXIMATION, element, "table cell spans approximated without merging")
        }
        if (table.rows.any { it.cells.size != columns }) {
            host.notice(LAYOUT_APPROXIMATION, element, "table rows normalized to $columns columns")
        }
        host.markExported(element)
        val language = languageTag()
        val rowHeightPt = (placed.heightPt / table.rows.size).coerceAtLeast(18.0)
        val rowHeightEmu = pptxEmuNonNegative(rowHeightPt)
        val totalHeightEmu = rowHeightEmu * table.rows.size
        val totalWidthEmu = pptxEmuNonNegative(placed.widthPt.coerceAtLeast(1.0))
            .coerceAtLeast(columns.toLong() * 12_700L)
        val columnWidthEmu = totalWidthEmu / columns
        val grid = (0 until columns).joinToString("") { "<a:gridCol w=\"$columnWidthEmu\"/>" }
        val headerRowCount = table.headerRowCount
        val rowsXml = table.rows.mapIndexed { rowIndex, row ->
            rowsXmlForRow(
                element, row, rowIndex, columns, headerRowCount, rowHeightEmu, language,
            )
        }.joinToString("")
        val firstRow = if (headerRowCount > 0 || table.rows.first().isHeader) "1" else "0"
        val styleId = if (table.borderless) {
            "{2D5ABB26-0587-4C30-8999-92F81FD0307C}"
        } else {
            "{5C22544A-7EE6-4342-B048-85BDC9FD1C3A}"
        }
        val id = nextShapeId++
        val frame = "<p:graphicFrame><p:nvGraphicFramePr><p:cNvPr id=\"$id\" name=\"Table $id\"/>" +
            "<p:cNvGraphicFramePr><a:graphicFrameLocks noGrp=\"1\"/></p:cNvGraphicFramePr>" +
            "<p:nvPr/></p:nvGraphicFramePr>" +
            "<p:xfrm><a:off x=\"${pptxEmuNonNegative(placed.xPt)}\" y=\"${pptxEmuNonNegative(placed.yPt)}\"/>" +
            "<a:ext cx=\"$totalWidthEmu\" cy=\"$totalHeightEmu\"/></p:xfrm>" +
            "<a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/table\">" +
            "<a:tbl><a:tblPr firstRow=\"$firstRow\" bandRow=\"1\"><a:tableStyleId>$styleId</a:tableStyleId></a:tblPr>" +
            "<a:tblGrid>$grid</a:tblGrid>$rowsXml</a:tbl>" +
            "</a:graphicData></a:graphic></p:graphicFrame>"
        val caption = table.caption?.takeIf { it.isNotBlank() }
        if (caption == null) return frame
        val captionParagraphs = renderTextPayload(
            element, TextPayload(plainText = caption), null, 12.0, false, null, language,
        )
        val captionShape = textBoxXml(
            name = "Table caption ${nextShapeId}",
            paragraphsXml = captionParagraphs,
            xPt = placed.xPt,
            yPt = placed.yPt + rowHeightPt * table.rows.size + 2.0,
            widthPt = placed.widthPt,
            heightPt = 16.0,
            rotationDegrees = 0.0,
        )
        return frame + captionShape
    }

    private fun rowsXmlForRow(
        element: DocumentElement,
        row: TableRow,
        rowIndex: Int,
        columns: Int,
        headerRowCount: Int,
        rowHeightEmu: Long,
        language: String,
    ): String {
        val expanded = mutableListOf<TableCell?>()
        row.cells.forEach { cell ->
            if (expanded.size < columns) {
                expanded += cell
                val extra = (cell.columnSpan.coerceAtLeast(1) - 1)
                    .coerceAtMost(columns - expanded.size)
                repeat(extra) { expanded += null }
            }
        }
        while (expanded.size < columns) expanded += null
        val isHeader = row.isHeader || rowIndex < headerRowCount
        val cellsXml = expanded.joinToString("") { cell ->
            val paragraphs = cell?.text?.let { payload ->
                renderTextPayload(element, payload, null, 12.0, isHeader, null, language)
            } ?: "<a:p><a:endParaRPr lang=\"${pptxEscapeXml(language)}\"/></a:p>"
            "<a:tc><a:txBody><a:bodyPr/><a:lstStyle/>$paragraphs</a:txBody><a:tcPr/></a:tc>"
        }
        return "<a:tr h=\"$rowHeightEmu\">$cellsXml</a:tr>"
    }

    private fun renderImage(placed: PlacedPptxElement): String {
        val element = placed.element
        val assetId = element.image?.assetId ?: element.figure?.assetId
        if (assetId == null) {
            host.notice(MISSING_ASSET, element, "missing asset id")
            return ""
        }
        val image = host.images[assetId]
        if (image == null) {
            host.notice(MISSING_ASSET, element, assetId)
            return ""
        }
        if (image.widthPx.toLong() * image.heightPx.toLong() > host.limits.maxImagePixels) {
            host.notice(ASSET_LIMIT_EXCEEDED, element, "image pixel limit")
            return ""
        }
        val fileName = host.existingImageFileName(assetId) ?: run {
            if (!host.canAddImage()) {
                host.notice(ASSET_LIMIT_EXCEEDED, element, "image count limit")
                return ""
            }
            host.internImage(assetId, image)
        }
        val fit = element.image?.fit ?: ImageFit.CONTAIN
        val rotationDegrees =
            element.image?.rotationDegrees ?: element.figure?.rotationDegrees ?: 0.0
        val frameWidth = placed.widthPt.coerceAtLeast(1.0)
        val frameHeight = placed.heightPt.coerceAtLeast(1.0)
        val pixelWidth = image.widthPx.toDouble()
        val pixelHeight = image.heightPx.toDouble()
        var drawWidth = frameWidth
        var drawHeight = frameHeight
        var drawX = placed.xPt
        var drawY = placed.yPt
        when (fit) {
            ImageFit.FILL -> Unit
            ImageFit.NONE -> {
                drawWidth = pixelWidth * 0.75
                drawHeight = pixelHeight * 0.75
                if (drawWidth > frameWidth || drawHeight > frameHeight) {
                    val scale = minOf(frameWidth / drawWidth, frameHeight / drawHeight)
                    drawWidth *= scale
                    drawHeight *= scale
                    host.notice(
                        LAYOUT_APPROXIMATION, element, "image intrinsic size clamped to bounds",
                    )
                }
            }
            ImageFit.COVER -> {
                val scale = minOf(frameWidth / pixelWidth, frameHeight / pixelHeight)
                drawWidth = pixelWidth * scale
                drawHeight = pixelHeight * scale
                drawX = placed.xPt + (frameWidth - drawWidth) / 2.0
                drawY = placed.yPt + (frameHeight - drawHeight) / 2.0
                host.notice(LAYOUT_APPROXIMATION, element, "image cover fit approximated as contain")
            }
            ImageFit.CONTAIN, ImageFit.UNKNOWN -> {
                val scale = minOf(frameWidth / pixelWidth, frameHeight / pixelHeight)
                drawWidth = pixelWidth * scale
                drawHeight = pixelHeight * scale
                if (kotlin.math.abs(drawWidth - frameWidth) > 0.5 ||
                    kotlin.math.abs(drawHeight - frameHeight) > 0.5
                ) {
                    drawX = placed.xPt + (frameWidth - drawWidth) / 2.0
                    drawY = placed.yPt + (frameHeight - drawHeight) / 2.0
                    host.notice(
                        LAYOUT_APPROXIMATION,
                        element,
                        "image fitted within bounds preserving aspect ratio",
                    )
                }
            }
        }
        host.markExported(element)
        val relationshipId = addRelationship(REL_TYPE_PPTX_IMAGE, "../media/$fileName")
        val id = nextShapeId++
        val alt = pptxEscapeXml(element.image?.altText ?: element.figure?.altText ?: "")
        val title = element.image?.title?.takeIf { it.isNotBlank() } ?: element.figure?.caption
        val name = pptxEscapeXml(title?.take(128) ?: "Image $id")
        val rotation = rotationAttribute(rotationDegrees)
        val picture = "<p:pic><p:nvPicPr><p:cNvPr id=\"$id\" name=\"$name\" descr=\"$alt\"/>" +
            "<p:cNvPicPr><a:picLocks noChangeAspect=\"1\"/></p:cNvPicPr><p:nvPr/></p:nvPicPr>" +
            "<p:blipFill><a:blip r:embed=\"$relationshipId\"/>" +
            "<a:stretch><a:fillRect/></a:stretch></p:blipFill>" +
            "<p:spPr><a:xfrm$rotation><a:off x=\"${pptxEmuNonNegative(drawX)}\" " +
            "y=\"${pptxEmuNonNegative(drawY)}\"/>" +
            "<a:ext cx=\"${pptxEmuNonNegative(drawWidth.coerceAtLeast(1.0))}\" " +
            "cy=\"${pptxEmuNonNegative(drawHeight.coerceAtLeast(1.0))}\"/></a:xfrm>" +
            "<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></p:spPr></p:pic>"
        val caption = element.figure?.caption?.takeIf { it.isNotBlank() }
        if (caption == null) return picture
        val captionParagraphs = renderTextPayload(
            element, TextPayload(plainText = caption), null, 12.0, false, null, languageTag(),
        )
        val captionShape = textBoxXml(
            name = "Figure caption ${nextShapeId}",
            paragraphsXml = captionParagraphs,
            xPt = placed.xPt,
            yPt = placed.yPt + placed.heightPt + 2.0,
            widthPt = placed.widthPt,
            heightPt = 16.0,
            rotationDegrees = 0.0,
        )
        return picture + captionShape
    }

    private fun renderChart(placed: PlacedPptxElement): String {
        val element = placed.element
        val chart = element.chart
        if (chart == null) {
            host.notice(UNSUPPORTED_CHART, element, "missing chart payload")
            return ""
        }
        if (chart.series.isEmpty()) {
            host.notice(UNSUPPORTED_CHART, element, "no series")
            return ""
        }
        val supported = when (chart.kind) {
            ChartKind.BAR, ChartKind.LINE, ChartKind.PIE, ChartKind.AREA -> true
            else -> false
        }
        if (!supported) {
            host.notice(UNSUPPORTED_CHART, element, chart.kind.name)
            return ""
        }
        host.markExported(element)
        host.notice(
            LAYOUT_APPROXIMATION,
            element,
            "chart styling approximated; cached values exported without embedded workbook",
        )
        if (chart.series.any { !it.sourceAssetId.isNullOrBlank() }) {
            host.notice(LAYOUT_APPROXIMATION, element, "chart source image reference is not embedded")
        }
        val chartName = host.internChart(buildChartXml(chart))
        val relationshipId = addRelationship(REL_TYPE_PPTX_CHART, "../charts/$chartName")
        val id = nextShapeId++
        return "<p:graphicFrame><p:nvGraphicFramePr><p:cNvPr id=\"$id\" name=\"Chart $id\"/>" +
            "<p:cNvGraphicFramePr/><p:nvPr/></p:nvGraphicFramePr>" +
            "<p:xfrm><a:off x=\"${pptxEmuNonNegative(placed.xPt)}\" " +
            "y=\"${pptxEmuNonNegative(placed.yPt)}\"/>" +
            "<a:ext cx=\"${pptxEmuNonNegative(placed.widthPt.coerceAtLeast(1.0))}\" " +
            "cy=\"${pptxEmuNonNegative(placed.heightPt.coerceAtLeast(1.0))}\"/></p:xfrm>" +
            "<a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/chart\">" +
            "<c:chart r:id=\"$relationshipId\"/>" +
            "</a:graphicData></a:graphic></p:graphicFrame>"
    }

    private fun buildChartXml(chart: ChartPayload): ByteArray {
        val dollar = "\$"
        val titleXml = chart.title?.takeIf { it.isNotBlank() }?.let { title ->
            "<c:title><c:tx><c:rich><a:bodyPr/><a:lstStyle/><a:p><a:r>" +
                "<a:rPr lang=\"${pptxEscapeXml(languageTag())}\"/>" +
                "<a:t>${pptxEscapeXml(title)}</a:t></a:r></a:p></c:rich></c:tx>" +
                "<c:overlay val=\"0\"/></c:title><c:autoTitleDeleted val=\"0\"/>"
        } ?: "<c:autoTitleDeleted val=\"1\"/>"
        val categoriesXml = if (chart.categories.isNotEmpty()) {
            val points = chart.categories.mapIndexed { index, category ->
                "<c:pt idx=\"$index\"><c:v>${pptxEscapeXml(category)}</c:v></c:pt>"
            }.joinToString("")
            "<c:cat><c:strRef><c:f>Sheet1!${dollar}A${dollar}2:" +
                "${dollar}A${dollar}${chart.categories.size + 1}</c:f>" +
                "<c:strCache><c:ptCount val=\"${chart.categories.size}\"/>$points" +
                "</c:strCache></c:strRef></c:cat>"
        } else {
            "<c:cat><c:strLit><c:ptCount val=\"0\"/></c:strLit></c:cat>"
        }
        val seriesXml = chart.series.mapIndexed { index, series ->
            chartSeriesXml(series, index, categoriesXml, dollar, chart.kind)
        }.joinToString("")
        val axisIds = "<c:axId val=\"111111111\"/><c:axId val=\"222222222\"/>"
        val chartElementXml = when (chart.kind) {
            ChartKind.BAR ->
                "<c:barChart><c:barDir val=\"col\"/><c:grouping val=\"clustered\"/>" +
                    "<c:varyColors val=\"0\"/>$seriesXml$axisIds</c:barChart>"
            ChartKind.LINE ->
                "<c:lineChart><c:grouping val=\"standard\"/><c:varyColors val=\"0\"/>" +
                    "$seriesXml<c:marker val=\"1\"/>$axisIds</c:lineChart>"
            ChartKind.AREA ->
                "<c:areaChart><c:grouping val=\"standard\"/><c:varyColors val=\"0\"/>" +
                    "$seriesXml$axisIds</c:areaChart>"
            ChartKind.PIE ->
                "<c:pieChart><c:varyColors val=\"1\"/>$seriesXml</c:pieChart>"
            else -> throw IllegalStateException("Unsupported chart kind")
        }
        val axesXml = if (chart.kind == ChartKind.PIE) {
            ""
        } else {
            "<c:catAx><c:axId val=\"111111111\"/>" +
                "<c:scaling><c:orientation val=\"minMax\"/></c:scaling>" +
                "<c:delete val=\"0\"/><c:axPos val=\"b\"/><c:crossAx val=\"222222222\"/></c:catAx>" +
                "<c:valAx><c:axId val=\"222222222\"/>" +
                "<c:scaling><c:orientation val=\"minMax\"/></c:scaling>" +
                "<c:delete val=\"0\"/><c:axPos val=\"l\"/>" +
                "<c:numFmt formatCode=\"General\" sourceLinked=\"1\"/>" +
                "<c:crossAx val=\"111111111\"/></c:valAx>"
        }
        val xml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<c:chartSpace xmlns:c="$NS_PPTX_C" xmlns:a="$NS_PPTX_A" xmlns:r="$NS_PPTX_R">""" +
            "<c:chart>$titleXml<c:plotArea><c:layout/>$chartElementXml$axesXml</c:plotArea>" +
            "<c:plotVisOnly val=\"1\"/><c:dispBlanksAs val=\"gap\"/>" +
            "</c:chart></c:chartSpace>"
        return pptxXmlBytes(xml)
    }

    private fun chartSeriesXml(
        series: ChartSeries,
        index: Int,
        categoriesXml: String,
        dollar: String,
        kind: ChartKind,
    ): String {
        val name = series.name.ifBlank { "Series ${index + 1}" }
        val sheet = "Sheet${index + 1}"
        val values = series.values
        val valuePoints = values.mapIndexedNotNull { valueIndex, value ->
            if (value == null || !value.isFinite()) return@mapIndexedNotNull null
            "<c:pt idx=\"$valueIndex\"><c:v>${formatChartNumber(value)}</c:v></c:pt>"
        }.joinToString("")
        val valueXml = "<c:val><c:numRef><c:f>$sheet!${dollar}B${dollar}2:" +
            "${dollar}B${dollar}${values.size + 1}</c:f><c:numCache>" +
            "<c:formatCode>General</c:formatCode><c:ptCount val=\"${values.size}\"/>$valuePoints" +
            "</c:numCache></c:numRef></c:val>"
        val smoothXml = if (kind == ChartKind.LINE) "<c:smooth val=\"0\"/>" else ""
        return "<c:ser><c:idx val=\"$index\"/><c:order val=\"$index\"/>" +
            "<c:tx><c:strRef><c:f>$sheet!${dollar}B${dollar}1</c:f><c:strCache>" +
            "<c:ptCount val=\"1\"/><c:pt idx=\"0\"><c:v>${pptxEscapeXml(name)}</c:v></c:pt>" +
            "</c:strCache></c:strRef></c:tx>" +
            categoriesXml + valueXml + smoothXml +
            "</c:ser>"
    }

    private fun formatChartNumber(value: Double): String {
        if (value == value.toLong().toDouble() && kotlin.math.abs(value) < 1e15) {
            return value.toLong().toString()
        }
        return value.toString()
    }
}
