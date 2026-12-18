package com.universaldocumentstudio.app.data.export

import com.universaldocumentstudio.app.domain.export.ExportFailureReason
import com.universaldocumentstudio.app.domain.export.ExportFormat
import com.universaldocumentstudio.app.domain.export.ExportNoticeKind
import com.universaldocumentstudio.app.domain.export.ExportedImage
import com.universaldocumentstudio.app.domain.export.MarkdownExportLimits
import com.universaldocumentstudio.app.domain.export.MarkdownExportRequest
import com.universaldocumentstudio.app.domain.export.MarkdownExportResult
import com.universaldocumentstudio.app.domain.ir.AnnotationKind
import com.universaldocumentstudio.app.domain.ir.AnnotationPayload
import com.universaldocumentstudio.app.domain.ir.AssetKind
import com.universaldocumentstudio.app.domain.ir.Bounds
import com.universaldocumentstudio.app.domain.ir.ChartKind
import com.universaldocumentstudio.app.domain.ir.ChartPayload
import com.universaldocumentstudio.app.domain.ir.ConnectorPayload
import com.universaldocumentstudio.app.domain.ir.DocumentAsset
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.ElementStyle
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.EquationPayload
import com.universaldocumentstudio.app.domain.ir.FigurePayload
import com.universaldocumentstudio.app.domain.ir.GroupPayload
import com.universaldocumentstudio.app.domain.ir.Hyperlink
import com.universaldocumentstudio.app.domain.ir.HyperlinkKind
import com.universaldocumentstudio.app.domain.ir.ImagePayload
import com.universaldocumentstudio.app.domain.ir.InlineStyle
import com.universaldocumentstudio.app.domain.ir.LayoutMode
import com.universaldocumentstudio.app.domain.ir.LengthUnit
import com.universaldocumentstudio.app.domain.ir.ListInfo
import com.universaldocumentstudio.app.domain.ir.ListItem
import com.universaldocumentstudio.app.domain.ir.ListPayload
import com.universaldocumentstudio.app.domain.ir.RevisionInfo
import com.universaldocumentstudio.app.domain.ir.Section
import com.universaldocumentstudio.app.domain.ir.ShapePayload
import com.universaldocumentstudio.app.domain.ir.SourceInfo
import com.universaldocumentstudio.app.domain.ir.SourceType
import com.universaldocumentstudio.app.domain.ir.TableCell
import com.universaldocumentstudio.app.domain.ir.TablePayload
import com.universaldocumentstudio.app.domain.ir.TableRow
import com.universaldocumentstudio.app.domain.ir.TextPayload
import com.universaldocumentstudio.app.domain.ir.TextRole
import com.universaldocumentstudio.app.domain.ir.TextRun
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownExportEngineTest {
    private fun document(
        elements: List<DocumentElement>,
        title: String = "Sample & <Title>",
        assets: List<DocumentAsset> = emptyList(),
    ): DocumentIr = DocumentIr(
        documentId = "doc",
        title = title,
        sourceInfo = SourceInfo(sourceType = SourceType.TEXT, displayName = "sample.txt"),
        sections = listOf(Section(id = "section", elements = elements)),
        assets = assets,
        revisionInfo = RevisionInfo(revisionId = "revision", createdAtEpochMillis = 0L),
    )

    private fun paragraph(id: String, text: String) = DocumentElement(
        id = id,
        type = ElementType.PARAGRAPH,
        text = TextPayload(plainText = text),
    )

    @Test
    fun `exports semantic markdown with text lists tables images and notices`() = runBlocking {
        val heading = DocumentElement(
            id = "heading",
            type = ElementType.HEADING,
            extensions = buildJsonObject { put("headingLevel", JsonPrimitive(3)) },
            text = TextPayload(
                role = TextRole.HEADING,
                plainText = "Intro *bold* & more",
                runs = listOf(TextRun("Intro *bold* & more", InlineStyle(bold = true))),
            ),
        )
        val styled = DocumentElement(
            id = "styled",
            type = ElementType.PARAGRAPH,
            style = ElementStyle(inline = InlineStyle(underline = true, colorArgb = 0xFFFF0000, alignment = com.universaldocumentstudio.app.domain.ir.TextAlignment.CENTER)),
            text = TextPayload(
                plainText = "links",
                runs = listOf(
                    TextRun(
                        text = "link [x]",
                        hyperlink = Hyperlink("https://example.com/a?x=1&y=2", kind = HyperlinkKind.URL),
                    ),
                    TextRun(text = " bad", hyperlink = Hyperlink("javascript:alert(1)", kind = HyperlinkKind.URL)),
                    TextRun(text = " mail", hyperlink = Hyperlink("a@example.com", kind = HyperlinkKind.EMAIL)),
                ),
            ),
        )
        val quote = DocumentElement(
            id = "quote",
            type = ElementType.PARAGRAPH,
            text = TextPayload(role = TextRole.QUOTE, plainText = "Quoted line"),
        )
        val code = DocumentElement(
            id = "code",
            type = ElementType.PARAGRAPH,
            text = TextPayload(role = TextRole.CODE, plainText = "let x = ```code```", languageTag = "kotlin"),
        )
        val list = DocumentElement(
            id = "list",
            type = ElementType.LIST,
            list = ListPayload(
                ordered = true,
                items = listOf(
                    ListItem(
                        id = "l1",
                        runs = listOf(TextRun("One")),
                        children = listOf(ListItem(id = "l2", runs = listOf(TextRun("Child")))),
                    ),
                    ListItem(id = "l3", runs = listOf(TextRun("Two"))),
                ),
            ),
        )
        val table = DocumentElement(
            id = "table",
            type = ElementType.TABLE,
            table = TablePayload(
                caption = "Cap | <x>",
                headerRowCount = 1,
                rows = listOf(
                    TableRow(
                        isHeader = true,
                        cells = listOf(
                            TableCell(id = "h1", text = TextPayload(plainText = "A | B")),
                            TableCell(id = "h2", text = TextPayload(plainText = "C")),
                        ),
                    ),
                    TableRow(
                        cells = listOf(
                            TableCell(id = "b1", columnSpan = 2, text = TextPayload(plainText = "D")),
                            TableCell(id = "b2", text = TextPayload(plainText = "E")),
                        ),
                    ),
                ),
            ),
        )
        val noHeaderTable = DocumentElement(
            id = "noheader",
            type = ElementType.TABLE,
            table = TablePayload(rows = listOf(TableRow(cells = listOf(TableCell(id = "n1", text = TextPayload(plainText = "N")))))),
        )
        val figure = DocumentElement(
            id = "figure",
            type = ElementType.FIGURE,
            layoutMode = LayoutMode.FIXED,
            bounds = Bounds(0.0, 0.0, 10.0, 10.0, LengthUnit.POINT),
            figure = FigurePayload(
                assetId = "asset",
                altText = "red [img]",
                caption = "Fig *1*",
                rotationDegrees = 30.0,
            ),
        )
        val elements = listOf(heading, styled, quote, code, list, table, noHeaderTable, figure)
        val result = MarkdownExportEngine(workDispatcher = Dispatchers.Unconfined).export(
            MarkdownExportRequest(
                document(
                    elements,
                    assets = listOf(DocumentAsset(id = "asset", kind = AssetKind.EMBEDDED_IMAGE, storageRef = "images/asset")),
                ),
                images = mapOf("asset" to ExportedImage(2, 2, IntArray(4) { 0xFFFF0000.toInt() })),
            ),
        )

        assertTrue(result is MarkdownExportResult.Success)
        val success = result as MarkdownExportResult.Success
        assertEquals(ExportFormat.MARKDOWN, success.report.format)
        assertTrue(success.report.outputValidated)
        assertEquals(8, success.report.exportedElementCount)
        assertEquals(emptyList<String>(), MarkdownOutputValidator.validate(success.markdownBytes))

        val markdown = String(success.markdownBytes, Charsets.UTF_8)
        assertTrue(markdown.startsWith("# Sample & \\<Title\\>"))
        assertTrue(markdown.contains("### **Intro \\*bold\\* & more**"))
        assertTrue(markdown.contains("[link \\[x\\]](<https://example.com/a?x=1&y=2>)"))
        assertFalse(markdown.contains("javascript:"))
        assertTrue(markdown.contains("[ mail](<mailto:a@example.com>)"))
        assertTrue(markdown.contains("> Quoted line"))
        assertTrue(markdown.contains("````kotlin\nlet x = ```code```\n````"))
        assertTrue(markdown.contains("1. One\n    1. Child\n2. Two"))
        assertTrue(markdown.contains("_Cap \\| \\<x\\>_"))
        assertTrue(markdown.contains("| A \\| B | C |"))
        assertTrue(markdown.contains("| D |  | E |"))
        assertTrue(markdown.contains("|  |\n| --- |"))
        assertTrue(markdown.contains("![red \\[img\\]](<data:image/png;base64,"))
        assertTrue(markdown.contains("\n\n_Fig \\*1\\*_"))
        assertTrue(success.report.notices.any { it.kind == ExportNoticeKind.UNSUPPORTED_HYPERLINK && it.elementId == "styled" })
        assertTrue(success.report.notices.any { it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION && it.elementId == "styled" })
        assertTrue(success.report.notices.any { it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION && it.detail == "merged table cells flattened" })
        assertTrue(success.report.notices.any { it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION && it.detail == "table without header row; empty Markdown header inserted" })
        assertTrue(success.report.notices.any { it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION && it.elementId == "figure" })
        assertTrue(success.report.notices.any { it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION && it.detail == "fixed layout and bounds flattened to flow" })
    }

    @Test
    fun `reports unsupported elements and semantic approximations`() = runBlocking {
        val elements = listOf(
            DocumentElement(id = "shape", type = ElementType.SHAPE, shape = ShapePayload()),
            DocumentElement(id = "connector", type = ElementType.CONNECTOR, connector = ConnectorPayload()),
            DocumentElement(id = "group", type = ElementType.GROUP, group = GroupPayload()),
            DocumentElement(id = "chart", type = ElementType.CHART, chart = ChartPayload(kind = ChartKind.LINE)),
            DocumentElement(id = "equation", type = ElementType.EQUATION, equation = EquationPayload()),
            DocumentElement(id = "comment", type = ElementType.COMMENT, annotation = AnnotationPayload(kind = AnnotationKind.COMMENT, text = "c")),
            DocumentElement(id = "unknown", type = ElementType.UNKNOWN),
            DocumentElement(id = "header", type = ElementType.HEADER, text = TextPayload(plainText = "Head")),
            DocumentElement(id = "footer", type = ElementType.FOOTER, text = TextPayload(plainText = "Foot")),
            DocumentElement(id = "footnote", type = ElementType.FOOTNOTE, text = TextPayload(plainText = "Note")),
            DocumentElement(
                id = "listinfo",
                type = ElementType.PARAGRAPH,
                text = TextPayload(plainText = "Item", listInfo = ListInfo(ordered = true, level = 1)),
            ),
        )
        val result = MarkdownExportEngine(workDispatcher = Dispatchers.Unconfined).export(MarkdownExportRequest(document(elements)))
        assertTrue(result is MarkdownExportResult.Success)
        val success = result as MarkdownExportResult.Success
        assertEquals(3, success.report.notices.count { it.kind == ExportNoticeKind.UNSUPPORTED_SHAPE })
        assertEquals(1, success.report.notices.count { it.kind == ExportNoticeKind.UNSUPPORTED_CHART })
        assertEquals(1, success.report.notices.count { it.kind == ExportNoticeKind.UNSUPPORTED_ANNOTATION })
        assertEquals(2, success.report.notices.count { it.kind == ExportNoticeKind.UNSUPPORTED_ELEMENT })
        assertEquals(3, success.report.notices.count { it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION && it.detail?.endsWith("emitted as paragraph") == true })
        assertTrue(success.report.notices.any { it.elementId == "listinfo" && it.detail == "list indentation approximated" })
        val markdown = String(success.markdownBytes, Charsets.UTF_8)
        assertTrue(markdown.contains("    1. Item"))
        assertEquals(4, success.report.exportedElementCount)
    }

    @Test
    fun `missing oversized and count limited images are reported`() = runBlocking {
        val elements = listOf(
            DocumentElement(id = "missing", type = ElementType.IMAGE, image = ImagePayload(assetId = "absent")),
            DocumentElement(id = "large", type = ElementType.IMAGE, image = ImagePayload(assetId = "large")),
            DocumentElement(id = "first", type = ElementType.IMAGE, image = ImagePayload(assetId = "first")),
            DocumentElement(id = "second", type = ElementType.IMAGE, image = ImagePayload(assetId = "second")),
        )
        val assets = listOf("absent", "large", "first", "second").map {
            DocumentAsset(id = it, kind = AssetKind.EMBEDDED_IMAGE, storageRef = "images/$it")
        }
        val result = MarkdownExportEngine(
            workDispatcher = Dispatchers.Unconfined,
            limits = MarkdownExportLimits(maxImagePixels = 3, maxImages = 1),
        ).export(
            MarkdownExportRequest(
                document(elements, assets = assets),
                images = mapOf(
                    "large" to ExportedImage(2, 2, IntArray(4)),
                    "first" to ExportedImage(1, 1, IntArray(1)),
                    "second" to ExportedImage(1, 1, IntArray(1) { 0xFF00FF00.toInt() }),
                ),
            ),
        )
        assertTrue(result is MarkdownExportResult.Success)
        val success = result as MarkdownExportResult.Success
        assertEquals(1, success.report.notices.count { it.kind == ExportNoticeKind.MISSING_ASSET })
        assertEquals(2, success.report.notices.count { it.kind == ExportNoticeKind.ASSET_LIMIT_EXCEEDED })
        val markdown = String(success.markdownBytes, Charsets.UTF_8)
        assertEquals(1, Regex("!\\[").findAll(markdown).count())
    }

    @Test
    fun `empty invalid and limit cases fail closed`() = runBlocking {
        val engine = MarkdownExportEngine(workDispatcher = Dispatchers.Unconfined)
        val empty = engine.export(MarkdownExportRequest(document(emptyList())))
        assertTrue(empty is MarkdownExportResult.Failure)
        assertEquals(ExportFailureReason.EMPTY_DOCUMENT, (empty as MarkdownExportResult.Failure).reason)

        val invalid = engine.export(MarkdownExportRequest(document(listOf(paragraph("dup", "A"), paragraph("dup", "B")))))
        assertTrue(invalid is MarkdownExportResult.Failure)
        assertEquals(ExportFailureReason.INVALID_DOCUMENT, (invalid as MarkdownExportResult.Failure).reason)

        val elementLimited = MarkdownExportEngine(
            workDispatcher = Dispatchers.Unconfined,
            limits = MarkdownExportLimits(maxElements = 1),
        ).export(MarkdownExportRequest(document(listOf(paragraph("a", "A"), paragraph("b", "B")))))
        assertTrue(elementLimited is MarkdownExportResult.Failure)
        assertEquals(ExportFailureReason.ELEMENT_LIMIT_EXCEEDED, (elementLimited as MarkdownExportResult.Failure).reason)

        val tableRows = DocumentElement(
            id = "table",
            type = ElementType.TABLE,
            table = TablePayload(rows = List(2) { TableRow(cells = listOf(TableCell(id = "c$it"))) }),
        )
        val rowLimited = MarkdownExportEngine(
            workDispatcher = Dispatchers.Unconfined,
            limits = MarkdownExportLimits(maxTableRows = 1),
        ).export(MarkdownExportRequest(document(listOf(tableRows))))
        assertTrue(rowLimited is MarkdownExportResult.Failure)
        assertEquals(ExportFailureReason.ELEMENT_LIMIT_EXCEEDED, (rowLimited as MarkdownExportResult.Failure).reason)

        val cellLimited = MarkdownExportEngine(
            workDispatcher = Dispatchers.Unconfined,
            limits = MarkdownExportLimits(maxTableCells = 1),
        ).export(MarkdownExportRequest(document(listOf(tableRows))))
        assertTrue(cellLimited is MarkdownExportResult.Failure)
        assertEquals(ExportFailureReason.ELEMENT_LIMIT_EXCEEDED, (cellLimited as MarkdownExportResult.Failure).reason)
    }

    @Test
    fun `output size and validator failures are handled`() = runBlocking {
        val engine = MarkdownExportEngine(
            workDispatcher = Dispatchers.Unconfined,
            limits = MarkdownExportLimits(maxOutputBytes = 1),
        )
        val tooLarge = engine.export(MarkdownExportRequest(document(listOf(paragraph("p", "A")))))
        assertTrue(tooLarge is MarkdownExportResult.Failure)
        assertEquals(ExportFailureReason.OUTPUT_TOO_LARGE, (tooLarge as MarkdownExportResult.Failure).reason)

        assertTrue(MarkdownOutputValidator.validate(ByteArray(0)).isNotEmpty())
        assertTrue(MarkdownOutputValidator.validate("   \n".toByteArray()).isNotEmpty())
        assertTrue(MarkdownOutputValidator.validate(byteArrayOf(0xFF.toByte())).isNotEmpty())
        assertTrue(MarkdownOutputValidator.validate("ok\u0000".toByteArray()).isNotEmpty())
        assertTrue(MarkdownOutputValidator.validate("# Title\n".toByteArray()).isEmpty())
        assertTrue(MarkdownOutputValidator.validate("# Title\n".toByteArray(), maxBytes = 2).isNotEmpty())
    }

    @Test
    fun `cancellation propagates`() = runBlocking {
        val job = Job()
        val scope = CoroutineScope(Dispatchers.Unconfined + job)
        job.cancel(CancellationException("stop"))
        val engine = MarkdownExportEngine(workDispatcher = Dispatchers.Unconfined)
        var cancelled = false
        try {
            scope.async {
                engine.export(MarkdownExportRequest(document(listOf(paragraph("p", "A")))))
            }.await()
        } catch (cancel: CancellationException) {
            cancelled = true
        } finally {
            job.cancel()
        }
        assertTrue(cancelled)
    }
}
