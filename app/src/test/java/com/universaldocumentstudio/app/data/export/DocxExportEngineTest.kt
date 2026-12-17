package com.universaldocumentstudio.app.data.export

import com.universaldocumentstudio.app.domain.export.DocxExportLimits
import com.universaldocumentstudio.app.domain.export.DocxExportRequest
import com.universaldocumentstudio.app.domain.export.DocxExportResult
import com.universaldocumentstudio.app.domain.export.ExportFailureReason
import com.universaldocumentstudio.app.domain.export.ExportFormat
import com.universaldocumentstudio.app.domain.export.ExportNoticeKind
import com.universaldocumentstudio.app.domain.export.ExportedImage
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.DocumentAsset
import com.universaldocumentstudio.app.domain.ir.AssetKind
import com.universaldocumentstudio.app.domain.ir.ChartKind
import com.universaldocumentstudio.app.domain.ir.ChartPayload
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.FigurePayload
import com.universaldocumentstudio.app.domain.ir.ImagePayload
import com.universaldocumentstudio.app.domain.ir.InlineStyle
import com.universaldocumentstudio.app.domain.ir.RevisionInfo
import com.universaldocumentstudio.app.domain.ir.Section
import com.universaldocumentstudio.app.domain.ir.SourceInfo
import com.universaldocumentstudio.app.domain.ir.SourceType
import com.universaldocumentstudio.app.domain.ir.TableCell
import com.universaldocumentstudio.app.domain.ir.TablePayload
import com.universaldocumentstudio.app.domain.ir.TableRow
import com.universaldocumentstudio.app.domain.ir.TextPayload
import com.universaldocumentstudio.app.domain.ir.TextRun
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DocxExportEngineTest {
    private fun document(elements: List<DocumentElement>): DocumentIr = DocumentIr(
        documentId = "doc",
        title = "Sample & <Title>",
        sourceInfo = SourceInfo(sourceType = SourceType.TEXT, displayName = "sample.txt"),
        sections = listOf(Section(id = "section", elements = elements)),
        revisionInfo = RevisionInfo(revisionId = "revision", createdAtEpochMillis = 0L),
    )

    private fun paragraph(id: String, text: String): DocumentElement = DocumentElement(
        id = id,
        type = ElementType.PARAGRAPH,
        text = TextPayload(
            plainText = text,
            runs = listOf(TextRun(text, InlineStyle(bold = true, italic = true))),
        ),
    )

    @Test
    fun `exports valid docx package with escaped text and table`() = runBlocking {
        val table = DocumentElement(
            id = "table",
            type = ElementType.TABLE,
            table = TablePayload(
                headerRowCount = 1,
                rows = listOf(
                    TableRow(
                        isHeader = true,
                        cells = listOf(
                            TableCell(id = "h1", text = TextPayload(plainText = "A & B")),
                            TableCell(id = "h2", columnSpan = 2, text = TextPayload(plainText = "<C>")),
                        ),
                    ),
                ),
            ),
        )
        val result = DocxExportEngine(workDispatcher = Dispatchers.Unconfined).export(
            DocxExportRequest(document(listOf(paragraph("p", "Hello"), table))),
        )

        assertTrue(result is DocxExportResult.Success)
        val success = result as DocxExportResult.Success
        assertEquals(ExportFormat.DOCX, success.report.format)
        assertTrue(success.report.outputValidated)
        assertEquals(2, success.report.exportedElementCount)
        assertEquals(1, success.report.exportedElementCounts[ElementType.PARAGRAPH])
        assertEquals(1, success.report.exportedElementCounts[ElementType.TABLE])

        val entries = zipEntries(success.docxBytes)
        assertTrue(entries.containsKey("[Content_Types].xml"))
        assertTrue(entries.containsKey("_rels/.rels"))
        assertTrue(entries.containsKey("word/document.xml"))
        val documentXml = String(entries.getValue("word/document.xml"), Charsets.UTF_8)
        assertTrue(documentXml.contains("A &amp; B"))
        assertTrue(documentXml.contains("&lt;C&gt;"))
        assertTrue(documentXml.contains("w:gridSpan"))
        assertEquals(emptyList<String>(), DocxOutputValidator.validate(success.docxBytes))
    }

    @Test
    fun `exports png image and reports unsupported elements honestly`() = runBlocking {
        val image = DocumentElement(
            id = "image",
            type = ElementType.IMAGE,
            image = ImagePayload(assetId = "asset", altText = "red"),
        )
        val unsupported = DocumentElement(
            id = "chart",
            type = ElementType.CHART,
            chart = ChartPayload(kind = ChartKind.BAR),
        )
        val result = DocxExportEngine(workDispatcher = Dispatchers.Unconfined).export(
            DocxExportRequest(
                document(listOf(image, unsupported)).copy(
                    assets = listOf(DocumentAsset(id = "asset", kind = AssetKind.EMBEDDED_IMAGE, storageRef = "images/asset")),
                ),
                images = mapOf("asset" to ExportedImage(2, 2, IntArray(4) { 0xFFFF0000.toInt() })),
            ),
        )

        assertTrue(result is DocxExportResult.Success)
        val success = result as DocxExportResult.Success
        val entries = zipEntries(success.docxBytes)
        val png = entries.getValue("word/media/image1.png")
        val signature = png.copyOfRange(0, 8)
        val expectedSignature = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        if (!signature.contentEquals(expectedSignature)) {
            throw AssertionError("PNG signature=${signature.toList()}")
        }
        assertTrue(entries.containsKey("word/_rels/document.xml.rels"))
        assertTrue(success.report.notices.any { it.kind == ExportNoticeKind.UNSUPPORTED_CHART })
    }

    @Test
    fun `missing and oversized images are reported`() = runBlocking {
        val missing = DocumentElement(
            id = "missing",
            type = ElementType.IMAGE,
            image = ImagePayload(assetId = "absent"),
        )
        val oversized = DocumentElement(
            id = "oversized",
            type = ElementType.FIGURE,
            figure = FigurePayload(assetId = "large"),
        )
        val result = DocxExportEngine(
            workDispatcher = Dispatchers.Unconfined,
            limits = DocxExportLimits(maxImagePixels = 3),
        ).export(
            DocxExportRequest(
                document(listOf(missing, oversized)).copy(
                    assets = listOf(
                        DocumentAsset(id = "absent", kind = AssetKind.EMBEDDED_IMAGE, storageRef = "images/absent"),
                        DocumentAsset(id = "large", kind = AssetKind.EMBEDDED_IMAGE, storageRef = "images/large"),
                    ),
                ),
                images = mapOf("large" to ExportedImage(2, 2, IntArray(4))),
            ),
        )

        assertTrue(result is DocxExportResult.Success)
        val success = result as DocxExportResult.Success
        assertTrue(success.report.notices.any { it.kind == ExportNoticeKind.MISSING_ASSET })
        val kinds = success.report.notices.map { it.kind }.distinct()
        if (!kinds.contains(ExportNoticeKind.ASSET_LIMIT_EXCEEDED)) {
            throw AssertionError("DOCX notices=$kinds")
        }
    }

    @Test
    fun `empty invalid and element limited documents fail`() = runBlocking {
        val engine = DocxExportEngine(workDispatcher = Dispatchers.Unconfined)
        val empty = engine.export(DocxExportRequest(document(emptyList())))
        assertTrue(empty is DocxExportResult.Failure)
        assertEquals(ExportFailureReason.EMPTY_DOCUMENT, (empty as DocxExportResult.Failure).reason)

        val invalid = document(listOf(paragraph("duplicate", "A"), paragraph("duplicate", "B")))
        val invalidResult = engine.export(DocxExportRequest(invalid))
        assertTrue(invalidResult is DocxExportResult.Failure)
        assertEquals(ExportFailureReason.INVALID_DOCUMENT, (invalidResult as DocxExportResult.Failure).reason)

        val limited = DocxExportEngine(
            workDispatcher = Dispatchers.Unconfined,
            limits = DocxExportLimits(maxElements = 1),
        ).export(DocxExportRequest(document(listOf(paragraph("p1", "A"), paragraph("p2", "B")))))
        assertTrue(limited is DocxExportResult.Failure)
        assertEquals(ExportFailureReason.ELEMENT_LIMIT_EXCEEDED, (limited as DocxExportResult.Failure).reason)
    }

    @Test
    fun `output size and table limits fail closed`() = runBlocking {
        val engine = DocxExportEngine(
            workDispatcher = Dispatchers.Unconfined,
            limits = DocxExportLimits(maxOutputBytes = 1),
        )
        val result = engine.export(DocxExportRequest(document(listOf(paragraph("p", "A")))))
        assertTrue(result is DocxExportResult.Failure)
        assertEquals(ExportFailureReason.OUTPUT_TOO_LARGE, (result as DocxExportResult.Failure).reason)

        val hugeTable = DocumentElement(
            id = "table",
            type = ElementType.TABLE,
            table = TablePayload(rows = List(2) { rowIndex ->
                TableRow(cells = List(2) { cellIndex -> TableCell(id = "r${rowIndex}c$cellIndex") })
            }),
        )
        val tableLimited = DocxExportEngine(
            workDispatcher = Dispatchers.Unconfined,
            limits = DocxExportLimits(maxTableRows = 1),
        ).export(DocxExportRequest(document(listOf(hugeTable))))
        assertTrue(tableLimited is DocxExportResult.Failure)
        assertEquals(ExportFailureReason.ELEMENT_LIMIT_EXCEEDED, (tableLimited as DocxExportResult.Failure).reason)
    }

    @Test
    fun `cancellation propagates`() = runBlocking {
        val job = Job()
        val scope = CoroutineScope(Dispatchers.Unconfined + job)
        job.cancel(CancellationException("stop"))
        val engine = DocxExportEngine(workDispatcher = Dispatchers.Unconfined)
        var cancelled = false
        try {
            scope.async {
                engine.export(DocxExportRequest(document(listOf(paragraph("p", "A")))))
            }.await()
        } catch (cancel: CancellationException) {
            cancelled = true
        } finally {
            job.cancel()
        }
        assertTrue(cancelled)
    }

    @Test
    fun `validator rejects missing parts and malformed document`() {
        assertTrue(DocxOutputValidator.validate(ByteArray(0)).isNotEmpty())
        assertTrue(DocxOutputValidator.validate(byteArrayOf(0x50, 0x4b)).isNotEmpty())
    }

    private fun zipEntries(bytes: ByteArray): Map<String, ByteArray> {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                entries[entry.name] = zip.readBytes()
                entry = zip.nextEntry
            }
        }
        return entries
    }
}
