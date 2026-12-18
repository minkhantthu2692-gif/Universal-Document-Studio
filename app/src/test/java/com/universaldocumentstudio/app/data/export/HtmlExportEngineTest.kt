package com.universaldocumentstudio.app.data.export

import com.universaldocumentstudio.app.domain.export.ExportFailureReason
import com.universaldocumentstudio.app.domain.export.ExportFormat
import com.universaldocumentstudio.app.domain.export.ExportNoticeKind
import com.universaldocumentstudio.app.domain.export.ExportedImage
import com.universaldocumentstudio.app.domain.export.HtmlExportLimits
import com.universaldocumentstudio.app.domain.export.HtmlExportRequest
import com.universaldocumentstudio.app.domain.export.HtmlExportResult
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
import com.universaldocumentstudio.app.domain.ir.DocumentMetadata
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

class HtmlExportEngineTest {
    private fun document(
        elements: List<DocumentElement>,
        title: String = "Sample & <Title>",
        assets: List<DocumentAsset> = emptyList(),
        metadata: DocumentMetadata = DocumentMetadata(),
        locale: String? = null,
    ): DocumentIr = DocumentIr(
        documentId = "doc",
        title = title,
        sourceInfo = SourceInfo(sourceType = SourceType.TEXT, displayName = "sample.txt"),
        documentSettings = com.universaldocumentstudio.app.domain.ir.DocumentSettings(defaultLanguageTag = locale),
        sections = listOf(Section(id = "section", elements = elements)),
        assets = assets,
        metadata = metadata,
        revisionInfo = RevisionInfo(revisionId = "revision", createdAtEpochMillis = 0L),
    )

    private fun paragraph(id: String, text: String) = DocumentElement(
        id = id,
        type = ElementType.PARAGRAPH,
        text = TextPayload(plainText = text),
    )

    @Test
    fun `exports semantic html with escaped text table image and metadata`() = runBlocking {
        val heading = DocumentElement(
            id = "heading",
            type = ElementType.HEADING,
            extensions = buildJsonObject { put("headingLevel", JsonPrimitive(2)) },
            text = TextPayload(
                role = TextRole.HEADING,
                plainText = "Intro & <Safe>",
                runs = listOf(
                    TextRun(
                        text = "Intro & <Safe>",
                        style = InlineStyle(bold = true, italic = true),
                        hyperlink = Hyperlink("https://example.com/?a=1&b=2", kind = HyperlinkKind.URL),
                    ),
                ),
            ),
        )
        val styled = DocumentElement(
            id = "styled",
            type = ElementType.PARAGRAPH,
            style = com.universaldocumentstudio.app.domain.ir.ElementStyle(
                inline = InlineStyle(fontFamily = "Fancy", alignment = com.universaldocumentstudio.app.domain.ir.TextAlignment.CENTER),
            ),
            text = TextPayload(
                plainText = "Line1\nLine2",
                listInfo = ListInfo(ordered = true, level = 1),
            ),
        )
        val quote = DocumentElement(
            id = "quote",
            type = ElementType.PARAGRAPH,
            text = TextPayload(role = TextRole.QUOTE, plainText = "Quoted"),
        )
        val code = DocumentElement(
            id = "code",
            type = ElementType.PARAGRAPH,
            text = TextPayload(role = TextRole.CODE, plainText = "a < b\n&&"),
        )
        val list = DocumentElement(
            id = "list",
            type = ElementType.LIST,
            list = ListPayload(
                ordered = false,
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
                caption = "Cap & <x>",
                headerRowCount = 1,
                rows = listOf(
                    TableRow(
                        isHeader = true,
                        cells = listOf(
                            TableCell(id = "h1", text = TextPayload(plainText = "A & B")),
                            TableCell(id = "h2", text = TextPayload(plainText = "<C>")),
                        ),
                    ),
                    TableRow(
                        cells = listOf(
                            TableCell(id = "b1", rowSpan = 2, text = TextPayload(plainText = "D")),
                            TableCell(id = "b2", columnSpan = 2, text = TextPayload(plainText = "E")),
                        ),
                    ),
                ),
            ),
        )
        val figure = DocumentElement(
            id = "figure",
            type = ElementType.FIGURE,
            layoutMode = LayoutMode.FIXED,
            bounds = Bounds(0.0, 0.0, 10.0, 10.0, LengthUnit.POINT),
            figure = FigurePayload(
                assetId = "asset",
                altText = "red \"img\"",
                caption = "Fig <1>",
                rotationDegrees = 45.0,
            ),
        )
        val document = document(
            listOf(heading, styled, quote, code, list, table, figure),
            assets = listOf(DocumentAsset(id = "asset", kind = AssetKind.EMBEDDED_IMAGE, storageRef = "images/asset")),
            metadata = DocumentMetadata(author = "A \"B\" <x>", subject = "Subject & more", keywords = listOf("one", "two")),
            locale = "en-US",
        )
        val result = HtmlExportEngine(workDispatcher = Dispatchers.Unconfined).export(
            HtmlExportRequest(
                document,
                images = mapOf("asset" to ExportedImage(2, 2, IntArray(4) { 0xFFFF0000.toInt() })),
            ),
        )

        assertTrue(result is HtmlExportResult.Success)
        val success = result as HtmlExportResult.Success
        assertEquals(ExportFormat.HTML, success.report.format)
        assertTrue(success.report.outputValidated)
        assertEquals(7, success.report.exportedElementCount)
        assertEquals(1, success.report.exportedElementCounts[ElementType.HEADING])
        assertEquals(1, success.report.exportedElementCounts[ElementType.TABLE])
        assertEquals(emptyList<String>(), HtmlOutputValidator.validate(success.htmlBytes))

        val html = String(success.htmlBytes, Charsets.UTF_8)
        assertTrue(html.startsWith("<!DOCTYPE html>"))
        assertTrue(html.contains("<html lang=\"en-US\">"))
        assertTrue(html.contains("<meta name=\"author\" content=\"A &quot;B&quot; &lt;x&gt;\">"))
        assertTrue(html.contains("<title>Sample &amp; &lt;Title&gt;</title>"))
        assertTrue(html.contains("<h2><a href=\"https://example.com/?a=1&amp;b=2\"><em><strong>Intro &amp; &lt;Safe&gt;</strong></em></a></h2>"))
        assertTrue(html.contains("<ol><li>Line1<br>Line2</li></ol>"))
        assertTrue(html.contains("<blockquote><p>Quoted</p></blockquote>"))
        assertTrue(html.contains("<pre><code>a &lt; b\n&amp;&amp;</code></pre>"))
        assertTrue(html.contains("<ul><li>One<ul><li>Child</li></ul></li><li>Two</li></ul>"))
        assertTrue(html.contains("<caption>Cap &amp; &lt;x&gt;</caption>"))
        assertTrue(html.contains("<thead><tr><th>A &amp; B</th><th>&lt;C&gt;</th></tr></thead>"))
        assertTrue(html.contains("<td rowspan=\"2\">D</td><td colspan=\"2\">E</td>"))
        assertTrue(html.contains("<figure><img src=\"data:image/png;base64,"))
        assertTrue(html.contains("alt=\"red &quot;img&quot;\" title=") || html.contains("alt=\"red &quot;img&quot;\">"))
        assertTrue(html.contains("<figcaption>Fig &lt;1&gt;</figcaption></figure>"))
        assertTrue(success.report.notices.any { it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION && it.elementId == "styled" })
        assertTrue(success.report.notices.any { it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION && it.elementId == "figure" })
        assertTrue(success.report.notices.any { it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION && it.detail == "fixed layout and bounds flattened to flow" })
    }

    @Test
    fun `rejects unsafe hyperlinks and reports unsupported elements`() = runBlocking {
        val links = DocumentElement(
            id = "links",
            type = ElementType.PARAGRAPH,
            text = TextPayload(
                plainText = "links",
                runs = listOf(
                    TextRun("bad", hyperlink = Hyperlink("javascript:alert(1)", kind = HyperlinkKind.URL)),
                    TextRun("mail", hyperlink = Hyperlink("a@example.com", kind = HyperlinkKind.EMAIL)),
                    TextRun("frag", hyperlink = Hyperlink("#section-1", kind = HyperlinkKind.INTERNAL)),
                    TextRun("file", hyperlink = Hyperlink("file:///secret", kind = HyperlinkKind.FILE)),
                ),
            ),
        )
        val unsupported = listOf(
            DocumentElement(id = "shape", type = ElementType.SHAPE, shape = ShapePayload()),
            DocumentElement(id = "connector", type = ElementType.CONNECTOR, connector = ConnectorPayload()),
            DocumentElement(id = "group", type = ElementType.GROUP, group = GroupPayload()),
            DocumentElement(id = "chart", type = ElementType.CHART, chart = ChartPayload(kind = ChartKind.BAR)),
            DocumentElement(id = "equation", type = ElementType.EQUATION, equation = EquationPayload()),
            DocumentElement(id = "note", type = ElementType.NOTE, annotation = AnnotationPayload(kind = AnnotationKind.NOTE, text = "note")),
            DocumentElement(id = "unknown", type = ElementType.UNKNOWN),
        )
        val result = HtmlExportEngine(workDispatcher = Dispatchers.Unconfined).export(
            HtmlExportRequest(document(listOf(links) + unsupported)),
        )
        assertTrue(result is HtmlExportResult.Success)
        val success = result as HtmlExportResult.Success
        val html = String(success.htmlBytes, Charsets.UTF_8)
        assertFalse(html.contains("javascript:"))
        assertFalse(html.contains("file:///secret"))
        assertTrue(html.contains("<a href=\"mailto:a@example.com\">mail</a>"))
        assertTrue(html.contains("<a href=\"#section-1\">frag</a>"))
        val hyperlinkNotices = success.report.notices.count { it.kind == ExportNoticeKind.UNSUPPORTED_HYPERLINK }
        assertEquals(2, hyperlinkNotices)
        assertEquals(3, success.report.notices.count { it.kind == ExportNoticeKind.UNSUPPORTED_SHAPE })
        assertEquals(1, success.report.notices.count { it.kind == ExportNoticeKind.UNSUPPORTED_CHART })
        assertEquals(1, success.report.notices.count { it.kind == ExportNoticeKind.UNSUPPORTED_ANNOTATION })
        assertEquals(2, success.report.notices.count { it.kind == ExportNoticeKind.UNSUPPORTED_ELEMENT })
        assertEquals(1, success.report.exportedElementCount)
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
        val result = HtmlExportEngine(
            workDispatcher = Dispatchers.Unconfined,
            limits = HtmlExportLimits(maxImagePixels = 3, maxImages = 1),
        ).export(
            HtmlExportRequest(
                document(elements, assets = assets),
                images = mapOf(
                    "large" to ExportedImage(2, 2, IntArray(4)),
                    "first" to ExportedImage(1, 1, IntArray(1)),
                    "second" to ExportedImage(1, 1, IntArray(1) { 0xFF00FF00.toInt() }),
                ),
            ),
        )
        assertTrue(result is HtmlExportResult.Success)
        val success = result as HtmlExportResult.Success
        assertEquals(1, success.report.notices.count { it.kind == ExportNoticeKind.MISSING_ASSET })
        assertEquals(2, success.report.notices.count { it.kind == ExportNoticeKind.ASSET_LIMIT_EXCEEDED })
        val html = String(success.htmlBytes, Charsets.UTF_8)
        assertEquals(1, Regex("<img ").findAll(html).count())
    }

    @Test
    fun `empty invalid and limit cases fail closed`() = runBlocking {
        val engine = HtmlExportEngine(workDispatcher = Dispatchers.Unconfined)
        val empty = engine.export(HtmlExportRequest(document(emptyList())))
        assertTrue(empty is HtmlExportResult.Failure)
        assertEquals(ExportFailureReason.EMPTY_DOCUMENT, (empty as HtmlExportResult.Failure).reason)

        val invalid = engine.export(HtmlExportRequest(document(listOf(paragraph("dup", "A"), paragraph("dup", "B")))))
        assertTrue(invalid is HtmlExportResult.Failure)
        assertEquals(ExportFailureReason.INVALID_DOCUMENT, (invalid as HtmlExportResult.Failure).reason)

        val elementLimited = HtmlExportEngine(
            workDispatcher = Dispatchers.Unconfined,
            limits = HtmlExportLimits(maxElements = 1),
        ).export(HtmlExportRequest(document(listOf(paragraph("a", "A"), paragraph("b", "B")))))
        assertTrue(elementLimited is HtmlExportResult.Failure)
        assertEquals(ExportFailureReason.ELEMENT_LIMIT_EXCEEDED, (elementLimited as HtmlExportResult.Failure).reason)

        val tableRows = DocumentElement(
            id = "table",
            type = ElementType.TABLE,
            table = TablePayload(rows = List(2) { TableRow(cells = listOf(TableCell(id = "c$it"))) }),
        )
        val rowLimited = HtmlExportEngine(
            workDispatcher = Dispatchers.Unconfined,
            limits = HtmlExportLimits(maxTableRows = 1),
        ).export(HtmlExportRequest(document(listOf(tableRows))))
        assertTrue(rowLimited is HtmlExportResult.Failure)
        assertEquals(ExportFailureReason.ELEMENT_LIMIT_EXCEEDED, (rowLimited as HtmlExportResult.Failure).reason)

        val cellLimited = HtmlExportEngine(
            workDispatcher = Dispatchers.Unconfined,
            limits = HtmlExportLimits(maxTableCells = 1),
        ).export(HtmlExportRequest(document(listOf(tableRows))))
        assertTrue(cellLimited is HtmlExportResult.Failure)
        assertEquals(ExportFailureReason.ELEMENT_LIMIT_EXCEEDED, (cellLimited as HtmlExportResult.Failure).reason)
    }

    @Test
    fun `output size and validator failures are handled`() = runBlocking {
        val engine = HtmlExportEngine(
            workDispatcher = Dispatchers.Unconfined,
            limits = HtmlExportLimits(maxOutputBytes = 1),
        )
        val tooLarge = engine.export(HtmlExportRequest(document(listOf(paragraph("p", "A")))))
        assertTrue(tooLarge is HtmlExportResult.Failure)
        assertEquals(ExportFailureReason.OUTPUT_TOO_LARGE, (tooLarge as HtmlExportResult.Failure).reason)

        assertTrue(HtmlOutputValidator.validate(ByteArray(0)).isNotEmpty())
        assertTrue(HtmlOutputValidator.validate("not html".toByteArray()).isNotEmpty())
        assertTrue(HtmlOutputValidator.validate(byteArrayOf(0xFF.toByte())).isNotEmpty())
        val valid = "<!DOCTYPE html>\n<html><head></head><body></body></html>"
        assertTrue(HtmlOutputValidator.validate(valid.toByteArray()).isEmpty())
        assertTrue(HtmlOutputValidator.validate(valid.toByteArray(), maxBytes = 4).isNotEmpty())
        val nul = valid.replace("<body>", "<body>\u0000")
        assertTrue(HtmlOutputValidator.validate(nul.toByteArray()).isNotEmpty())
        val unclosed = "<!DOCTYPE html><html><head></head><body></body>"
        assertTrue(HtmlOutputValidator.validate(unclosed.toByteArray()).isNotEmpty())
    }

    @Test
    fun `renders header footer footnote and list info approximations`() = runBlocking {
        val elements = listOf(
            DocumentElement(id = "header", type = ElementType.HEADER, text = TextPayload(plainText = "Head")),
            DocumentElement(id = "footer", type = ElementType.FOOTER, text = TextPayload(plainText = "Foot")),
            DocumentElement(id = "footnote", type = ElementType.FOOTNOTE, text = TextPayload(plainText = "Note")),
            DocumentElement(
                id = "listinfo",
                type = ElementType.PARAGRAPH,
                text = TextPayload(plainText = "Item", listInfo = ListInfo(ordered = false, level = 2)),
            ),
        )
        val result = HtmlExportEngine(workDispatcher = Dispatchers.Unconfined).export(HtmlExportRequest(document(elements)))
        assertTrue(result is HtmlExportResult.Success)
        val success = result as HtmlExportResult.Success
        val html = String(success.htmlBytes, Charsets.UTF_8)
        assertTrue(html.contains("<header><p>Head</p></header>"))
        assertTrue(html.contains("<footer><p>Foot</p></footer>"))
        assertTrue(html.contains("<aside class=\"footnote\"><p>Note</p></aside>"))
        assertTrue(html.contains("<ul><li>Item</li></ul>"))
        assertTrue(success.report.notices.any { it.elementId == "listinfo" && it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION })
    }

    @Test
    fun `cancellation propagates`() = runBlocking {
        val job = Job()
        val scope = CoroutineScope(Dispatchers.Unconfined + job)
        job.cancel(CancellationException("stop"))
        val engine = HtmlExportEngine(workDispatcher = Dispatchers.Unconfined)
        var cancelled = false
        try {
            scope.async {
                engine.export(HtmlExportRequest(document(listOf(paragraph("p", "A")))))
            }.await()
        } catch (cancel: CancellationException) {
            cancelled = true
        } finally {
            job.cancel()
        }
        assertTrue(cancelled)
    }
}
