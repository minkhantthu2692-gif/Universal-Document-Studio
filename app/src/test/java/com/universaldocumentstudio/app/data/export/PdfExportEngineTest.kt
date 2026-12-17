package com.universaldocumentstudio.app.data.export

import com.universaldocumentstudio.app.domain.export.ExportFailureReason
import com.universaldocumentstudio.app.domain.export.ExportFormat
import com.universaldocumentstudio.app.domain.export.ExportNoticeKind
import com.universaldocumentstudio.app.domain.export.ExportedImage
import com.universaldocumentstudio.app.domain.export.PdfExportLimits
import com.universaldocumentstudio.app.domain.export.PdfExportRequest
import com.universaldocumentstudio.app.domain.export.PdfExportResult
import com.universaldocumentstudio.app.domain.ir.Bounds
import com.universaldocumentstudio.app.domain.ir.ChartKind
import com.universaldocumentstudio.app.domain.ir.ChartPayload
import com.universaldocumentstudio.app.domain.ir.ChartSeries
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.DocumentSettings
import com.universaldocumentstudio.app.domain.ir.ElementStyle
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.EquationPayload
import com.universaldocumentstudio.app.domain.ir.FigurePayload
import com.universaldocumentstudio.app.domain.ir.Hyperlink
import com.universaldocumentstudio.app.domain.ir.ImageFit
import com.universaldocumentstudio.app.domain.ir.ImagePayload
import com.universaldocumentstudio.app.domain.ir.InlineStyle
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
import com.universaldocumentstudio.app.domain.ir.TextDirection
import com.universaldocumentstudio.app.domain.ir.TextPayload
import com.universaldocumentstudio.app.domain.ir.TextRole
import com.universaldocumentstudio.app.domain.ir.TextRun
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.InflaterInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PdfExportEngineTest {
    private fun document(
        sections: List<Section> = emptyList(),
        pages: List<Page> = emptyList(),
        settings: DocumentSettings = DocumentSettings(),
        title: String = "Sample",
    ): DocumentIr = DocumentIr(
        documentId = "doc-1",
        title = title,
        sourceInfo = SourceInfo(sourceType = SourceType.TEXT, displayName = "sample.txt"),
        documentSettings = settings,
        sections = sections,
        pages = pages,
        revisionInfo = RevisionInfo(revisionId = "rev-1", createdAtEpochMillis = 1_000L),
    )

    private fun section(vararg elements: DocumentElement): Section = Section(id = "sec-1", elements = elements.toList())

    private fun page(
        id: String,
        index: Int,
        width: Double = 200.0,
        height: Double = 200.0,
        unit: LengthUnit = LengthUnit.POINT,
        elements: List<DocumentElement> = emptyList(),
        background: Long? = null,
    ): Page = Page(
        id = id,
        index = index,
        size = PageSize(width, height, unit),
        elements = elements,
        backgroundColorArgb = background,
    )

    private fun paragraph(
        id: String,
        text: String,
        order: Int = 0,
        bounds: Bounds? = null,
        style: ElementStyle? = null,
        type: ElementType = ElementType.PARAGRAPH,
    ): DocumentElement = DocumentElement(
        id = id,
        type = type,
        order = order,
        bounds = bounds,
        style = style,
        text = TextPayload(plainText = text),
    )

    private fun content(result: PdfExportResult.Success): String =
        String(result.pdfBytes, Charsets.ISO_8859_1)

    private fun pdfText(result: PdfExportResult.Success): String = String(result.pdfBytes, Charsets.ISO_8859_1)

    @Test
    fun `flow document produces a validated pdf with escaped text and metadata`() = runTest {
        val request = PdfExportRequest(
            document = document(
                sections = listOf(
                    section(
                        paragraph("h1", "Title", order = 0, type = ElementType.HEADING),
                        paragraph("p1", "Hello (PDF) \\ world", order = 1),
                    ),
                ),
                title = "Sample Doc",
            ),
        )
        val result = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits()).export(request) as PdfExportResult.Success

        assertEquals(ExportFormat.PDF, result.report.format)
        assertEquals(1, result.report.pageCount)
        assertTrue(result.report.outputValidated)
        assertEquals(result.pdfBytes.size, result.report.outputByteCount)
        assertEquals(2, result.report.exportedElementCount)
        assertEquals(1, result.report.exportedElementCounts[ElementType.HEADING])
        assertEquals(1, result.report.exportedElementCounts[ElementType.PARAGRAPH])
        assertTrue(result.report.notices.isEmpty())
        assertEquals(emptyList<String>(), PdfOutputValidator.validate(result.pdfBytes, expectedPageCount = 1))

        val pdf = pdfText(result)
        assertTrue(pdf.startsWith("%PDF-1.4"))
        assertTrue(pdf.contains("/Producer (Universal Document Studio)"))
        assertTrue(pdf.contains("/Title (Sample Doc)"))
        assertTrue(pdf.contains("/MediaBox [0 0 595.28 841.89]"))
        val body = content(result)
        assertTrue(body.contains("/F2 16 Tf"))
        assertTrue(body.contains("(Title)"))
        assertTrue(body.contains("(Hello \\(PDF\\) \\\\ world)"))
    }

    @Test
    fun `empty and invalid documents fail with typed reasons`() = runTest {
        val emptyResult = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits()).export(PdfExportRequest(document()))
        assertTrue("expected failure but was $emptyResult", emptyResult is PdfExportResult.Failure)
        assertEquals(ExportFailureReason.EMPTY_DOCUMENT, (emptyResult as PdfExportResult.Failure).reason)

        val emptySectionResult = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits()).export(PdfExportRequest(document(sections = listOf(Section(id = "s")))))
        assertTrue("expected failure but was $emptySectionResult", emptySectionResult is PdfExportResult.Failure)
        assertEquals(ExportFailureReason.EMPTY_DOCUMENT, (emptySectionResult as PdfExportResult.Failure).reason)

        val invalidResult = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits()).export(
            PdfExportRequest(
                document(
                    pages = listOf(page("p", index = -1, elements = listOf(paragraph("p1", "x")))),
                ),
            ),
        )
        assertTrue("expected failure but was $invalidResult", invalidResult is PdfExportResult.Failure)
        assertEquals(ExportFailureReason.INVALID_DOCUMENT, (invalidResult as PdfExportResult.Failure).reason)
        assertTrue((invalidResult as PdfExportResult.Failure).detail!!.contains("pages[p].index"))

        val duplicateResult = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits()).export(
            PdfExportRequest(
                document(
                    sections = listOf(
                        Section(
                            id = "s",
                            elements = listOf(paragraph("same", "a"), paragraph("same", "b")),
                        ),
                    ),
                ),
            ),
        )
        assertTrue("expected failure but was $duplicateResult", duplicateResult is PdfExportResult.Failure)
        assertEquals(ExportFailureReason.INVALID_DOCUMENT, (duplicateResult as PdfExportResult.Failure).reason)
        assertTrue((duplicateResult as PdfExportResult.Failure).detail!!.contains("Duplicate element id"))
    }

    @Test
    fun `flow content paginates and respects export limits`() = runTest {
        val elements = (0 until 30).map { index ->
            paragraph("p$index", "Paragraph number $index", order = index)
        }
        val request = PdfExportRequest(
            document = document(
                sections = listOf(Section(id = "s", elements = elements)),
                settings = DocumentSettings(pageSize = PageSize(200.0, 200.0, LengthUnit.POINT)),
            ),
        )
        val result = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits()).export(request) as PdfExportResult.Success
        assertTrue(result.report.pageCount > 1)
        assertEquals(30, result.report.exportedElementCount)
        assertEquals(emptyList<String>(), PdfOutputValidator.validate(result.pdfBytes, expectedPageCount = result.report.pageCount))
        assertTrue(pdfText(result).contains("/MediaBox [0 0 200 200]"))

        val pageLimited = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits(maxPages = 2)).export(request)
        assertEquals(ExportFailureReason.PAGE_LIMIT_EXCEEDED, (pageLimited as PdfExportResult.Failure).reason)

        val elementLimited = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits(maxElements = 5)).export(request)
        assertEquals(ExportFailureReason.ELEMENT_LIMIT_EXCEEDED, (elementLimited as PdfExportResult.Failure).reason)

        val outputLimited = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits(maxOutputBytes = 100)).export(request)
        assertEquals(ExportFailureReason.OUTPUT_TOO_LARGE, (outputLimited as PdfExportResult.Failure).reason)
        assertNotNull((outputLimited as PdfExportResult.Failure).report)
    }

    @Test
    fun `page sizes convert pixel and emu units and fall back honestly`() = runTest {
        val pixelResult = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits()).export(
            PdfExportRequest(
                document(
                    sections = listOf(section(paragraph("p", "pixel page"))),
                    settings = DocumentSettings(pageSize = PageSize(800.0, 600.0, LengthUnit.PIXEL)),
                ),
            ),
        )
        assertTrue(pdfText(pixelResult as PdfExportResult.Success).contains("/MediaBox [0 0 600 450]"))

        val emuResult = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits()).export(
            PdfExportRequest(
                document(
                    sections = listOf(section(paragraph("p", "emu page"))),
                    settings = DocumentSettings(
                        pageSize = PageSize(914_400.0, 1_828_800.0, LengthUnit.EMU),
                    ),
                ),
            ),
        )
        assertTrue(pdfText(emuResult as PdfExportResult.Success).contains("/MediaBox [0 0 72 144]"))

        val fallbackResult = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits()).export(
            PdfExportRequest(
                document(
                    sections = listOf(section(paragraph("p", "fallback page"))),
                    settings = DocumentSettings(pageSize = PageSize(50.0, 50.0, LengthUnit.PERCENT)),
                ),
            ),
        )
        assertTrue(pdfText(fallbackResult as PdfExportResult.Success).contains("/MediaBox [0 0 595.28 841.89]"))
        assertTrue((fallbackResult as PdfExportResult.Success).report.notices.any { it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION })
    }

    @Test
    fun `fixed pages keep index order background and source bounds`() = runTest {
        val shape = DocumentElement(
            id = "rect",
            type = ElementType.SHAPE,
            order = 1,
            bounds = Bounds(20.0, 90.0, 50.0, 30.0),
            shape = ShapePayload(kind = ShapeKind.RECTANGLE, fillColorArgb = 0xFFFF0000),
        )
        val unsupportedShape = DocumentElement(
            id = "path",
            type = ElementType.SHAPE,
            order = 2,
            bounds = Bounds(80.0, 90.0, 30.0, 30.0),
            shape = ShapePayload(kind = ShapeKind.PATH, pathData = "M0 0"),
        )
        val page0 = page(
            id = "first",
            index = 0,
            elements = listOf(
                paragraph("p0", "Bounded text", order = 0, bounds = Bounds(10.0, 10.0, 100.0, 30.0)),
                shape,
                unsupportedShape,
            ),
            background = 0xFFEEEEEE,
        )
        val page1 = page(
            id = "second",
            index = 1,
            elements = listOf(
                paragraph("p1", "Pixels", bounds = Bounds(96.0, 96.0, 96.0, 48.0, LengthUnit.PIXEL)),
            ),
        )
        val result = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits()).export(
            PdfExportRequest(
                document(
                    pages = listOf(page1, page0),
                ),
            ),
        ) as PdfExportResult.Success

        assertEquals(2, result.report.pageCount)
        assertEquals(1, result.report.exportedElementCounts[ElementType.PARAGRAPH] ?: 0 + 1)
        assertEquals(3, result.report.exportedElementCount)
        assertEquals(1, result.report.exportedElementCounts[ElementType.SHAPE])
        assertTrue(result.report.notices.any { it.kind == ExportNoticeKind.UNSUPPORTED_SHAPE && it.elementId == "path" })
        assertEquals(emptyList<String>(), PdfOutputValidator.validate(result.pdfBytes, expectedPageCount = 2))

        val pdf = pdfText(result)
        assertTrue(pdf.contains("/MediaBox [0 0 200 200]"))
        val body = content(result)
        assertTrue(body.contains("0.933 0.933 0.933 rg"))
        assertTrue(body.contains("1 0 0 rg"))
        assertTrue(body.contains("(Bounded text)"))
        assertTrue(body.contains("(Pixels)"))
        assertTrue(body.contains("72 92 72 36 re f"))
    }

    @Test
    fun `fixed page elements without bounds are flowed and reported`() = runTest {
        val result = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits()).export(
            PdfExportRequest(
                document(
                    pages = listOf(page("p", index = 0, elements = listOf(paragraph("p1", "Flowed")))),
                ),
            ),
        )
        assertTrue(result is PdfExportResult.Success)
        val successResult = result as PdfExportResult.Success
        assertTrue(successResult.report.notices.any { it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION && it.elementId == "p1" })
        assertTrue(content(successResult).contains("(Flowed)"))
    }

    @Test
    fun `tables draw grid and cells, split across pages and report approximations`() = runTest {
        val simpleTable = DocumentElement(
            id = "table-1",
            type = ElementType.TABLE,
            table = TablePayload(
                columnCount = 2,
                headerRowCount = 1,
                rows = listOf(
                    TableRow(cells = listOf(TableCell("h1", text = TextPayload(plainText = "Name")), TableCell("h2", text = TextPayload(plainText = "Value"))), isHeader = true),
                    TableRow(cells = listOf(TableCell("c1", text = TextPayload(plainText = "Alpha")), TableCell("c2", text = TextPayload(plainText = "10")))),
                ),
            ),
        )
        val result = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits()).export(
            PdfExportRequest(
                document(
                    pages = listOf(page("p", index = 0, width = 400.0, height = 300.0, elements = listOf(simpleTable))),
                ),
            ),
        ) as PdfExportResult.Success
        assertEquals(1, result.report.exportedElementCounts[ElementType.TABLE])
        assertTrue(result.report.notices.none { it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION })
        val body = content(result)
        assertTrue(body.contains("(Name)"))
        assertTrue(body.contains("(Alpha)"))
        assertTrue(body.contains("re S"))

        val spans = DocumentElement(
            id = "table-span",
            type = ElementType.TABLE,
            table = TablePayload(
                columnCount = 2,
                rows = listOf(
                    TableRow(
                        cells = listOf(
                            TableCell("a", columnSpan = 2, text = TextPayload(plainText = "Wide")),
                            TableCell("b", text = TextPayload(plainText = "Extra")),
                        ),
                    ),
                ),
            ),
        )
        val spanResult = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits()).export(
            PdfExportRequest(
                document(
                    pages = listOf(page("p", index = 0, width = 400.0, height = 300.0, elements = listOf(spans))),
                ),
            ),
        ) as PdfExportResult.Success
        assertTrue(spanResult.report.notices.any { it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION })
        assertTrue(content(spanResult).contains("(Wide)"))

        val emptyTable = DocumentElement(id = "empty-table", type = ElementType.TABLE, table = TablePayload(rows = emptyList()))
        val emptyResult = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits()).export(
            PdfExportRequest(document(pages = listOf(page("p", index = 0, elements = listOf(emptyTable))))),
        )
        assertTrue(emptyResult is PdfExportResult.Success)
        val emptySuccess = emptyResult as PdfExportResult.Success
        assertTrue(emptySuccess.report.notices.any { it.kind == ExportNoticeKind.UNSUPPORTED_ELEMENT && it.elementId == "empty-table" })
        assertTrue(emptySuccess.report.exportedElementCounts[ElementType.TABLE] == null)
    }

    @Test
    fun `long table splits pages and reports missing header repetition`() = runTest {
        val rows = listOf(
            TableRow(cells = listOf(TableCell("h1", text = TextPayload(plainText = "Header"))), isHeader = true),
        ) + (0 until 12).map { index ->
            TableRow(cells = listOf(TableCell("c$index", text = TextPayload(plainText = "Row $index"))))
        }
        val table = DocumentElement(
            id = "long-table",
            type = ElementType.TABLE,
            table = TablePayload(columnCount = 1, headerRowCount = 1, rows = rows),
        )
        val result = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits()).export(
            PdfExportRequest(
                document(
                    sections = listOf(section(table)),
                    settings = DocumentSettings(pageSize = PageSize(200.0, 200.0, LengthUnit.POINT)),
                ),
            ),
        ) as PdfExportResult.Success
        assertTrue(result.report.pageCount > 1)
        assertTrue(
            result.report.notices.any {
                it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION &&
                    it.detail == "table header not repeated on continuation page"
            },
        )
        assertTrue(content(result).contains("(Row 11)"))
    }

    @Test
    fun `images embed supplied rasters and report missing or oversized assets`() = runTest {
        val imageElement = DocumentElement(
            id = "img",
            type = ElementType.IMAGE,
            bounds = Bounds(10.0, 10.0, 100.0, 100.0),
            image = ImagePayload(assetId = "asset-1", fit = ImageFit.CONTAIN),
        )
        val image = ExportedImage(
            widthPx = 2,
            heightPx = 2,
            argbPixels = intArrayOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(), 0xFFFFFFFF.toInt()),
        )
        val withImage = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits()).export(
            PdfExportRequest(
                document(pages = listOf(page("p", index = 0, elements = listOf(imageElement)))),
                images = mapOf("asset-1" to image),
            ),
        ) as PdfExportResult.Success
        assertEquals(1, withImage.report.exportedElementCounts[ElementType.IMAGE])
        assertTrue(withImage.report.notices.isEmpty())
        val pdf = pdfText(withImage)
        assertTrue(pdf.contains("/Subtype /Image /Width 2 /Height 2 /ColorSpace /DeviceRGB"))
        assertTrue(content(withImage).contains("/Im0 Do"))
        assertEquals(emptyList<String>(), PdfOutputValidator.validate(withImage.pdfBytes))

        val missing = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits()).export(
            PdfExportRequest(document(pages = listOf(page("p", index = 0, elements = listOf(imageElement))))),
        )
        assertTrue(missing is PdfExportResult.Success)
        val missingSuccess = missing as PdfExportResult.Success
        assertEquals(null, missingSuccess.report.exportedElementCounts[ElementType.IMAGE])
        assertTrue(missingSuccess.report.notices.any { it.kind == ExportNoticeKind.MISSING_ASSET && it.elementId == "img" })
        assertTrue(content(missingSuccess).contains("(\\[Image unavailable])"))

        val alpha = ExportedImage(
            widthPx = 1,
            heightPx = 1,
            argbPixels = intArrayOf(0x80FF0000.toInt()),
        )
        val alphaResult = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits()).export(
            PdfExportRequest(
                document(pages = listOf(page("p", index = 0, elements = listOf(imageElement)))),
                images = mapOf("asset-1" to alpha),
            ),
        ) as PdfExportResult.Success
        assertTrue(alphaResult.report.notices.any { it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION && it.detail!!.contains("alpha") })
    }

    @Test
    fun `figures render image and caption with fit and rotation notices`() = runTest {
        val figure = DocumentElement(
            id = "fig",
            type = ElementType.FIGURE,
            figure = FigurePayload(
                assetId = "asset-1",
                caption = "Figure 1: Example",
                rotationDegrees = 15.0,
            ),
        )
        val image = ExportedImage(2, 1, intArrayOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt()))
        val result = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits()).export(
            PdfExportRequest(
                document(sections = listOf(section(figure))),
                images = mapOf("asset-1" to image),
            ),
        ) as PdfExportResult.Success
        assertTrue(result.report.exportedElementCounts[ElementType.FIGURE] == 1)
        val body = content(result)
        assertTrue(body.contains("(Figure 1: Example)"))
        assertTrue(result.report.notices.any { it.detail == "image rotation not applied" })
    }

    @Test
    fun `lists shapes equations annotations and unknown elements render or report`() = runTest {
        val list = DocumentElement(
            id = "list",
            type = ElementType.LIST,
            list = ListPayload(
                ordered = true,
                items = listOf(
                    ListItem(id = "i1", runs = listOf(TextRun("First"))),
                    ListItem(
                        id = "i2",
                        runs = listOf(TextRun("Second")),
                        children = listOf(ListItem(id = "i3", level = 1, runs = listOf(TextRun("Nested")))),
                    ),
                ),
            ),
        )
        val ellipse = DocumentElement(
            id = "ellipse",
            type = ElementType.SHAPE,
            bounds = Bounds(50.0, 50.0, 40.0, 20.0),
            shape = ShapePayload(kind = ShapeKind.ELLIPSE, fillColorArgb = 0xFF00FF00, strokeColorArgb = 0xFF000000, strokeWidthPt = 2.0),
        )
        val line = DocumentElement(
            id = "line",
            type = ElementType.SHAPE,
            bounds = Bounds(50.0, 80.0, 40.0, 20.0),
            shape = ShapePayload(kind = ShapeKind.LINE, strokeColorArgb = 0xFF0000FF, strokeWidthPt = 1.5),
        )
        val equation = DocumentElement(
            id = "eq",
            type = ElementType.EQUATION,
            equation = EquationPayload(latex = "x^2 + y^2 = z^2"),
        )
        val emptyEquation = DocumentElement(id = "eq-empty", type = ElementType.EQUATION, equation = EquationPayload())
        val comment = DocumentElement(
            id = "comment",
            type = ElementType.COMMENT,
            annotation = com.universaldocumentstudio.app.domain.ir.AnnotationPayload(
                kind = com.universaldocumentstudio.app.domain.ir.AnnotationKind.COMMENT,
                text = "Note",
            ),
        )
        val unknown = DocumentElement(id = "unknown", type = ElementType.UNKNOWN)
        val connector = DocumentElement(id = "connector", type = ElementType.CONNECTOR, connector = com.universaldocumentstudio.app.domain.ir.ConnectorPayload())
        val group = DocumentElement(id = "group", type = ElementType.GROUP, group = com.universaldocumentstudio.app.domain.ir.GroupPayload())
        val result = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits()).export(
            PdfExportRequest(
                document(
                    sections = listOf(section(list, ellipse, line, equation, emptyEquation, comment, unknown, connector, group)),
                ),
            ),
        ) as PdfExportResult.Success
        val body = content(result)
        assertTrue(body.contains("(1.)"))
        assertTrue(body.contains("(First)"))
        assertTrue(body.contains("(Nested)"))
        assertTrue(body.contains("(x^2 + y^2 = z^2)"))
        assertTrue(result.report.notices.any { it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION && it.elementId == "eq" })
        assertTrue(result.report.notices.any { it.kind == ExportNoticeKind.UNSUPPORTED_ELEMENT && it.elementId == "eq-empty" })
        assertTrue(result.report.notices.any { it.kind == ExportNoticeKind.UNSUPPORTED_ANNOTATION && it.elementId == "comment" })
        assertTrue(result.report.notices.any { it.kind == ExportNoticeKind.UNSUPPORTED_ELEMENT && it.elementId == "unknown" })
        assertTrue(result.report.notices.any { it.kind == ExportNoticeKind.UNSUPPORTED_ELEMENT && it.elementId == "connector" })
        assertTrue(result.report.notices.any { it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION && it.elementId == "group" })
        assertEquals(3, result.report.exportedElementCounts[ElementType.SHAPE])
        assertEquals(1, result.report.exportedElementCounts[ElementType.LIST])
        assertEquals(1, result.report.exportedElementCounts[ElementType.EQUATION])
        assertTrue(body.contains(" c\n") || body.contains(" c "))
        assertFalse(result.report.exportedElementCounts.containsKey(ElementType.CONNECTOR))
    }

    @Test
    fun `fonts glyphs links and text styles are honored and reported`() = runTest {
        val styled = DocumentElement(
            id = "styled",
            type = ElementType.PARAGRAPH,
            style = ElementStyle(
                reference = "body",
                inline = InlineStyle(
                    fontFamily = "Courier New",
                    fontSizePt = 12.0,
                    bold = true,
                    italic = true,
                    underline = true,
                    alignment = TextAlignment.JUSTIFY,
                    colorArgb = 0xFF112233,
                ),
            ),
            text = TextPayload(
                plainText = "Café — " + "\u0093quote" + "\u0094 " + "myanmar \u1000" + "\u20AC",
                direction = TextDirection.RTL,
                runs = listOf(
                    TextRun("ignored", style = InlineStyle(bold = true), hyperlink = Hyperlink(target = "https://example.com")),
                ),
                role = TextRole.BODY,
            ),
        )
        val result = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits()).export(
            PdfExportRequest(document(sections = listOf(section(styled)))),
        ) as PdfExportResult.Success
        val kinds = result.report.notices.map { it.kind }
        assertTrue(kinds.contains(ExportNoticeKind.FONT_SUBSTITUTED))
        assertTrue(result.report.notices.any { it.kind == ExportNoticeKind.FONT_SUBSTITUTED && it.detail == "Courier New -> Helvetica-BoldOblique" })
        assertTrue(kinds.contains(ExportNoticeKind.UNSUPPORTED_GLYPH))
        assertTrue(kinds.contains(ExportNoticeKind.UNSUPPORTED_HYPERLINK))
        assertTrue(kinds.contains(ExportNoticeKind.LAYOUT_APPROXIMATION))
        assertTrue(result.report.notices.any { it.detail == "inline text run formatting not applied" })
        assertTrue(result.report.notices.any { it.detail == "justified alignment approximated as start" })
        assertTrue(result.report.notices.any { it.detail == "underline/strikethrough decoration not rendered" })
        assertTrue(result.report.notices.any { it.detail == "right-to-left text direction not applied" })
        assertTrue(result.report.notices.any { it.detail == "named style reference not resolved" })

        val body = content(result)
        assertTrue(body.contains("/F4 12 Tf"))
        assertTrue(body.contains("(Caf"))
        assertTrue(body.contains("?)"))
    }

    @Test
    fun `charts draw vector data and report unsupported kinds`() = runTest {
        val chart = DocumentElement(
            id = "chart",
            type = ElementType.CHART,
            chart = ChartPayload(
                kind = ChartKind.BAR,
                title = "Sales",
                categories = listOf("A", "B"),
                series = listOf(
                    ChartSeries(name = "S1", values = listOf(1.0, 2.0)),
                    ChartSeries(name = "S2", values = listOf(2.0, null), unit = "u"),
                ),
            ),
        )
        val pie = DocumentElement(
            id = "pie",
            type = ElementType.CHART,
            chart = ChartPayload(
                kind = ChartKind.PIE,
                categories = listOf("X", "Y"),
                series = listOf(ChartSeries(name = "P", values = listOf(25.0, 75.0))),
            ),
        )
        val unsupported = DocumentElement(
            id = "other-chart",
            type = ElementType.CHART,
            chart = ChartPayload(kind = ChartKind.OTHER, series = listOf(ChartSeries(name = "S", values = listOf(1.0)))),
        )
        val result = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits()).export(
            PdfExportRequest(document(sections = listOf(section(chart, pie, unsupported)))),
        ) as PdfExportResult.Success
        val body = content(result)
        assertTrue(body.contains("(Sales)"))
        assertTrue(body.contains("re f"))
        assertTrue(body.contains("h f"))
        assertTrue(result.report.notices.any { it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION && it.elementId == "chart" })
        assertTrue(result.report.notices.any { it.kind == ExportNoticeKind.UNSUPPORTED_CHART && it.elementId == "other-chart" })
        assertEquals(2, result.report.exportedElementCounts[ElementType.CHART])
        assertEquals(2, result.report.exportedElementCount)
    }

    @Test
    fun `line scatter and area charts draw lines and report area approximation`() = runTest {
        fun chart(id: String, kind: ChartKind): DocumentElement = DocumentElement(
            id = id,
            type = ElementType.CHART,
            chart = ChartPayload(
                kind = kind,
                categories = listOf("A", "B"),
                series = listOf(ChartSeries(name = "S", values = listOf(1.0, 2.0))),
            ),
        )
        val result = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits()).export(
            PdfExportRequest(
                document(
                    sections = listOf(section(chart("line", ChartKind.LINE), chart("scatter", ChartKind.SCATTER), chart("area", ChartKind.AREA))),
                ),
            ),
        ) as PdfExportResult.Success
        val body = content(result)
        assertTrue(body.contains(" l S Q"))
        assertTrue(result.report.notices.any { it.detail == "area chart fill approximated as line" })
        assertEquals(3, result.report.exportedElementCounts[ElementType.CHART])
    }

    @Test
    fun `hybrid document exports pages before sections and reports the approximation`() = runTest {
        val result = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits()).export(
            PdfExportRequest(
                document(
                    pages = listOf(page("p", index = 0, elements = listOf(paragraph("fixed", "Fixed page")))),
                    sections = listOf(section(paragraph("flow", "Flow section"))),
                ),
            ),
        ) as PdfExportResult.Success
        assertEquals(2, result.report.pageCount)
        assertTrue(
            result.report.notices.any {
                it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION && it.detail == "hybrid document: fixed pages exported before flow sections"
            },
        )
        val body = content(result)
        assertTrue(body.contains("(Fixed page)"))
        assertTrue(body.contains("(Flow section)"))
    }

    @Test
    fun `a section with only unsupported elements still exports a page with notices`() = runTest {
        val comment = DocumentElement(
            id = "c",
            type = ElementType.COMMENT,
            annotation = com.universaldocumentstudio.app.domain.ir.AnnotationPayload(
                kind = com.universaldocumentstudio.app.domain.ir.AnnotationKind.NOTE,
                text = "Hidden",
            ),
        )
        val result = PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits()).export(
            PdfExportRequest(document(sections = listOf(section(comment)))),
        ) as PdfExportResult.Success
        assertEquals(1, result.report.pageCount)
        assertEquals(0, result.report.exportedElementCount)
        assertEquals(1, result.report.unsupportedElementCount)
        assertFalse(content(result).contains("(Hidden)"))
    }

    @Test
    fun `export does not mutate the source document`() = runTest {
        val document = document(sections = listOf(section(paragraph("p", "Original"))))
        val before = document.copy()
        PdfExportEngine(workDispatcher = Dispatchers.Unconfined, limits = PdfExportLimits()).export(
            PdfExportRequest(document),
        )
        assertEquals(before, document)
    }
}
