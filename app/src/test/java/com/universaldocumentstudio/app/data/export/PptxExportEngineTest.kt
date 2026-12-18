package com.universaldocumentstudio.app.data.export

import com.universaldocumentstudio.app.data.pptx.NativePptxImportEngine
import com.universaldocumentstudio.app.domain.export.ExportFailureReason
import com.universaldocumentstudio.app.domain.export.ExportFormat
import com.universaldocumentstudio.app.domain.export.ExportNoticeKind
import com.universaldocumentstudio.app.domain.export.ExportedImage
import com.universaldocumentstudio.app.domain.export.PptxExportLimits
import com.universaldocumentstudio.app.domain.export.PptxExportRequest
import com.universaldocumentstudio.app.domain.export.PptxExportResult
import com.universaldocumentstudio.app.domain.ir.AnnotationKind
import com.universaldocumentstudio.app.domain.ir.AnnotationPayload
import com.universaldocumentstudio.app.domain.ir.AssetKind
import com.universaldocumentstudio.app.domain.ir.Bounds
import com.universaldocumentstudio.app.domain.ir.ChartKind
import com.universaldocumentstudio.app.domain.ir.ChartPayload
import com.universaldocumentstudio.app.domain.ir.ChartSeries
import com.universaldocumentstudio.app.domain.ir.ConnectorKind
import com.universaldocumentstudio.app.domain.ir.ConnectorPayload
import com.universaldocumentstudio.app.domain.ir.DocumentAsset
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.DocumentSettings
import com.universaldocumentstudio.app.domain.ir.ElementStyle
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.EquationPayload
import com.universaldocumentstudio.app.domain.ir.FigurePayload
import com.universaldocumentstudio.app.domain.ir.GroupPayload
import com.universaldocumentstudio.app.domain.ir.Hyperlink
import com.universaldocumentstudio.app.domain.ir.ImageFit
import com.universaldocumentstudio.app.domain.ir.ImagePayload
import com.universaldocumentstudio.app.domain.ir.InlineStyle
import com.universaldocumentstudio.app.domain.ir.LayoutMode
import com.universaldocumentstudio.app.domain.ir.LengthUnit
import com.universaldocumentstudio.app.domain.ir.ListItem
import com.universaldocumentstudio.app.domain.ir.ListPayload
import com.universaldocumentstudio.app.domain.ir.Page
import com.universaldocumentstudio.app.domain.ir.PageSize
import com.universaldocumentstudio.app.domain.ir.RevisionInfo
import com.universaldocumentstudio.app.domain.ir.Section
import com.universaldocumentstudio.app.domain.ir.ShapeKind
import com.universaldocumentstudio.app.domain.ir.ShapePayload
import com.universaldocumentstudio.app.domain.ir.SourceInfo
import com.universaldocumentstudio.app.domain.ir.SourceType
import com.universaldocumentstudio.app.domain.ir.TableCell
import com.universaldocumentstudio.app.domain.ir.TablePayload
import com.universaldocumentstudio.app.domain.ir.TableRow
import com.universaldocumentstudio.app.domain.ir.TextAlignment
import com.universaldocumentstudio.app.domain.ir.TextPayload
import com.universaldocumentstudio.app.domain.ir.TextRun
import com.universaldocumentstudio.app.domain.pptx.PptxImportOutcome
import com.universaldocumentstudio.app.domain.pptx.PptxImportRequest
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PptxExportEngineTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun fixedDocument(
        pages: List<Page>,
        assets: List<DocumentAsset> = emptyList(),
        sections: List<Section> = emptyList(),
        settings: DocumentSettings = DocumentSettings(
            defaultLayoutMode = LayoutMode.FIXED,
            pageSize = PageSize(960.0, 540.0),
        ),
    ): DocumentIr = DocumentIr(
        documentId = "doc",
        title = "Deck & <Slides>",
        sourceInfo = SourceInfo(sourceType = SourceType.PPTX, displayName = "deck.pptx"),
        documentSettings = settings,
        sections = sections,
        pages = pages,
        assets = assets,
        revisionInfo = RevisionInfo(revisionId = "rev", createdAtEpochMillis = 0L),
    )

    private fun flowDocument(elements: List<DocumentElement>): DocumentIr = DocumentIr(
        documentId = "doc",
        title = "Flow",
        sourceInfo = SourceInfo(sourceType = SourceType.TEXT, displayName = "flow.txt"),
        sections = listOf(Section(id = "section", elements = elements)),
        revisionInfo = RevisionInfo(revisionId = "rev", createdAtEpochMillis = 0L),
    )

    private fun page(
        index: Int,
        elements: List<DocumentElement>,
        size: PageSize = PageSize(960.0, 540.0),
        background: Long? = null,
    ): Page = Page(
        id = "page-$index",
        index = index,
        size = size,
        elements = elements,
        backgroundColorArgb = background,
    )

    private fun paragraph(
        id: String,
        text: String,
        bounds: Bounds? = null,
        style: InlineStyle? = null,
    ): DocumentElement = DocumentElement(
        id = id,
        type = ElementType.PARAGRAPH,
        bounds = bounds,
        style = style?.let { ElementStyle(inline = it) },
        text = TextPayload(plainText = text, runs = listOf(TextRun(text))),
    )

    private fun asset(id: String): DocumentAsset = DocumentAsset(
        id = id,
        kind = AssetKind.EMBEDDED_IMAGE,
        storageRef = "images/$id",
    )

    @Test
    fun `exports valid pptx package with slides text shapes table images and charts`() = runBlocking {
        val heading = DocumentElement(
            id = "heading",
            type = ElementType.HEADING,
            bounds = Bounds(40.0, 30.0, 880.0, 50.0),
            style = ElementStyle(
                inline = InlineStyle(fontFamily = "Inter", alignment = TextAlignment.START),
            ),
            text = TextPayload(plainText = "Quarterly Summary"),
        )
        val paragraph = DocumentElement(
            id = "paragraph",
            type = ElementType.PARAGRAPH,
            bounds = Bounds(40.0, 90.0, 880.0, 60.0),
            text = TextPayload(
                plainText = "Hello & <World>",
                runs = listOf(
                    TextRun(
                        text = "Hello & <World>",
                        style = InlineStyle(bold = true, italic = true),
                        hyperlink = Hyperlink("https://example.com/path?q=1&x=2"),
                    ),
                    TextRun(text = " မြန်မာ"),
                    TextRun(text = "line1\nline2"),
                ),
            ),
        )
        val shape = DocumentElement(
            id = "shape",
            type = ElementType.SHAPE,
            bounds = Bounds(40.0, 160.0, 200.0, 80.0),
            shape = ShapePayload(
                kind = ShapeKind.RECTANGLE,
                fillColorArgb = 0xFFFF0000L,
                strokeColorArgb = 0xFF000000L,
                strokeWidthPt = 2.0,
                rotationDegrees = 45.0,
            ),
        )
        val imageElement = DocumentElement(
            id = "image",
            type = ElementType.IMAGE,
            bounds = Bounds(300.0, 160.0, 160.0, 90.0),
            image = ImagePayload(assetId = "asset", altText = "red \"box\""),
        )
        val table = DocumentElement(
            id = "table",
            type = ElementType.TABLE,
            bounds = Bounds(40.0, 270.0, 400.0, 88.0),
            table = TablePayload(
                headerRowCount = 1,
                caption = "Table caption",
                rows = listOf(
                    TableRow(
                        isHeader = true,
                        cells = listOf(
                            TableCell(id = "h1", text = TextPayload(plainText = "A & B")),
                            TableCell(
                                id = "h2",
                                columnSpan = 2,
                                text = TextPayload(plainText = "<C>"),
                            ),
                        ),
                    ),
                    TableRow(
                        cells = listOf(
                            TableCell(id = "r1", text = TextPayload(plainText = "wide")),
                        ),
                    ),
                ),
            ),
        )
        val chart = DocumentElement(
            id = "chart",
            type = ElementType.CHART,
            bounds = Bounds(480.0, 270.0, 400.0, 220.0),
            chart = ChartPayload(
                kind = ChartKind.BAR,
                title = "Sales <2026>",
                categories = listOf("Q1", "Q2"),
                series = listOf(ChartSeries(name = "Revenue", values = listOf(10.0, 20.5))),
            ),
        )
        val document = fixedDocument(
            pages = listOf(
                page(
                    index = 0,
                    elements = listOf(heading, paragraph, shape, imageElement, table, chart),
                    background = 0xFF102030L,
                ),
            ),
            assets = listOf(asset("asset")),
        )
        val result = PptxExportEngine(workDispatcher = Dispatchers.Unconfined).export(
            PptxExportRequest(
                document,
                images = mapOf(
                    "asset" to ExportedImage(2, 2, IntArray(4) { 0xFFFF0000.toInt() }),
                ),
            ),
        )

        assertTrue("Expected success but was $result", result is PptxExportResult.Success)
        val success = result as PptxExportResult.Success
        val report = success.report
        assertEquals(ExportFormat.PPTX, report.format)
        assertEquals(1, report.pageCount)
        assertEquals(6, report.exportedElementCount)
        assertEquals(1, report.exportedElementCounts[ElementType.HEADING])
        assertEquals(1, report.exportedElementCounts[ElementType.PARAGRAPH])
        assertEquals(1, report.exportedElementCounts[ElementType.SHAPE])
        assertEquals(1, report.exportedElementCounts[ElementType.IMAGE])
        assertEquals(1, report.exportedElementCounts[ElementType.TABLE])
        assertEquals(1, report.exportedElementCounts[ElementType.CHART])
        assertTrue(report.outputValidated)
        assertEquals(success.pptxBytes.size, report.outputByteCount)
        assertTrue(report.notices.any { it.kind == ExportNoticeKind.FONT_SUBSTITUTED })
        assertTrue(report.notices.any { it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION })

        val entries = zipEntries(success.pptxBytes)
        listOf(
            "[Content_Types].xml",
            "_rels/.rels",
            "docProps/core.xml",
            "docProps/app.xml",
            "ppt/presentation.xml",
            "ppt/_rels/presentation.xml.rels",
            "ppt/slides/slide1.xml",
            "ppt/slides/_rels/slide1.xml.rels",
            "ppt/charts/chart1.xml",
            "ppt/media/image1.png",
            "ppt/theme/theme1.xml",
        ).forEach { part ->
            assertTrue("Missing part $part", entries.containsKey(part))
        }
        val presentationXml = String(entries.getValue("ppt/presentation.xml"), Charsets.UTF_8)
        assertTrue(presentationXml.contains("cx=\"12192000\""))
        assertTrue(presentationXml.contains("cy=\"6858000\""))
        assertTrue(presentationXml.contains("r:id=\"rId5\""))
        val slideXml = String(entries.getValue("ppt/slides/slide1.xml"), Charsets.UTF_8)
        assertTrue(slideXml.contains("Quarterly Summary"))
        assertTrue(slideXml.contains("Hello &amp; &lt;World&gt;"))
        assertTrue(slideXml.contains("မြန်မာ"))
        assertTrue(slideXml.contains("<a:br/>"))
        assertTrue(slideXml.contains("a:hlinkClick"))
        assertTrue(slideXml.contains("prstGeom prst=\"rect\""))
        assertTrue(slideXml.contains("rot=\"2700000\""))
        assertTrue(slideXml.contains("<a:tr"))
        assertTrue(slideXml.contains("Table caption"))
        assertTrue(slideXml.contains("A &amp; B"))
        assertTrue(slideXml.contains("srgbClr val=\"102030\""))
        val slideRels = String(
            entries.getValue("ppt/slides/_rels/slide1.xml.rels"),
            Charsets.UTF_8,
        )
        assertTrue(slideRels.contains("TargetMode=\"External\""))
        assertTrue(slideRels.contains("https://example.com/path?q=1&amp;x=2"))
        assertTrue(slideRels.contains("../media/image1.png"))
        assertTrue(slideRels.contains("../charts/chart1.xml"))
        val chartXml = String(entries.getValue("ppt/charts/chart1.xml"), Charsets.UTF_8)
        assertTrue(chartXml.contains("<c:barChart>"))
        assertTrue(chartXml.contains("<c:catAx>"))
        assertTrue(chartXml.contains("<c:v>Revenue</c:v>"))
        assertTrue(chartXml.contains("<c:v>10</c:v>"))
        assertTrue(chartXml.contains("<c:v>20.5</c:v>"))
        assertTrue(chartXml.contains("Sales &lt;2026&gt;"))
        val png = entries.getValue("ppt/media/image1.png")
        assertPngSignature(png)
        assertEquals(emptyList<String>(), PptxOutputValidator.validate(success.pptxBytes))
        assertTrue(
            report.notices.any {
                it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION &&
                    it.detail?.contains("table cell spans") == true
            },
        )
        assertTrue(
            report.notices.any {
                it.kind == ExportNoticeKind.FONT_SUBSTITUTED &&
                    it.detail?.contains("Inter") == true
            },
        )
    }

    @Test
    fun `paginates flow content into multiple slides with estimated layout notice`() = runBlocking {
        val longText = "lorem ipsum ".repeat(90)
        val elements = (1..6).map { index -> paragraph("p$index", longText) }
        val result = PptxExportEngine(workDispatcher = Dispatchers.Unconfined).export(
            PptxExportRequest(flowDocument(elements)),
        )

        assertTrue(result is PptxExportResult.Success)
        val success = result as PptxExportResult.Success
        assertTrue(success.report.pageCount > 1)
        assertEquals(6, success.report.exportedElementCount)
        assertTrue(
            success.report.notices.any {
                it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION &&
                    it.detail?.contains("flow content paginated") == true
            },
        )
        val entries = zipEntries(success.pptxBytes)
        val slideCount = entries.keys.count {
            it.startsWith("ppt/slides/slide") && it.endsWith(".xml") && !it.contains("_rels")
        }
        assertEquals(success.report.pageCount, slideCount)
        assertEquals(emptyList<String>(), PptxOutputValidator.validate(success.pptxBytes))
    }

    @Test
    fun `hybrid document exports fixed slides before flow content`() = runBlocking {
        val fixed = paragraph("fixed", "Fixed slide", Bounds(40.0, 40.0, 400.0, 40.0))
        val flow = paragraph("flow", "Flow content")
        val document = fixedDocument(
            pages = listOf(page(0, listOf(fixed))),
            sections = listOf(Section(id = "flow-section", order = 1, elements = listOf(flow))),
        )
        val result = PptxExportEngine(workDispatcher = Dispatchers.Unconfined).export(
            PptxExportRequest(document),
        )

        assertTrue(result is PptxExportResult.Success)
        val success = result as PptxExportResult.Success
        assertEquals(2, success.report.pageCount)
        assertTrue(
            success.report.notices.any {
                it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION &&
                    it.detail?.contains("hybrid document") == true
            },
        )
        val entries = zipEntries(success.pptxBytes)
        val slide1 = String(entries.getValue("ppt/slides/slide1.xml"), Charsets.UTF_8)
        val slide2 = String(entries.getValue("ppt/slides/slide2.xml"), Charsets.UTF_8)
        assertTrue(slide1.contains("Fixed slide"))
        assertTrue(slide2.contains("Flow content"))
        assertEquals(emptyList<String>(), PptxOutputValidator.validate(success.pptxBytes))
    }

    @Test
    fun `exports supported chart kinds and reports unsupported charts`() = runBlocking {
        val kinds = listOf(
            ChartKind.BAR,
            ChartKind.LINE,
            ChartKind.PIE,
            ChartKind.AREA,
            ChartKind.SCATTER,
            ChartKind.OTHER,
            ChartKind.UNKNOWN,
        )
        val elements = kinds.mapIndexed { index, kind ->
            DocumentElement(
                id = "chart-$index",
                type = ElementType.CHART,
                bounds = Bounds(20.0, 20.0 + index * 30.0, 300.0, 120.0),
                chart = ChartPayload(
                    kind = kind,
                    categories = listOf("A", "B"),
                    series = listOf(ChartSeries(name = "S$index", values = listOf(1.0, null, 3.0))),
                ),
            )
        }
        val result = PptxExportEngine(workDispatcher = Dispatchers.Unconfined).export(
            PptxExportRequest(fixedDocument(listOf(page(0, elements)))),
        )

        assertTrue(result is PptxExportResult.Success)
        val success = result as PptxExportResult.Success
        assertEquals(4, success.report.exportedElementCounts[ElementType.CHART])
        val unsupportedCharts = success.report.notices.filter {
            it.kind == ExportNoticeKind.UNSUPPORTED_CHART
        }
        assertEquals(3, unsupportedCharts.size)
        assertEquals(
            setOf("SCATTER", "OTHER", "UNKNOWN"),
            unsupportedCharts.mapNotNull { it.detail }.toSet(),
        )
        val entries = zipEntries(success.pptxBytes)
        val chartParts = entries.filterKeys { it.startsWith("ppt/charts/chart") && it.endsWith(".xml") }
        assertEquals(4, chartParts.size)
        val chartXml = chartParts.values.joinToString("\n") { String(it, Charsets.UTF_8) }
        assertTrue(chartXml.contains("<c:barChart>"))
        assertTrue(chartXml.contains("<c:lineChart>"))
        assertTrue(chartXml.contains("<c:pieChart>"))
        assertTrue(chartXml.contains("<c:areaChart>"))
        val pieChart = chartParts.entries.first {
            String(it.value, Charsets.UTF_8).contains("<c:pieChart>")
        }.value
        assertFalse(String(pieChart, Charsets.UTF_8).contains("<c:catAx>"))
        assertEquals(emptyList<String>(), PptxOutputValidator.validate(success.pptxBytes))
    }

    @Test
    fun `reports missing oversized and count limited images`() = runBlocking {
        val elements = listOf(
            DocumentElement(
                id = "missing",
                type = ElementType.IMAGE,
                bounds = Bounds(20.0, 20.0, 100.0, 100.0),
                image = ImagePayload(assetId = "absent"),
            ),
            DocumentElement(
                id = "oversized",
                type = ElementType.IMAGE,
                bounds = Bounds(140.0, 20.0, 100.0, 100.0),
                image = ImagePayload(assetId = "large"),
            ),
            DocumentElement(
                id = "ok1",
                type = ElementType.IMAGE,
                bounds = Bounds(260.0, 20.0, 100.0, 100.0),
                image = ImagePayload(assetId = "ok1"),
            ),
            DocumentElement(
                id = "ok2",
                type = ElementType.FIGURE,
                bounds = Bounds(380.0, 20.0, 100.0, 100.0),
                figure = FigurePayload(assetId = "ok2"),
            ),
        )
        val document = fixedDocument(
            pages = listOf(page(0, elements)),
            assets = listOf(asset("absent"), asset("large"), asset("ok1"), asset("ok2")),
        )
        val result = PptxExportEngine(
            workDispatcher = Dispatchers.Unconfined,
            limits = PptxExportLimits(maxImagePixels = 4, maxImages = 1),
        ).export(
            PptxExportRequest(
                document,
                images = mapOf(
                    "large" to ExportedImage(2, 3, IntArray(6)),
                    "ok1" to ExportedImage(1, 1, IntArray(1) { 0xFFFF0000.toInt() }),
                    "ok2" to ExportedImage(1, 1, IntArray(1) { 0xFF00FF00.toInt() }),
                ),
            ),
        )

        assertTrue(result is PptxExportResult.Success)
        val success = result as PptxExportResult.Success
        assertTrue(success.report.notices.any { it.kind == ExportNoticeKind.MISSING_ASSET })
        val limitDetails = success.report.notices
            .filter { it.kind == ExportNoticeKind.ASSET_LIMIT_EXCEEDED }
            .mapNotNull { it.detail }
            .toSet()
        assertEquals(setOf("image pixel limit", "image count limit"), limitDetails)
        assertEquals(1, success.report.exportedElementCounts[ElementType.IMAGE])
        assertEquals(null, success.report.exportedElementCounts[ElementType.FIGURE])
        val entries = zipEntries(success.pptxBytes)
        assertEquals(1, entries.keys.count { it.startsWith("ppt/media/") })
        assertTrue(entries.containsKey("ppt/media/image1.png"))
        assertEquals(emptyList<String>(), PptxOutputValidator.validate(success.pptxBytes))
    }

    @Test
    fun `reports unsupported elements shapes annotations and approximations`() = runBlocking {
        val elements = listOf(
            DocumentElement(
                id = "connector",
                type = ElementType.CONNECTOR,
                bounds = Bounds(20.0, 20.0, 100.0, 20.0),
                connector = ConnectorPayload(kind = ConnectorKind.STRAIGHT),
            ),
            DocumentElement(
                id = "path-shape",
                type = ElementType.SHAPE,
                bounds = Bounds(20.0, 50.0, 100.0, 50.0),
                shape = ShapePayload(kind = ShapeKind.PATH),
            ),
            DocumentElement(
                id = "text-box",
                type = ElementType.SHAPE,
                bounds = Bounds(20.0, 110.0, 200.0, 50.0),
                shape = ShapePayload(kind = ShapeKind.TEXT_BOX),
                text = TextPayload(plainText = "Box label"),
            ),
            DocumentElement(
                id = "z-shape",
                type = ElementType.SHAPE,
                bounds = Bounds(240.0, 110.0, 100.0, 50.0),
                shape = ShapePayload(
                    kind = ShapeKind.ELLIPSE,
                    zIndex = 3,
                    fillColorArgb = 0xFF00FF00L,
                ),
            ),
            DocumentElement(
                id = "group",
                type = ElementType.GROUP,
                bounds = Bounds(20.0, 170.0, 200.0, 100.0),
                group = GroupPayload(childElementIds = listOf("z-shape")),
            ),
            DocumentElement(
                id = "equation",
                type = ElementType.EQUATION,
                equation = EquationPayload(latex = "x^2"),
            ),
            DocumentElement(
                id = "comment",
                type = ElementType.COMMENT,
                annotation = AnnotationPayload(kind = AnnotationKind.COMMENT, text = "c"),
            ),
            DocumentElement(
                id = "highlight",
                type = ElementType.HIGHLIGHT,
                annotation = AnnotationPayload(kind = AnnotationKind.HIGHLIGHT),
            ),
            DocumentElement(
                id = "note",
                type = ElementType.NOTE,
                annotation = AnnotationPayload(kind = AnnotationKind.NOTE, text = "n"),
            ),
            DocumentElement(id = "unknown", type = ElementType.UNKNOWN),
        )
        val result = PptxExportEngine(workDispatcher = Dispatchers.Unconfined).export(
            PptxExportRequest(fixedDocument(listOf(page(0, elements)))),
        )

        assertTrue(result is PptxExportResult.Success)
        val success = result as PptxExportResult.Success
        assertEquals(2, success.report.exportedElementCount)
        assertEquals(2, success.report.exportedElementCounts[ElementType.SHAPE])
        val notices = success.report.notices
        assertTrue(notices.any { it.kind == ExportNoticeKind.UNSUPPORTED_SHAPE && it.detail == "CONNECTOR" })
        assertTrue(notices.any { it.kind == ExportNoticeKind.UNSUPPORTED_SHAPE && it.detail == "PATH" })
        assertTrue(notices.any { it.kind == ExportNoticeKind.UNSUPPORTED_ELEMENT && it.detail == "equation" })
        assertTrue(notices.any { it.kind == ExportNoticeKind.UNSUPPORTED_ELEMENT && it.detail == "unknown" })
        assertEquals(
            setOf("COMMENT", "HIGHLIGHT", "NOTE"),
            notices.filter { it.kind == ExportNoticeKind.UNSUPPORTED_ANNOTATION }
                .mapNotNull { it.detail }.toSet(),
        )
        assertTrue(notices.any { it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION && it.detail?.contains("flattened") == true })
        assertTrue(notices.any { it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION && it.detail?.contains("z-index") == true })
        val slideXml = String(
            zipEntries(success.pptxBytes).getValue("ppt/slides/slide1.xml"),
            Charsets.UTF_8,
        )
        assertTrue(slideXml.contains("Box label"))
        assertTrue(slideXml.contains("00FF00"))
        assertTrue(slideXml.contains("prstGeom prst=\"ellipse\""))
        assertEquals(emptyList<String>(), PptxOutputValidator.validate(success.pptxBytes))
    }

    @Test
    fun `exports escaping Myanmar text lists and reports blank hyperlinks`() = runBlocking {
        val orderedList = DocumentElement(
            id = "ordered-list",
            type = ElementType.LIST,
            bounds = Bounds(40.0, 40.0, 500.0, 120.0),
            list = ListPayload(
                ordered = true,
                items = listOf(
                    ListItem(
                        id = "item-1",
                        runs = listOf(TextRun("First item")),
                        children = listOf(
                            ListItem(id = "item-2", runs = listOf(TextRun("Nested item"))),
                        ),
                    ),
                ),
            ),
        )
        val bulletList = DocumentElement(
            id = "bullet-list",
            type = ElementType.LIST,
            bounds = Bounds(40.0, 180.0, 500.0, 80.0),
            list = ListPayload(
                ordered = false,
                items = listOf(ListItem(id = "bullet-1", runs = listOf(TextRun("Bullet")))),
            ),
        )
        val trickyText = DocumentElement(
            id = "tricky",
            type = ElementType.PARAGRAPH,
            bounds = Bounds(40.0, 280.0, 700.0, 80.0),
            text = TextPayload(
                runs = listOf(
                    TextRun(
                        text = "Bad\u0001 & <char> မြန်မာ",
                        style = InlineStyle(
                            fontFamily = "Noto Sans Myanmar",
                            colorArgb = 0xFF336699L,
                        ),
                    ),
                    TextRun(text = "blank link", hyperlink = Hyperlink("   ")),
                ),
            ),
        )
        val result = PptxExportEngine(workDispatcher = Dispatchers.Unconfined).export(
            PptxExportRequest(fixedDocument(listOf(page(0, listOf(orderedList, bulletList, trickyText))))),
        )

        assertTrue(result is PptxExportResult.Success)
        val success = result as PptxExportResult.Success
        val slideXml = String(
            zipEntries(success.pptxBytes).getValue("ppt/slides/slide1.xml"),
            Charsets.UTF_8,
        )
        assertTrue(slideXml.contains("<a:buAutoNum type=\"arabicPeriod\"/>"))
        assertTrue(slideXml.contains("<a:buChar char=\"•\"/>"))
        assertTrue(slideXml.contains("Nested item"))
        assertTrue(slideXml.contains("Bad\uFFFD &amp; &lt;char&gt; မြန်မာ"))
        assertFalse(slideXml.contains("\u0001"))
        assertTrue(slideXml.contains("srgbClr val=\"336699\""))
        assertTrue(success.report.notices.any { it.kind == ExportNoticeKind.UNSUPPORTED_HYPERLINK })
        assertTrue(
            success.report.notices.any {
                it.kind == ExportNoticeKind.FONT_SUBSTITUTED &&
                    it.detail?.contains("Noto Sans Myanmar") == true
            },
        )
        assertEquals(emptyList<String>(), PptxOutputValidator.validate(success.pptxBytes))
    }

    @Test
    fun `converts pixel and emu page sizes and falls back for unsupported units`() = runBlocking {
        val engine = PptxExportEngine(workDispatcher = Dispatchers.Unconfined)
        val pixelResult = engine.export(
            PptxExportRequest(
                fixedDocument(
                    listOf(
                        page(
                            0,
                            listOf(paragraph("p", "pixel page")),
                            size = PageSize(1280.0, 720.0, LengthUnit.PIXEL),
                        ),
                    ),
                ),
            ),
        )
        assertTrue(pixelResult is PptxExportResult.Success)
        val pixelPresentation = String(
            zipEntries((pixelResult as PptxExportResult.Success).pptxBytes)
                .getValue("ppt/presentation.xml"),
            Charsets.UTF_8,
        )
        assertTrue(pixelPresentation.contains("cx=\"12192000\""))
        assertTrue(pixelPresentation.contains("cy=\"6858000\""))

        val emuResult = engine.export(
            PptxExportRequest(
                fixedDocument(
                    listOf(
                        page(
                            0,
                            listOf(paragraph("p", "emu page")),
                            size = PageSize(12192000.0, 6858000.0, LengthUnit.EMU),
                        ),
                    ),
                ),
            ),
        )
        assertTrue(emuResult is PptxExportResult.Success)
        val emuPresentation = String(
            zipEntries((emuResult as PptxExportResult.Success).pptxBytes)
                .getValue("ppt/presentation.xml"),
            Charsets.UTF_8,
        )
        assertTrue(emuPresentation.contains("cx=\"12192000\""))
        assertTrue(emuPresentation.contains("cy=\"6858000\""))

        val percentResult = engine.export(
            PptxExportRequest(
                fixedDocument(
                    listOf(
                        page(
                            0,
                            listOf(paragraph("p", "percent page")),
                            size = PageSize(100.0, 50.0, LengthUnit.PERCENT),
                        ),
                    ),
                ),
            ),
        )
        assertTrue(percentResult is PptxExportResult.Success)
        val percentSuccess = percentResult as PptxExportResult.Success
        assertTrue(
            percentSuccess.report.notices.any {
                it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION &&
                    it.detail?.contains("PERCENT") == true
            },
        )
    }

    @Test
    fun `empty invalid and limited documents fail`() = runBlocking {
        val engine = PptxExportEngine(workDispatcher = Dispatchers.Unconfined)
        val empty = engine.export(PptxExportRequest(flowDocument(emptyList())))
        assertTrue(empty is PptxExportResult.Failure)
        assertEquals(ExportFailureReason.EMPTY_DOCUMENT, (empty as PptxExportResult.Failure).reason)

        val invalid = flowDocument(
            listOf(paragraph("duplicate", "A"), paragraph("duplicate", "B")),
        )
        val invalidResult = engine.export(PptxExportRequest(invalid))
        assertTrue(invalidResult is PptxExportResult.Failure)
        assertEquals(
            ExportFailureReason.INVALID_DOCUMENT,
            (invalidResult as PptxExportResult.Failure).reason,
        )

        val limited = PptxExportEngine(
            workDispatcher = Dispatchers.Unconfined,
            limits = PptxExportLimits(maxElements = 1),
        ).export(
            PptxExportRequest(flowDocument(listOf(paragraph("p1", "A"), paragraph("p2", "B")))),
        )
        assertTrue(limited is PptxExportResult.Failure)
        assertEquals(
            ExportFailureReason.ELEMENT_LIMIT_EXCEEDED,
            (limited as PptxExportResult.Failure).reason,
        )

        val rowsTable = DocumentElement(
            id = "table",
            type = ElementType.TABLE,
            table = TablePayload(
                rows = List(2) { rowIndex ->
                    TableRow(cells = List(2) { cellIndex -> TableCell(id = "r${rowIndex}c$cellIndex") })
                },
            ),
        )
        val rowLimited = PptxExportEngine(
            workDispatcher = Dispatchers.Unconfined,
            limits = PptxExportLimits(maxTableRows = 1),
        ).export(PptxExportRequest(fixedDocument(listOf(page(0, listOf(rowsTable))))))
        assertTrue(rowLimited is PptxExportResult.Failure)
        assertEquals(
            ExportFailureReason.ELEMENT_LIMIT_EXCEEDED,
            (rowLimited as PptxExportResult.Failure).reason,
        )

        val cellLimited = PptxExportEngine(
            workDispatcher = Dispatchers.Unconfined,
            limits = PptxExportLimits(maxTableCells = 1),
        ).export(PptxExportRequest(fixedDocument(listOf(page(0, listOf(rowsTable))))))
        assertTrue(cellLimited is PptxExportResult.Failure)
        assertEquals(
            ExportFailureReason.ELEMENT_LIMIT_EXCEEDED,
            (cellLimited as PptxExportResult.Failure).reason,
        )

        val slideLimited = PptxExportEngine(
            workDispatcher = Dispatchers.Unconfined,
            limits = PptxExportLimits(maxSlides = 1),
        ).export(
            PptxExportRequest(
                fixedDocument(
                    listOf(
                        page(0, listOf(paragraph("p1", "A"))),
                        page(1, listOf(paragraph("p2", "B"))),
                    ),
                ),
            ),
        )
        assertTrue(slideLimited is PptxExportResult.Failure)
        assertEquals(
            ExportFailureReason.PAGE_LIMIT_EXCEEDED,
            (slideLimited as PptxExportResult.Failure).reason,
        )
    }

    @Test
    fun `page dimension and output size limits fail closed`() = runBlocking {
        val dimensionLimited = PptxExportEngine(
            workDispatcher = Dispatchers.Unconfined,
            limits = PptxExportLimits(maxSlideDimensionPt = 500.0),
        ).export(
            PptxExportRequest(fixedDocument(listOf(page(0, listOf(paragraph("p", "A")))))),
        )
        assertTrue(dimensionLimited is PptxExportResult.Failure)
        assertEquals(
            ExportFailureReason.PAGE_LIMIT_EXCEEDED,
            (dimensionLimited as PptxExportResult.Failure).reason,
        )

        val outputLimited = PptxExportEngine(
            workDispatcher = Dispatchers.Unconfined,
            limits = PptxExportLimits(maxOutputBytes = 1),
        ).export(
            PptxExportRequest(fixedDocument(listOf(page(0, listOf(paragraph("p", "A")))))),
        )
        assertTrue(outputLimited is PptxExportResult.Failure)
        val failure = outputLimited as PptxExportResult.Failure
        assertEquals(ExportFailureReason.OUTPUT_TOO_LARGE, failure.reason)
        val report = failure.report
        assertNotNull(report)
        assertEquals(ExportFormat.PPTX, report?.format)
        assertFalse(report?.outputValidated ?: true)
        assertTrue((report?.outputByteCount ?: 0) > 1)
    }

    @Test
    fun `cancellation propagates`() = runBlocking {
        val job = Job()
        val scope = CoroutineScope(Dispatchers.Unconfined + job)
        job.cancel(CancellationException("stop"))
        val engine = PptxExportEngine(workDispatcher = Dispatchers.Unconfined)
        var cancelled = false
        try {
            scope.async {
                engine.export(
                    PptxExportRequest(fixedDocument(listOf(page(0, listOf(paragraph("p", "A")))))),
                )
            }.await()
        } catch (cancel: CancellationException) {
            cancelled = true
        } finally {
            job.cancel()
        }
        assertTrue(cancelled)
    }

    @Test
    fun `validator rejects missing parts malformed packages and unsafe entries`() = runBlocking {
        assertTrue(PptxOutputValidator.validate(ByteArray(0)).isNotEmpty())
        assertTrue(PptxOutputValidator.validate(byteArrayOf(0x50, 0x4b, 0x03, 0x04)).isNotEmpty())

        val exported = PptxExportEngine(workDispatcher = Dispatchers.Unconfined).export(
            PptxExportRequest(fixedDocument(listOf(page(0, listOf(paragraph("p", "A")))))),
        )
        assertTrue(exported is PptxExportResult.Success)
        val entries = zipEntries((exported as PptxExportResult.Success).pptxBytes)

        val missingPresentation = zipOf(entries - "ppt/presentation.xml")
        assertTrue(
            PptxOutputValidator.validate(missingPresentation).any {
                it.contains("missing ppt/presentation.xml")
            },
        )

        val missingSlide = zipOf(entries - "ppt/slides/slide1.xml")
        val missingSlideIssues = PptxOutputValidator.validate(missingSlide)
        assertTrue(missingSlideIssues.any { it.contains("targets missing part") })
        assertTrue(missingSlideIssues.any { it.contains("slide parts") })

        val malformed = entries.toMutableMap()
        malformed["ppt/presentation.xml"] = "<p:presentation".toByteArray(Charsets.UTF_8)
        assertTrue(
            PptxOutputValidator.validate(zipOf(malformed)).any {
                it.contains("ppt/presentation.xml is not well formed")
            },
        )

        val wrongContentTypes = entries.toMutableMap()
        wrongContentTypes["[Content_Types].xml"] =
            "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"/>"
                .toByteArray(Charsets.UTF_8)
        assertTrue(
            PptxOutputValidator.validate(zipOf(wrongContentTypes)).any {
                it.contains("missing the presentation content type")
            },
        )

        val unsafe = entries + ("../evil.xml" to "<x/>".toByteArray(Charsets.UTF_8))
        assertTrue(
            PptxOutputValidator.validate(zipOf(unsafe)).any {
                it.contains("unsafe ZIP entry name")
            },
        )
    }

    @Test
    fun `round trips exported package through native pptx importer`() = runBlocking {
        val heading = DocumentElement(
            id = "heading",
            type = ElementType.HEADING,
            bounds = Bounds(40.0, 30.0, 600.0, 50.0),
            text = TextPayload(plainText = "Slide Title"),
        )
        val paragraphElement = DocumentElement(
            id = "paragraph",
            type = ElementType.PARAGRAPH,
            bounds = Bounds(40.0, 100.0, 600.0, 60.0),
            text = TextPayload(
                plainText = "Hello & <World>",
                runs = listOf(
                    TextRun("Hello & <World>", InlineStyle(bold = true)),
                    TextRun("\nSecond line"),
                ),
            ),
        )
        val imageElement = DocumentElement(
            id = "image",
            type = ElementType.IMAGE,
            bounds = Bounds(40.0, 180.0, 200.0, 100.0),
            image = ImagePayload(assetId = "asset", altText = "red square"),
        )
        val document = fixedDocument(
            pages = listOf(page(0, listOf(heading, paragraphElement, imageElement))),
            assets = listOf(asset("asset")),
        )
        val exported = PptxExportEngine(workDispatcher = Dispatchers.Unconfined).export(
            PptxExportRequest(
                document,
                images = mapOf("asset" to ExportedImage(2, 2, IntArray(4) { 0xFFFF0000.toInt() })),
            ),
        )
        assertTrue("Expected success but was $exported", exported is PptxExportResult.Success)
        val success = exported as PptxExportResult.Success

        val folder = temporaryFolder.newFolder("roundtrip")
        val file = File(folder, "deck.pptx").apply { writeBytes(success.pptxBytes) }
        val preserveTo = File(folder, "preserved").apply { mkdirs() }
        val assetsTo = File(folder, "assets").apply { mkdirs() }
        val outcome = NativePptxImportEngine(ioDispatcher = Dispatchers.Unconfined).extract(
            PptxImportRequest(
                sourceFile = file,
                preserveUnknownPartsTo = preserveTo,
                embeddedAssetsTo = assetsTo,
            ),
        )

        assertTrue("Expected import success but was $outcome", outcome is PptxImportOutcome.Success)
        val extraction = (outcome as PptxImportOutcome.Success).extraction
        assertEquals(1, extraction.document.pages.size)
        assertEquals(960.0, extraction.document.pages.first().size.width, 0.5)
        assertEquals(540.0, extraction.document.pages.first().size.height, 0.5)
        assertEquals("Deck & <Slides>", extraction.document.title)
        val texts = extraction.document.pages.flatMap { it.elements }
            .mapNotNull { it.text?.plainText }
        assertTrue(texts.any { it == "Slide Title" })
        assertTrue(texts.any { it.contains("Hello & <World>") })
        assertEquals(1, extraction.document.assets.size)
        assertEquals(1, extraction.stats.imageCount)
        assertTrue(extraction.document.pages.first().elements.any { it.type == ElementType.IMAGE })
    }

    private fun assertPngSignature(png: ByteArray) {
        val expected = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        assertTrue(png.size > 24)
        for (index in expected.indices) {
            assertEquals(expected[index], png[index])
        }
    }

    private fun zipEntries(bytes: ByteArray): Map<String, ByteArray> {
        val entries = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                entries[entry.name] = zip.readBytes()
                entry = zip.nextEntry
            }
        }
        return entries
    }

    private fun zipOf(entries: Map<String, ByteArray>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }
}
