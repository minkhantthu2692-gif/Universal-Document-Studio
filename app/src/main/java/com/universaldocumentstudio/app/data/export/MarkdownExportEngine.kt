package com.universaldocumentstudio.app.data.export

import com.universaldocumentstudio.app.domain.export.ExportFailureReason
import com.universaldocumentstudio.app.domain.export.ExportFormat
import com.universaldocumentstudio.app.domain.export.ExportNotice
import com.universaldocumentstudio.app.domain.export.ExportNoticeKind
import com.universaldocumentstudio.app.domain.export.ExportReport
import com.universaldocumentstudio.app.domain.export.ExportedImage
import com.universaldocumentstudio.app.domain.export.MarkdownExportLimits
import com.universaldocumentstudio.app.domain.export.MarkdownExportRequest
import com.universaldocumentstudio.app.domain.export.MarkdownExportResult
import com.universaldocumentstudio.app.domain.export.MarkdownExporter
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.DocumentIrValidator
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.InlineStyle
import com.universaldocumentstudio.app.domain.ir.LayoutMode
import com.universaldocumentstudio.app.domain.ir.ListItem
import com.universaldocumentstudio.app.domain.ir.ListPayload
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

class MarkdownExportEngine(
    private val workDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val limits: MarkdownExportLimits = MarkdownExportLimits(),
) : MarkdownExporter {
    override suspend fun export(request: MarkdownExportRequest): MarkdownExportResult = withContext(workDispatcher) {
        ensureActive()
        val document = request.document
        val validationIssues = DocumentIrValidator.validate(document)
        if (validationIssues.isNotEmpty()) {
            val issue = validationIssues.first()
            return@withContext MarkdownExportResult.Failure(
                reason = ExportFailureReason.INVALID_DOCUMENT,
                detail = "${issue.path}: ${issue.message}",
            )
        }
        val elements = markupElements(document)
        if (elements.isEmpty()) {
            return@withContext MarkdownExportResult.Failure(
                reason = ExportFailureReason.EMPTY_DOCUMENT,
                detail = "document has no section or page elements",
            )
        }
        if (elements.size > limits.maxElements) {
            return@withContext MarkdownExportResult.Failure(
                reason = ExportFailureReason.ELEMENT_LIMIT_EXCEEDED,
                detail = "element count ${elements.size} exceeds ${limits.maxElements}",
            )
        }
        for (element in elements) {
            ensureActive()
            if (element.type == ElementType.TABLE) {
                val table = element.table ?: continue
                if (table.rows.size > limits.maxTableRows) {
                    return@withContext MarkdownExportResult.Failure(
                        reason = ExportFailureReason.ELEMENT_LIMIT_EXCEEDED,
                        detail = "table row count ${table.rows.size} exceeds ${limits.maxTableRows}",
                    )
                }
                val cells = table.rows.sumOf { it.cells.size }
                if (cells > limits.maxTableCells) {
                    return@withContext MarkdownExportResult.Failure(
                        reason = ExportFailureReason.ELEMENT_LIMIT_EXCEEDED,
                        detail = "table cell count $cells exceeds ${limits.maxTableCells}",
                    )
                }
            }
        }

        val context = currentCoroutineContext()
        val builder = MarkdownDocumentBuilder(document, request.images, limits) { context.ensureActive() }
        try {
            val bytes = builder.build()
            currentCoroutineContext().ensureActive()
            if (bytes.size > limits.maxOutputBytes) {
                return@withContext MarkdownExportResult.Failure(
                    reason = ExportFailureReason.OUTPUT_TOO_LARGE,
                    detail = "Markdown output ${bytes.size} bytes exceeds ${limits.maxOutputBytes}",
                    report = builder.report(bytes.size, false),
                )
            }
            val issues = MarkdownOutputValidator.validate(bytes, limits.maxOutputBytes)
            val report = builder.report(bytes.size, issues.isEmpty())
            if (issues.isNotEmpty()) {
                MarkdownExportResult.Failure(
                    reason = ExportFailureReason.OUTPUT_VALIDATION_FAILED,
                    detail = issues.first(),
                    report = report,
                )
            } else {
                MarkdownExportResult.Success(bytes, report)
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            MarkdownExportResult.Failure(
                reason = ExportFailureReason.EXPORT_FAILED,
                detail = error.javaClass.simpleName,
                report = builder.report(0, false),
            )
        }
    }
}

object MarkdownOutputValidator {
    fun validate(bytes: ByteArray, maxBytes: Int = 64 * 1024 * 1024): List<String> {
        if (bytes.isEmpty()) return listOf("Markdown output is empty")
        if (bytes.size > maxBytes) return listOf("Markdown output exceeds size limit")
        val text = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (error: Exception) {
            return listOf("Markdown output is not valid UTF-8")
        }
        val issues = mutableListOf<String>()
        if (text.contains('\u0000')) issues.add("Markdown output contains NUL characters")
        if (text.isBlank()) issues.add("Markdown output is blank")
        return issues
    }
}

private class MarkdownDocumentBuilder(
    private val document: DocumentIr,
    private val images: Map<String, ExportedImage>,
    private val limits: MarkdownExportLimits,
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
        val blocks = mutableListOf<String>()
        document.title.takeIf { it.isNotBlank() }?.let { title ->
            val singleLine = title.replace('\n', ' ').replace('\r', ' ')
            blocks += "# ${markupEscapeMarkdown(singleLine)}"
        }
        elements.forEach { element ->
            cancellationCheck()
            val block = renderElement(element)
            if (block.isNotBlank()) blocks += block
        }
        val text = if (blocks.isEmpty()) "" else blocks.joinToString("\n\n") + "\n"
        return text.toByteArray(Charsets.UTF_8)
    }

    fun report(outputByteCount: Int, outputValidated: Boolean): ExportReport = ExportReport(
        format = ExportFormat.MARKDOWN,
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
                    styleNotice(element, markupAllListRuns(list.items))
                    markExported(element)
                    wrapSemantic(element, renderList(element, list, element.style?.inline))
                }
            }

            text != null -> {
                styleNotice(element, markupRuns(text))
                markExported(element)
                wrapSemantic(element, renderTextPayload(element, text))
            }

            list != null -> {
                if (list.items.isEmpty()) {
                    unsupported(element, ExportNoticeKind.UNSUPPORTED_ELEMENT, "empty list")
                    ""
                } else {
                    styleNotice(element, markupAllListRuns(list.items))
                    markExported(element)
                    wrapSemantic(element, renderList(element, list, element.style?.inline))
                }
            }

            else -> {
                unsupported(element, ExportNoticeKind.UNSUPPORTED_ELEMENT, "missing text/list payload")
                ""
            }
        }
    }

    private fun wrapSemantic(element: DocumentElement, content: String): String = when (element.type) {
        ElementType.HEADER, ElementType.FOOTER, ElementType.FOOTNOTE -> {
            notices += ExportNotice(
                ExportNoticeKind.LAYOUT_APPROXIMATION,
                element.id,
                "${element.type.name} emitted as paragraph",
            )
            content
        }

        else -> content
    }

    private fun renderTextPayload(element: DocumentElement, payload: TextPayload): String {
        val headingLevel = markupHeadingLevel(element)
        if (headingLevel != null) {
            val content = renderRuns(element, markupRuns(payload), element.style?.inline)
            return "${"#".repeat(headingLevel)} ${content.replace("<br>", " ")}"
        }
        val role = payload.role
        if (role == TextRole.CODE) {
            val raw = if (payload.runs.isNotEmpty()) {
                payload.runs.joinToString("") { it.text }
            } else {
                payload.plainText
            }
            return codeBlock(raw, payload.languageTag)
        }
        val content = renderRuns(element, markupRuns(payload), element.style?.inline)
        val listInfo = payload.listInfo
        if (listInfo != null && role != TextRole.QUOTE) {
            val level = listInfo.level.coerceIn(0, 8)
            if (level > 0) {
                notices += ExportNotice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "list indentation approximated")
            }
            val marker = if (listInfo.ordered) "1. " else "- "
            return "    ".repeat(level) + marker + content
        }
        return when (role) {
            TextRole.QUOTE -> "> $content"
            TextRole.CODE -> codeBlock(payload.plainText, payload.languageTag)
            TextRole.TITLE, TextRole.HEADING -> "# ${content.replace("<br>", " ")}"
            TextRole.SUBTITLE, TextRole.CAPTION, TextRole.BODY, TextRole.OTHER -> content
        }
    }

    private fun renderList(element: DocumentElement, list: ListPayload, inherited: InlineStyle?): String {
        if (list.items.isEmpty()) return ""
        val lines = mutableListOf<String>()
        val orderedCounters = mutableMapOf<Int, Int>()
        fun appendItems(items: List<ListItem>, levelOffset: Int) {
            items.forEach { item ->
                cancellationCheck()
                val level = levelOffset + item.level.coerceIn(0, 8)
                val marker = if (list.ordered) {
                    orderedCounters.keys.filter { it > level }.forEach { orderedCounters.remove(it) }
                    val next = (orderedCounters[level] ?: 0) + 1
                    orderedCounters[level] = next
                    "$next. "
                } else {
                    "- "
                }
                val content = renderRuns(element, item.runs, inherited)
                lines += "    ".repeat(level) + marker + content
                if (item.children.isNotEmpty()) {
                    appendItems(item.children, level + 1)
                }
            }
        }
        appendItems(list.items, 0)
        return lines.joinToString("\n")
    }

    private fun codeBlock(raw: String, languageTag: String?): String {
        var fence = "```"
        while (raw.contains(fence)) fence += "`"
        val language = languageTag
            ?.takeIf { it.matches(Regex("[A-Za-z0-9_+.#-]+")) }
            .orEmpty()
        return "$fence$language\n$raw\n$fence"
    }

    private fun renderRuns(element: DocumentElement, runs: List<TextRun>, inherited: InlineStyle?): String {
        if (runs.isEmpty()) return ""
        return runs.joinToString("") { run ->
            cancellationCheck()
            var content = markupMarkdownLineBreaks(markupEscapeMarkdown(run.text))
            val style = run.style ?: inherited
            if (style != null) {
                if (style.bold == true) content = "**$content**"
                if (style.italic == true) content = "*$content*"
                if (style.strikeThrough == true) content = "~~$content~~"
            }
            val hyperlink = run.hyperlink
            if (hyperlink != null) {
                val href = markupSafeHref(hyperlink.kind, hyperlink.target)
                if (href == null) {
                    notices += ExportNotice(ExportNoticeKind.UNSUPPORTED_HYPERLINK, element.id, hyperlink.kind.name)
                } else {
                    content = "[$content](<${markupMarkdownLinkDestination(href)}>)"
                }
            }
            content
        }
    }

    private fun renderTable(element: DocumentElement, table: TablePayload): String {
        if (table.rows.isEmpty()) {
            unsupported(element, ExportNoticeKind.UNSUPPORTED_ELEMENT, "empty table")
            return ""
        }
        val cellRuns = table.rows.flatMap { row ->
            row.cells.flatMap { cell -> cell.text?.let { markupRuns(it) } ?: emptyList() }
        }
        styleNotice(element, cellRuns)
        if (table.rows.any { row -> row.cells.any { it.rowSpan > 1 || it.columnSpan > 1 } }) {
            notices += ExportNotice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "merged table cells flattened")
        }
        val expandedRows = table.rows.map { row ->
            buildList {
                row.cells.forEach { cell ->
                    cancellationCheck()
                    val span = cell.columnSpan.coerceIn(1, 1_000)
                    val content = cell.text?.let { renderRuns(element, markupRuns(it), null) } ?: ""
                    add(content)
                    repeat(span - 1) { add("") }
                }
            }
        }
        val columnCount = maxOf(
            table.columnCount?.coerceIn(0, limits.maxTableCells) ?: 0,
            expandedRows.maxOfOrNull { it.size } ?: 0,
        )
        if (columnCount == 0) {
            unsupported(element, ExportNoticeKind.UNSUPPORTED_ELEMENT, "empty table")
            return ""
        }
        fun isHeaderRow(index: Int): Boolean = table.rows[index].isHeader || index < table.headerRowCount
        val headerIndices = table.rows.indices.filter { isHeaderRow(it) }
        val firstRowIsHeader = headerIndices.contains(0)
        val headerCells = if (firstRowIsHeader) {
            expandedRows[0]
        } else {
            notices += ExportNotice(
                ExportNoticeKind.LAYOUT_APPROXIMATION,
                element.id,
                "table without header row; empty Markdown header inserted",
            )
            emptyList()
        }
        if (headerIndices.size > 1 || (headerIndices.isNotEmpty() && !firstRowIsHeader)) {
            notices += ExportNotice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "multiple header rows flattened to one")
        }
        fun formatRow(cells: List<String>): String {
            val padded = List(columnCount) { index -> cells.getOrElse(index) { "" } }
            return "| " + padded.joinToString(" | ") + " |"
        }
        val lines = mutableListOf<String>()
        lines += formatRow(headerCells)
        lines += "| " + List(columnCount) { "---" }.joinToString(" | ") + " |"
        val bodyRows = if (firstRowIsHeader) expandedRows.drop(1) else expandedRows
        bodyRows.forEach { lines += formatRow(it) }
        val tableBlock = lines.joinToString("\n")
        val caption = table.caption?.takeIf { it.isNotBlank() }?.let {
            "_${markupMarkdownLineBreaks(markupEscapeMarkdown(it))}_"
        }
        markExported(element)
        return if (caption != null) "$caption\n\n$tableBlock" else tableBlock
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
        val altText = (element.image?.altText ?: element.figure?.altText ?: "")
            .replace('\n', ' ')
            .replace('\r', ' ')
        val alt = markupEscapeMarkdown(altText)
        val title = element.image?.title?.takeIf { it.isNotBlank() }?.let {
            val single = it.replace('\n', ' ').replace('\r', ' ')
            " \"${markupEscapeMarkdown(single).replace("\"", "\\\"")}\""
        }.orEmpty()
        val rotation = element.image?.rotationDegrees ?: element.figure?.rotationDegrees ?: 0.0
        if (rotation != 0.0) {
            notices += ExportNotice(ExportNoticeKind.LAYOUT_APPROXIMATION, element.id, "image rotation not preserved")
        }
        val imageBlock = "![$alt](<$dataUri>$title)"
        markExported(element)
        if (element.type != ElementType.FIGURE) return imageBlock
        val caption = element.figure?.caption?.takeIf { it.isNotBlank() }?.let {
            "_${markupMarkdownLineBreaks(markupEscapeMarkdown(it))}_"
        }
        return if (caption != null) "$imageBlock\n\n$caption" else imageBlock
    }

    private fun styleNotice(element: DocumentElement, runs: List<TextRun>) {
        if (markupHasDroppedStyle(element.style?.reference, element.style?.inline, runs, supportsUnderline = false)) {
            notices += ExportNotice(
                ExportNoticeKind.LAYOUT_APPROXIMATION,
                element.id,
                "font, size, color, alignment, underline or style reference approximated",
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
