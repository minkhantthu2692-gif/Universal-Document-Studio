package com.universaldocumentstudio.app.data.export

import com.universaldocumentstudio.app.domain.export.DocxExportLimits
import com.universaldocumentstudio.app.domain.export.DocxExportRequest
import com.universaldocumentstudio.app.domain.export.DocxExportResult
import com.universaldocumentstudio.app.domain.export.DocxExporter
import com.universaldocumentstudio.app.domain.export.ExportFormat
import com.universaldocumentstudio.app.domain.export.ExportFailureReason
import com.universaldocumentstudio.app.domain.export.ExportNotice
import com.universaldocumentstudio.app.domain.export.ExportNoticeKind
import com.universaldocumentstudio.app.domain.export.ExportReport
import com.universaldocumentstudio.app.domain.export.ExportedImage
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.TablePayload
import com.universaldocumentstudio.app.domain.ir.TextPayload
import com.universaldocumentstudio.app.domain.ir.TextRun
import com.universaldocumentstudio.app.domain.ir.InlineStyle
import com.universaldocumentstudio.app.domain.ir.DocumentIrValidator
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class DocxExportEngine(
    private val workDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val limits: DocxExportLimits = DocxExportLimits(),
) : DocxExporter {
    override suspend fun export(request: DocxExportRequest): DocxExportResult = withContext(workDispatcher) {
        ensureActive()
        val document = request.document
        val validationIssues = DocumentIrValidator.validate(document)
        if (validationIssues.isNotEmpty()) {
            val issue = validationIssues.first()
            return@withContext DocxExportResult.Failure(
                reason = ExportFailureReason.INVALID_DOCUMENT,
                detail = "${issue.path}: ${issue.message}",
            )
        }

        val elements = exportElements(document)
        if (elements.isEmpty()) {
            return@withContext DocxExportResult.Failure(
                reason = ExportFailureReason.EMPTY_DOCUMENT,
                detail = "document has no section or page elements",
            )
        }
        if (elements.size > limits.maxElements) {
            return@withContext DocxExportResult.Failure(
                reason = ExportFailureReason.ELEMENT_LIMIT_EXCEEDED,
                detail = "element count ${elements.size} exceeds ${limits.maxElements}",
            )
        }
        for (element in elements) {
            ensureActive()
            if (element.type == ElementType.TABLE) {
                val table = element.table ?: continue
                if (table.rows.size > limits.maxTableRows) {
                    return@withContext DocxExportResult.Failure(
                        reason = ExportFailureReason.ELEMENT_LIMIT_EXCEEDED,
                        detail = "table row count ${table.rows.size} exceeds ${limits.maxTableRows}",
                    )
                }
                val cells = table.rows.sumOf { it.cells.size }
                if (cells > limits.maxTableCells) {
                    return@withContext DocxExportResult.Failure(
                        reason = ExportFailureReason.ELEMENT_LIMIT_EXCEEDED,
                        detail = "table cell count $cells exceeds ${limits.maxTableCells}",
                    )
                }
            }
        }

        val builder = DocxPackageBuilder(document, request.images, limits)
        try {
            val bytes = builder.build()
            currentCoroutineContext().ensureActive()
            if (bytes.size > limits.maxOutputBytes) {
                return@withContext DocxExportResult.Failure(
                    reason = ExportFailureReason.OUTPUT_TOO_LARGE,
                    detail = "DOCX output ${bytes.size} bytes exceeds ${limits.maxOutputBytes}",
                    report = builder.report(bytes.size, false),
                )
            }
            val issues = DocxOutputValidator.validate(bytes)
            val report = builder.report(bytes.size, issues.isEmpty())
            if (issues.isNotEmpty()) {
                DocxExportResult.Failure(
                    reason = ExportFailureReason.OUTPUT_VALIDATION_FAILED,
                    detail = issues.first(),
                    report = report,
                )
            } else {
                DocxExportResult.Success(bytes, report)
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            DocxExportResult.Failure(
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

object DocxOutputValidator {
    fun validate(bytes: ByteArray): List<String> {
        if (bytes.isEmpty()) return listOf("DOCX output is empty")
        val issues = mutableListOf<String>()
        if (bytes.size > 64 * 1024 * 1024) return listOf("DOCX output exceeds 64 MiB")
        var hasDocument = false
        var hasContentTypes = false
        var hasRelationships = false
        var documentXml: ByteArray? = null
        ZipInputStream(ByteArrayInputStream(bytes)).use { input ->
            var entry = input.nextEntry
            while (entry != null) {
                val name = entry.name
                if (entry.size > 16 * 1024 * 1024) {
                    issues.add("ZIP entry $name exceeds size limit")
                    entry = input.nextEntry
                    continue
                }
                val data = input.readBytes()
                when (name) {
                    "[Content_Types].xml" -> hasContentTypes = true
                    "_rels/.rels" -> hasRelationships = true
                    "word/document.xml" -> {
                        hasDocument = true
                        documentXml = data
                    }
                }
                entry = input.nextEntry
            }
        }
        if (!hasDocument) issues.add("missing word/document.xml")
        if (!hasContentTypes) issues.add("missing [Content_Types].xml")
        if (!hasRelationships) issues.add("missing _rels/.rels")
        val xml = documentXml
        if (xml != null) {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                setFeature("http://xml.org/sax/features/external-general-entities", false)
                setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            }
            try {
                val parsed = factory.newDocumentBuilder().parse(ByteArrayInputStream(xml))
                if (parsed.getElementsByTagNameNS("http://schemas.openxmlformats.org/wordprocessingml/2006/main", "document").length == 0) {
                    issues.add("word/document.xml is missing w:document")
                }
            } catch (error: Exception) {
                issues.add("word/document.xml is not well formed")
            }
        }
        return issues
    }
}

private class DocxPackageBuilder(
    private val document: DocumentIr,
    private val images: Map<String, ExportedImage>,
    private val limits: DocxExportLimits,
) {
    private val notices = mutableListOf<ExportNotice>()
    private val exportedCounts = mutableMapOf<ElementType, Int>()
    private var exportedElementCount = 0
    private val hyperlinkTargets = mutableMapOf<String, String>()
    private var imageIndex = 0

    fun build(): ByteArray {
        val imageMappings = mutableMapOf<String, String>()
        val documentXmlBytes = documentXml(imageMappings)
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zipEntry(zip, "[Content_Types].xml", contentTypesXml(imageMappings))
            zipEntry(zip, "_rels/.rels", rootRelationshipsXml())
            zipEntry(zip, "docProps/core.xml", corePropertiesXml())
            zipEntry(zip, "word/document.xml", documentXmlBytes)
            zipEntry(zip, "word/styles.xml", stylesXml())
            zipEntry(zip, "word/_rels/document.xml.rels", documentRelationshipsXml(imageMappings))
            if (hyperlinkTargets.isNotEmpty()) {
                // relationships are emitted by documentRelationshipsXml
            }

            for ((assetId, fileName) in imageMappings) {
                val image = images[assetId] ?: continue
                val pixels = image.widthPx.toLong() * image.heightPx.toLong()
                if (pixels > limits.maxImagePixels) continue
                zipEntry(zip, "word/media/$fileName", PngEncoder.encode(image))
            }
        }
        return output.toByteArray()
    }

    fun report(outputByteCount: Int, outputValidated: Boolean): ExportReport {
        val pageCount = if (document.pages.isEmpty()) 1 else document.pages.size.coerceAtLeast(1)
        return ExportReport(
            format = ExportFormat.DOCX,
            pageCount = pageCount,
            exportedElementCount = exportedElementCount,
            exportedElementCounts = exportedCounts.toMap(),
            notices = notices.toList(),
            outputByteCount = outputByteCount,
            outputValidated = outputValidated,
        )
    }

    private fun zipEntry(zip: ZipOutputStream, name: String, bytes: ByteArray) {
        val entry = ZipEntry(name)
        zip.putNextEntry(entry)
        zip.write(bytes)
        zip.closeEntry()
    }

    private fun contentTypesXml(imageMappings: MutableMap<String, String>): ByteArray {
        val imageOverrides = imageMappings.values.joinToString("") {
            "<Override PartName=\"/word/media/$it\" ContentType=\"image/png\"/>"
        }
        return xml(
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""" +
                """<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""" +
                """<Default Extension="xml" ContentType="application/xml"/>""" +
                """<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>""" +
                """<Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>""" +
                """<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>""" +
                imageOverrides +
                """</Types>""",
        )
    }

    private fun rootRelationshipsXml(): ByteArray = xml(
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>""" +
            """<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>""" +
            """</Relationships>""",
    )

    private fun corePropertiesXml(): ByteArray {
        val title = escapeXml(document.title)
        val author = escapeXml(document.metadata.author.orEmpty())
        val subject = escapeXml(document.metadata.subject.orEmpty())
        return xml(
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                """<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">""" +
                "<dc:title>$title</dc:title><dc:creator>$author</dc:creator><dc:subject>$subject</dc:subject>" +
                """</cp:coreProperties>""",
        )
    }

    private fun stylesXml(): ByteArray = xml(
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">""" +
            """<w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/></w:style>""" +
            """<w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/><w:basedOn w:val="Normal"/><w:rPr><w:b/><w:sz w:val="32"/></w:rPr></w:style>""" +
            """<w:style w:type="paragraph" w:styleId="Heading2"><w:name w:val="heading 2"/><w:basedOn w:val="Normal"/><w:rPr><w:b/><w:sz w:val="28"/></w:rPr></w:style>""" +
            """<w:style w:type="character" w:styleId="Hyperlink"><w:name w:val="Hyperlink"/><w:rPr><w:color w:val="0563C1"/><w:u w:val="single"/></w:rPr></w:style>""" +
            """</w:styles>""",
    )

    private fun documentXml(imageMappings: MutableMap<String, String>): ByteArray {
        val body = StringBuilder()
        val seen = mutableSetOf<String>()
        document.pages.sortedBy { it.index }.forEach { page ->
            page.elements.forEach { element ->
                if (seen.add(element.id)) body.append(elementXml(element, imageMappings))
            }
        }
        document.sections.sortedBy { it.order }.forEach { section ->
            section.elements.forEach { element ->
                if (seen.add(element.id)) body.append(elementXml(element, imageMappings))
            }
        }
        if (document.title.isNotBlank() && seen.isEmpty()) {
            body.insert(0, """<w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>${escapeXml(document.title)}</w:t></w:r></w:p>""")
        }
        val bodyXml = body.toString()
        return xml(
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">""" +
                "<w:body>$bodyXml<w:sectPr/></w:body></w:document>",
        )
    }

    private fun elementXml(element: DocumentElement, imageMappings: MutableMap<String, String>): String {
        return when (element.type) {
            ElementType.PARAGRAPH,
            ElementType.HEADING,
            ElementType.LIST,
            ElementType.HEADER,
            ElementType.FOOTER,
            ElementType.FOOTNOTE,
            ElementType.NOTE -> {
                val text = element.text
                val style = if (element.type == ElementType.HEADING) """<w:pStyle w:val="Heading1"/>""" else ""
                val list = element.list
                val listPrefix = if (element.type == ElementType.LIST && list?.ordered == true) "1. " else if (element.type == ElementType.LIST) "- " else ""
                if (text != null) {
                    exported(element)
                    """<w:p><w:pPr>$style</w:pPr>$listPrefix${textParagraphRuns(text)}</w:p>"""
                } else if (list != null) {
                    exported(element)
                    list.items.joinToString("") { item ->
                        """<w:p><w:pPr>$style</w:pPr><w:r><w:t xml:space="preserve">${escapeXml(if (list.ordered) "1. " else "- ")}${item.runs.joinToString("") { it.text }}</w:t></w:r></w:p>"""
                    }
                } else {
                    unsupported(element, ExportNoticeKind.UNSUPPORTED_ELEMENT, "missing text/list payload")
                    ""
                }
            }
            ElementType.TABLE -> {
                val table = element.table
                if (table != null) tableXml(element, table) else {
                    unsupported(element, ExportNoticeKind.UNSUPPORTED_ELEMENT, "missing table payload")
                    ""
                }
            }
            ElementType.IMAGE, ElementType.FIGURE -> imageXml(element, imageMappings)
            ElementType.SHAPE,
            ElementType.CONNECTOR,
            ElementType.GROUP -> {
                unsupported(element, ExportNoticeKind.UNSUPPORTED_SHAPE, element.type.name)
                ""
            }
            ElementType.CHART -> {
                unsupported(element, ExportNoticeKind.UNSUPPORTED_CHART, element.chart?.kind?.name ?: "UNKNOWN")
                ""
            }
            ElementType.EQUATION -> {
                unsupported(element, ExportNoticeKind.UNSUPPORTED_ELEMENT, "equation")
                ""
            }
            ElementType.COMMENT,
            ElementType.HIGHLIGHT -> {
                unsupported(element, ExportNoticeKind.UNSUPPORTED_ANNOTATION, element.type.name)
                ""
            }
            ElementType.UNKNOWN -> {
                unsupported(element, ExportNoticeKind.UNSUPPORTED_ELEMENT, "unknown")
                ""
            }
        }
    }

    private fun textParagraphRuns(text: TextPayload): String {
        val runs = if (text.runs.isNotEmpty()) text.runs else listOf(TextRun(text = text.plainText))
        return runs.joinToString("") { run -> textRunXml(run) }
    }

    private fun textRunXml(run: TextRun): String {
        val style = run.style
        val rPr = if (style == null) "" else inlineRunProperties(style)
        val text = escapeXml(run.text)
        val preserve = if (run.text.startsWith(" ") || run.text.endsWith(" ") || run.text.contains('\n')) """ xml:space="preserve"""" else ""
        val result = "<w:r><w:rPr>$rPr</w:rPr><w:t$preserve>$text</w:t></w:r>"
        val hyperlink = run.hyperlink
        return if (hyperlink != null) {
            val rid = "h${hyperlinkTargets.size + 1}"
            hyperlinkTargets[rid] = hyperlink.target
            """<w:hyperlink r:id="$rid"><w:r><w:rPr><w:rStyle w:val="Hyperlink"/></w:rPr><w:t$preserve>$text</w:t></w:r></w:hyperlink>"""
        } else {
            result
        }
    }

    private fun inlineRunProperties(style: InlineStyle): String {
        val parts = StringBuilder()
        if (style.bold == true) parts.append("<w:b/>")
        if (style.italic == true) parts.append("<w:i/>")
        if (style.underline == true) parts.append("<w:u w:val=\"single\"/>")
        if (style.strikeThrough == true) parts.append("<w:strike/>")
        style.fontFamily?.takeIf { it.isNotBlank() }?.let { parts.append("<w:rFonts w:ascii=\"${escapeXml(it)}\" w:hAnsi=\"${escapeXml(it)}\"/>") }
        style.fontSizePt?.let { parts.append("<w:sz w:val=\"${(it * 2).toInt().coerceAtLeast(1)}\"/>") }
        style.colorArgb?.let { parts.append("<w:color w:val=\"${((it and 0xFFFFFFL)).toString(16).padStart(6, '0').uppercase()}\"/>") }
        return parts.toString()
    }

    private fun tableXml(element: DocumentElement, table: TablePayload): String {
        if (table.rows.isEmpty()) {
            unsupported(element, ExportNoticeKind.UNSUPPORTED_ELEMENT, "empty table")
            return ""
        }
        exported(element)
        val border = if (table.borderless) {
            """<w:tblBorders><w:top w:val="nil"/><w:left w:val="nil"/><w:bottom w:val="nil"/><w:right w:val="nil"/><w:insideH w:val="nil"/><w:insideV w:val="nil"/></w:tblBorders>"""
        } else ""
        val rows = table.rows.joinToString("") { row ->
            val header = if (row.isHeader || table.headerRowCount > table.rows.indexOf(row)) "<w:tblHeader/>" else ""
            val cells = row.cells.joinToString("") { cell ->
                val span = if (cell.columnSpan > 1) """<w:gridSpan w:val="${cell.columnSpan}"/>""" else ""
                val merge = when (cell.rowSpan) {
                    1 -> ""
                    else -> """<w:vMerge w:val="restart"/>"""
                }
                val text = cell.text?.let { textParagraphRuns(it) } ?: ""
                """<w:tc><w:tcPr>$span$merge</w:tcPr><w:p>$text</w:p></w:tc>"""
            }
            """<w:tr><w:trPr>$header</w:trPr>$cells</w:tr>"""
        }
        val caption = table.caption?.takeIf { it.isNotBlank() }
            ?.let { """<w:p><w:pPr><w:pStyle w:val="Caption"/></w:pPr><w:r><w:t>${escapeXml(it)}</w:t></w:r></w:p>""" }
            .orEmpty()
        return caption + """<w:tbl><w:tblPr><w:tblW w:w="0" w:type="auto"/>$border</w:tblPr><w:tblGrid/>$rows</w:tbl>"""
    }

    private fun imageXml(element: DocumentElement, imageMappings: MutableMap<String, String>): String {
        val assetId = element.image?.assetId ?: element.figure?.assetId
        if (assetId == null) {
            unsupported(element, ExportNoticeKind.MISSING_ASSET, "missing asset id")
            return ""
        }
        val image = images[assetId]
        if (image == null) {
            unsupported(element, ExportNoticeKind.MISSING_ASSET, assetId)
            return ""
        }
        val pixels = image.widthPx.toLong() * image.heightPx.toLong()
        if (pixels > limits.maxImagePixels) {
            unsupported(element, ExportNoticeKind.ASSET_LIMIT_EXCEEDED, "image pixel limit")
            return ""
        }
        val existingImageCount = imageMappings.size
        if (existingImageCount >= limits.maxImages) {
            unsupported(element, ExportNoticeKind.ASSET_LIMIT_EXCEEDED, "image count limit")
            return ""
        }
        val fileName = imageMappings[assetId] ?: "image${++imageIndex}.png".also { imageMappings[assetId] = it }
        exported(element)
        val rid = "rIdImage${imageMappings.keys.indexOf(assetId) + 1}"
        val cx = (image.widthPx * 9525L).coerceAtMost(6_096_000L)
        val cy = (image.heightPx * 9525L).coerceAtMost(6_096_000L)
        val alt = escapeXml(element.image?.altText ?: element.figure?.altText ?: "")
        val title = escapeXml(element.image?.title ?: "")
        return """<w:p><w:r><w:drawing><wp:inline distT="0" distB="0" distL="0" distR="0"><wp:extent cx="$cx" cy="$cy"/><wp:docPr id="${imageIndex}" name="Image ${imageIndex}" descr="$alt" title="$title"/><a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture"><pic:pic><pic:nvPicPr><pic:cNvPr id="${imageIndex}" name="${escapeXml(fileName)}" descr="$alt"/></pic:nvPicPr><pic:blipFill><a:blip r:embed="$rid"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill><pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="$cx" cy="$cy"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr></pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>"""
    }

    private fun documentRelationshipsXml(imageMappings: MutableMap<String, String>): ByteArray {
        val relationships = StringBuilder()
        relationships.append("""<Relationship Id="rIdStyles" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        imageMappings.entries.forEachIndexed { index, (assetId, fileName) ->
            relationships.append("""<Relationship Id="rIdImage${index + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/$fileName"/>""")
        }
        hyperlinkTargets.entries.forEach { (rid, target) ->
            relationships.append("""<Relationship Id="$rid" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/hyperlink" Target="${escapeXml(target)}" TargetMode="External"/>""")
        }
        return xml(
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">$relationships</Relationships>""",
        )
    }

    private fun exported(element: DocumentElement) {
        exportedElementCount++
        exportedCounts[element.type] = (exportedCounts[element.type] ?: 0) + 1
    }

    private fun unsupported(element: DocumentElement, kind: ExportNoticeKind, detail: String) {
        notices.add(ExportNotice(kind = kind, elementId = element.id, detail = detail))
    }

    private fun xml(value: String): ByteArray = value.toByteArray(Charsets.UTF_8)

    private fun escapeXml(value: String): String = buildString(value.length) {
        value.forEach { char ->
            when (char) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(char)
            }
        }
    }
}

private object PngEncoder {
    fun encode(image: ExportedImage): ByteArray {
        val width = image.widthPx
        val height = image.heightPx
        val scanlines = ByteArray((width * 4 + 1) * height)
        var offset = 0
        for (y in 0 until height) {
            scanlines[offset++] = 0
            for (x in 0 until width) {
                val argb = image.argbPixels[y * width + x]
                scanlines[offset++] = ((argb ushr 16) and 0xff).toByte()
                scanlines[offset++] = ((argb ushr 8) and 0xff).toByte()
                scanlines[offset++] = (argb and 0xff).toByte()
                scanlines[offset++] = ((argb ushr 24) and 0xff).toByte()
            }
        }
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION)
        deflater.setInput(scanlines)
        deflater.finish()
        val compressed = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (!deflater.finished()) {
            val count = deflater.deflate(buffer)
            if (count > 0) compressed.write(buffer, 0, count)
        }
        deflater.end()

        val output = ByteArrayOutputStream()
        output.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        chunk(output, "IHDR", 13) { data ->
            putInt(data, 0, width)
            putInt(data, 4, height)
            data[8] = 8
            data[9] = 6
            data[10] = 0
            data[11] = 0
            data[12] = 0
        }
        chunk(output, "IDAT", compressed.toByteArray())
        chunk(output, "IEND", 0)
        return output.toByteArray()
    }

    private fun chunk(output: ByteArrayOutputStream, type: String, dataSize: Int, fill: ((ByteArray) -> Unit)? = null) {
        val data = if (fill == null) ByteArray(dataSize) else ByteArray(dataSize).also(fill)
        chunk(output, type, data)
    }

    private fun chunk(output: ByteArrayOutputStream, type: String, data: ByteArray) {
        val length = ByteArray(4)
        putInt(length, 0, data.size)
        output.write(length)
        output.write(type.toByteArray(Charsets.US_ASCII))
        output.write(data)
        val crc = CRC32()
        crc.update(type.toByteArray(Charsets.US_ASCII))
        crc.update(data)
        val crcBytes = ByteArray(4)
        putInt(crcBytes, 0, crc.value.toInt())
        output.write(crcBytes)
    }

    private fun putInt(buffer: ByteArray, offset: Int, value: Int) {
        buffer[offset] = (value ushr 24).toByte()
        buffer[offset + 1] = (value ushr 16).toByte()
        buffer[offset + 2] = (value ushr 8).toByte()
        buffer[offset + 3] = value.toByte()
    }
}
