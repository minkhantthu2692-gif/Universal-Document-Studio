package com.universaldocumentstudio.app.data.export

import com.universaldocumentstudio.app.domain.export.ExportFailureReason
import com.universaldocumentstudio.app.domain.export.ExportFormat
import com.universaldocumentstudio.app.domain.export.ExportNotice
import com.universaldocumentstudio.app.domain.export.ExportNoticeKind
import com.universaldocumentstudio.app.domain.export.ExportReport
import com.universaldocumentstudio.app.domain.export.ExportedImage
import com.universaldocumentstudio.app.domain.export.HtmlExportLimits
import com.universaldocumentstudio.app.domain.export.HtmlExportRequest
import com.universaldocumentstudio.app.domain.export.HtmlExportResult
import com.universaldocumentstudio.app.domain.export.HtmlExporter
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.DocumentIrValidator
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.InlineStyle
import com.universaldocumentstudio.app.domain.ir.LayoutMode
import com.universaldocumentstudio.app.domain.ir.ListItem
import com.universaldocumentstudio.app.domain.ir.TablePayload
import com.universaldocumentstudio.app.domain.ir.TextPayload
import com.universaldocumentstudio.app.domain.ir.TextRole
import com.universaldocumentstudio.app.domain.ir.TextRun
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class HtmlExportEngine(
    private val workDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val limits: HtmlExportLimits = HtmlExportLimits(),
) : HtmlExporter {
    override suspend fun export(request: HtmlExportRequest): HtmlExportResult = withContext(workDispatcher) {
        ensureActive()
        val document = request.document
        val validationIssues = DocumentIrValidator.validate(document)
        if (validationIssues.isNotEmpty()) {
            val issue = validationIssues.first()
            return@withContext HtmlExportResult.Failure(
                reason = ExportFailureReason.INVALID_DOCUMENT,
                detail = "${issue.path}: ${issue.message}",
            )
        }
        val elements = markupElements(document)
        if (elements.isEmpty()) {
            return@withContext HtmlExportResult.Failure(
                reason = ExportFailureReason.EMPTY_DOCUMENT,
                detail = "document has no section or page elements",
            )
        }
        if (elements.size > limits.maxElements) {
            return@withContext HtmlExportResult.Failure(
                reason = ExportFailureReason.ELEMENT_LIMIT_EXCEEDED,
                detail = "element count ${elements.size} exceeds ${limits.maxElements}",
            )
        }
        for (element in elements) {
            ensureActive()
            if (element.type == ElementType.TABLE) {
                val table = element.table ?: continue
                if (table.rows.size > limits.maxTableRows) {
                    return@withContext HtmlExportResult.Failure(
                        reason = ExportFailureReason.ELEMENT_LIMIT_EXCEEDED,
                        detail = "table row count ${table.rows.size} exceeds ${limits.maxTableRows}",
                    )
                }
                val cells = table.rows.sumOf { it.cells.size }
                if (cells > limits.maxTableCells) {
                    return@withContext HtmlExportResult.Failure(
                        reason = ExportFailureReason.ELEMENT_LIMIT_EXCEEDED,
                        detail = "table cell count $cells exceeds ${limits.maxTableCells}",
                    )
                }
            }
        }

        val context = currentCoroutineContext()
        val builder = HtmlDocumentBuilder(document, request.images, limits) { context.ensureActive() }
        try {
            val bytes = builder.build()
            currentCoroutineContext().ensureActive()
            if (bytes.size > limits.maxOutputBytes) {
                return@withContext HtmlExportResult.Failure(
                    reason = ExportFailureReason.OUTPUT_TOO_LARGE,
                    detail = "HTML output ${bytes.size} bytes exceeds ${limits.maxOutputBytes}",
                    report = builder.report(bytes.size, false),
                )
            }
            val issues = HtmlOutputValidator.validate(bytes, limits.maxOutputBytes)
            val report = builder.report(bytes.size, issues.isEmpty())
            if (issues.isNotEmpty()) {
                HtmlExportResult.Failure(
                    reason = ExportFailureReason.OUTPUT_VALIDATION_FAILED,
                    detail = issues.first(),
                    report = report,
                )
            } else {
                HtmlExportResult.Success(bytes, report)
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            HtmlExportResult.Failure(
                reason = ExportFailureReason.EXPORT_FAILED,
                detail = error.javaClass.simpleName,
                report = builder.report(0, false),
            )
        }
    }
}

object HtmlOutputValidator {
    fun validate(bytes: ByteArray, maxBytes: Int = 64 * 1024 * 1024): List<String> {
        if (bytes.isEmpty()) return listOf("HTML output is empty")
        if (bytes.size > maxBytes) return listOf("HTML output exceeds size limit")
        val text = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (error: Exception) {
            return listOf("HTML output is not valid UTF-8")
        }
        val issues = mutableListOf<String>()
        if (text.contains('\u0000')) issues.add("HTML output contains NUL characters")
        val trimmed = text.trimStart { it == '\uFEFF' || it.isWhitespace() }
        if (!trimmed.startsWith("<!DOCTYPE html>")) issues.add("HTML output is missing doctype")
        if (!trimmed.contains("<html")) issues.add("HTML output is missing html element")
        if (!trimmed.contains("<body")) issues.add("HTML output is missing body element")
        if (!text.trimEnd().endsWith("</html>")) issues.add("HTML output is missing closing html tag")
        return issues
    }
}

private class HtmlDocumentBuilder(
    private val document: DocumentIr,
    private val images: Map<String, ExportedImage>,
    private val limits: HtmlExportLimits,
    private val cancellationCheck: () -> Unit,
) {
    private val notices = mutableListOf<ExportNotice>()
    private val exportedCounts = mutableMapOf<ElementType, Int>()
    private var exportedElementCount = 0
    private val imageDataUris = linkedMapOf<String, String>()

    fun build(): ByteArray {
        val elements = markupElements(document)
        if (elements.any { it.layoutMode == LayoutMode.FIXED || it.bounds != null }) {
            notices += ExportNotice(ExportNoticeKind.LAYOUT_APPROXIMATION, null, "fixed layout and bounds flattened to flow")
        }
        val body = StringBuilder()
        elements.forEach { element ->
            cancellationCheck()
            val rendered = renderElement(element)
            if (rendered.isNotEmpty()) {
                body.append(rendered).append('\n')
            }
        }
        val language = (document.documentSettings.defaultLanguageTag ?: document.metadata.locale)
            ?.takeIf { it.isNotBlank() }
        val htmlAttributes = if (language != null) {
            " lang=\"${markupEscapeHtml(language, attribute = true)}\""
        } else {
            ""
        }
        val title = document.title.ifBlank { "Document" }.replace('\n', ' ').replace('\r', ' ')
        val html = buildString {
            append("<!DOCTYPE html>\n")
            append("<html").append(htmlAttributes).append(">\n")
            append("<head>\n")
            append("<meta charset=\"utf-8\">\n")
            append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n")
            append("<title>").append(markupEscapeHtml(title)).append("</title>\n")
            document.metadata.author?.takeIf { it.isNotBlank() }?.let {
                append("<meta name=\"author\" content=\"").append(markupEscapeHtml(it, attribute = true)).append("\">\n")
            }
            document.metadata.subject?.takeIf { it.isNotBlank() }?.let {
                append("<meta name=\"description\" content=\"").append(markupEscapeHtml(it, attribute = true)).append("\">\n")
            }
            if (document.metadata.keywords.isNotEmpty()) {
                val keywords = document.metadata.keywords.joinToString(", ")
                append("<meta name=\"keywords\" content=\"").append(markupEscapeHtml(keywords, attribute = true)).append("\">\n")
            }
            append("</head>\n")
            append("<body>\n")
            if (body.isNotEmpty()) append(body)
            append("</body>\n")
            append("</html>\n")
        }
        return html.toByteArray(Charsets.UTF_8)
    }

    fun report(outputByteCount: Int, outputValidated: Boolean): ExportReport = ExportReport(
        format = ExportFormat.HTML,
        pageCount = if (document.pages.isEmpty()) 1 else document.pages.size.coerceAtLeast(1),
        exportedElementCount = exportedElementCount,
        exportedElementCounts = exportedCounts.toMap(),
        notices = notices.toList(),
        outputByteCount = outputByteCount,
        outputValidated = outputValidated,
    )

    private fun renderElement(element: DocumentElement): String = when (element.type) {
        ElementType.PARAGRAPH,
        ElementType.HEADING,
        ElementType.LIST,
        ElementType.HEADER,
        ElementType.FOOTER,
        ElementType.FOOTNOTE -> renderTextLike(element)

        ElementType.TABLE -> {
            val table = element.table
            if (table != null) renderTable(element, table) else {
                unsupported(element, ExportNoticeKind.UNSUPPORTED_ELEMENT, "missing table payload")
                ""
            }
        }

        ElementType.IMAGE, ElementType.FIGURE -> renderImage(element)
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
        ElementType.HIGHLIGHT,
        ElementType.NOTE -> {
            unsupported(element, ExportNoticeKind.UNSUPPORTED_ANNOTATION, element.type.name)
            ""
        }

        ElementType.UNKNOWN -> {
            unsupported(element, ExportNoticeKind.UNSUPPORTED_ELEMENT, "unknown")
            ""
        }
    }

    private fun renderTextLike(element: DocumentElement): String {
        val text = element.text
        val list = element.list
        return when {
            element.type == ElementType.LIST -> {
                if (list == null || list.items.isEmpty()) {
                    unsupported(element, ExportNoticeKind.UNSUPPORTED_ELEMENT, "empty list")
                    ""
                } else {
                    styleNotice(element, markupAllListRuns(list.items), supportsUnderline = true)
                    markExported(element)
                    wrapSemantic(element, renderListItems(element, list.items, list.ordered, 0, element.style?.inline))
                }
            }

            text != null -> {
                styleNotice(element, markupRuns(text), supportsUnderline = true)
                markExported(element)
                wrapSemantic(element, renderTextPayload(element, text))
            }

            list != null -> {
                if (list.items.isEmpty()) {
                    unsupported(element, ExportNoticeKind.UNSUPPORTED_ELEMENT, "empty list")
                    ""
                } else {
                    styleNotice(element, markupAllListRuns(list.items), supportsUnderline = true)
                    markExported(element)
                    wrapSemantic(element, renderListItems(element, list.items, list.ordered, 0, element.style?.inline))
                }
            }

            else -> {
                unsupported(element, ExportNoticeKind.UNSUPPORTED_ELEMENT, "missing text/list payload")
                ""
            }
        }
    }

    private fun wrapSemantic(element: DocumentElement, content: String): String = when (element.type) {
        ElementType.HEADER -> "<header>$content</header>"
        ElementType.FOOTER -> "<footer>$content</footer>"
        ElementType.FOOTNOTE -> "<aside class=\"footnote\">$content</aside>"
        else -> content
    }

    private fun renderTextPayload(element: DocumentElement, payload: TextPayload): String {
        val headingLevel = markupHeadingLevel(element)
        if (headingLevel != null) {
            val content = renderRuns(element, markupRuns(payload), element.style?.inline)
            return "<h$headingLevel>$content</h$headingLevel>"
        }
        val role = payload.role
        if (role == TextRole.CODE) {
            val raw = if (payload.runs.isNotEmpty()) {
                payload.runs.joinToString("") { it.text }
            } else {
                payload.plainText
            }
            return "<pre><code>${markupEscapeHtml(raw)}</code></pre>"
        }
        val content = renderRuns(element, markupRuns(payload), element.style?.inline)
        val listInfo = payload.listInfo
        if (listInfo != null && role != TextRole.QUOTE) {
            if (listInfo.level > 0) {
                notices += ExportNotice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "list indentation approximated")
            }
            val tag = if (listInfo.ordered) "ol" else "ul"
            return "<$tag><li>$content</li></$tag>"
        }
        return when (role) {
            TextRole.QUOTE -> "<blockquote><p>$content</p></blockquote>"
            TextRole.SUBTITLE -> "<p class=\"subtitle\">$content</p>"
            TextRole.CAPTION -> "<p class=\"caption\">$content</p>"
            TextRole.TITLE, TextRole.HEADING -> "<h1>$content</h1>"
            TextRole.CODE -> "<pre><code>${markupEscapeHtml(payload.plainText)}</code></pre>"
            TextRole.BODY, TextRole.OTHER -> "<p>$content</p>"
        }
    }

    private fun renderListItems(
        element: DocumentElement,
        items: List<ListItem>,
        ordered: Boolean,
        baseLevel: Int,
        inherited: InlineStyle?,
    ): String {
        if (items.isEmpty()) return ""
        val tag = if (ordered) "ol" else "ul"
        val out = StringBuilder()
        out.append("<$tag>")
        var currentLevel = baseLevel
        var first = true
        for (item in items) {
            cancellationCheck()
            val rawLevel = baseLevel + item.level.coerceIn(0, 8)
            val level = if (first) baseLevel else rawLevel.coerceAtMost(currentLevel + 1).coerceAtLeast(baseLevel)
            if (first) {
                first = false
            } else {
                when {
                    level == currentLevel -> out.append("</li>")
                    level > currentLevel -> {
                        out.append("<$tag>")
                        currentLevel = level
                    }
                    else -> {
                        out.append("</li>")
                        while (currentLevel > level) {
                            out.append("</$tag></li>")
                            currentLevel--
                        }
                    }
                }
            }
            val content = renderRuns(element, item.runs, inherited)
            val children = if (item.children.isNotEmpty()) {
                renderListItems(element, item.children, ordered, currentLevel + 1, inherited)
            } else {
                ""
            }
            out.append("<li>").append(content).append(children)
        }
        out.append("</li>")
        while (currentLevel > baseLevel) {
            out.append("</$tag></li>")
            currentLevel--
        }
        out.append("</$tag>")
        return out.toString()
    }

    private fun renderRuns(element: DocumentElement, runs: List<TextRun>, inherited: InlineStyle?): String {
        if (runs.isEmpty()) return ""
        val out = StringBuilder()
        runs.forEach { run ->
            cancellationCheck()
            val style = run.style ?: inherited
            var content = markupHtmlLineBreaks(markupEscapeHtml(run.text))
            if (style != null) {
                if (style.bold == true) content = "<strong>$content</strong>"
                if (style.italic == true) content = "<em>$content</em>"
                if (style.underline == true) content = "<u>$content</u>"
                if (style.strikeThrough == true) content = "<s>$content</s>"
            }
            val hyperlink = run.hyperlink
            if (hyperlink != null) {
                val href = markupSafeHref(hyperlink.kind, hyperlink.target)
                if (href == null) {
                    notices += ExportNotice(ExportNoticeKind.UNSUPPORTED_HYPERLINK, element.id, hyperlink.kind.name)
                } else {
                    val title = hyperlink.tooltip?.takeIf { it.isNotBlank() }?.let {
                        " title=\"${markupEscapeHtml(it, attribute = true)}\""
                    }.orEmpty()
                    content = "<a href=\"${markupEscapeHtml(href, attribute = true)}\"$title>$content</a>"
                }
            }
            out.append(content)
        }
        return out.toString()
    }

    private fun renderTable(element: DocumentElement, table: TablePayload): String {
        if (table.rows.isEmpty()) {
            unsupported(element, ExportNoticeKind.UNSUPPORTED_ELEMENT, "empty table")
            return ""
        }
        val cellRuns = table.rows.flatMap { row ->
            row.cells.flatMap { cell -> cell.text?.let { markupRuns(it) } ?: emptyList() }
        }
        styleNotice(element, cellRuns, supportsUnderline = true)
        fun isHeaderRow(index: Int): Boolean = table.rows[index].isHeader || index < table.headerRowCount
        fun rowHtml(index: Int): String {
            val cellTag = if (isHeaderRow(index)) "th" else "td"
            val cells = table.rows[index].cells.joinToString("") { cell ->
                cancellationCheck()
                val rowSpan = cell.rowSpan.coerceIn(1, 65_534)
                val columnSpan = cell.columnSpan.coerceIn(1, 65_534)
                val attributes = buildString {
                    if (rowSpan > 1) append(" rowspan=\"").append(rowSpan).append('"')
                    if (columnSpan > 1) append(" colspan=\"").append(columnSpan).append('"')
                }
                val content = cell.text?.let { renderRuns(element, markupRuns(it), null) } ?: ""
                "<$cellTag$attributes>$content</$cellTag>"
            }
            return "<tr>$cells</tr>"
        }
        val caption = table.caption?.takeIf { it.isNotBlank() }?.let {
            "<caption>${markupHtmlLineBreaks(markupEscapeHtml(it))}</caption>"
        }.orEmpty()
        val leadingHeaderCount = table.rows.indices.takeWhile { isHeaderRow(it) }.size
        val out = StringBuilder("<table>")
        out.append(caption)
        if (leadingHeaderCount > 0) {
            out.append("<thead>")
            for (index in 0 until leadingHeaderCount) out.append(rowHtml(index))
            out.append("</thead>")
        }
        if (leadingHeaderCount < table.rows.size) {
            out.append("<tbody>")
            for (index in leadingHeaderCount until table.rows.size) out.append(rowHtml(index))
            out.append("</tbody>")
        }
        out.append("</table>")
        markExported(element)
        return out.toString()
    }

    private fun renderImage(element: DocumentElement): String {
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
        if (!imageDataUris.containsKey(assetId) && imageDataUris.size >= limits.maxImages) {
            unsupported(element, ExportNoticeKind.ASSET_LIMIT_EXCEEDED, "image count limit")
            return ""
        }
        val dataUri = imageDataUris.getOrPut(assetId) {
            cancellationCheck()
            val encoded = Base64.getEncoder().encodeToString(ExportPngEncoder.encode(image))
            "data:image/png;base64,$encoded"
        }
        val alt = markupEscapeHtml(element.image?.altText ?: element.figure?.altText ?: "", attribute = true)
        val title = element.image?.title?.takeIf { it.isNotBlank() }?.let {
            " title=\"${markupEscapeHtml(it, attribute = true)}\""
        }.orEmpty()
        val rotation = element.image?.rotationDegrees ?: element.figure?.rotationDegrees ?: 0.0
        if (rotation != 0.0) {
            notices += ExportNotice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "image rotation not preserved")
        }
        val imageTag = "<img src=\"$dataUri\" alt=\"$alt\"$title>"
        markExported(element)
        if (element.type != ElementType.FIGURE) return imageTag
        val caption = element.figure?.caption?.takeIf { it.isNotBlank() }?.let {
            "<figcaption>${markupHtmlLineBreaks(markupEscapeHtml(it))}</figcaption>"
        }.orEmpty()
        return "<figure>$imageTag$caption</figure>"
    }

    private fun styleNotice(element: DocumentElement, runs: List<TextRun>, supportsUnderline: Boolean) {
        if (markupHasDroppedStyle(element.style?.reference, element.style?.inline, runs, supportsUnderline)) {
            notices += ExportNotice(
                ExportNoticeKind.LAYOUT_APPROXIMATION,
                element.id,
                "font, size, color, alignment or style reference approximated",
            )
        }
    }

    private fun unsupported(element: DocumentElement, kind: ExportNoticeKind, detail: String) {
        notices += ExportNotice(kind, element.id, detail)
    }

    private fun markExported(element: DocumentElement) {
        exportedElementCount += 1
        exportedCounts[element.type] = (exportedCounts[element.type] ?: 0) + 1
    }
}
