package com.universaldocumentstudio.app.domain.normalize

import com.universaldocumentstudio.app.domain.ir.Confidence
import com.universaldocumentstudio.app.domain.ir.DocumentIrCodec
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.ExtractionMethod
import com.universaldocumentstudio.app.domain.ir.LengthUnit
import com.universaldocumentstudio.app.domain.ir.PageOrientation
import com.universaldocumentstudio.app.domain.ir.ProvenanceState
import com.universaldocumentstudio.app.domain.ir.SourceKind
import com.universaldocumentstudio.app.domain.ir.SourceType
import com.universaldocumentstudio.app.domain.pdf.PdfExtractionMethod
import com.universaldocumentstudio.app.domain.pdf.PdfPageSize
import com.universaldocumentstudio.app.domain.pdf.PdfPageText
import com.universaldocumentstudio.app.domain.pdf.PdfRect
import com.universaldocumentstudio.app.domain.pdf.PdfSourceMapping
import com.universaldocumentstudio.app.domain.pdf.PdfTextDocument
import com.universaldocumentstudio.app.domain.pdf.PdfTextRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfTextNormalizerTest {

    private val identity = NormalizationTestSupport.identity(SourceType.PDF)

    @Test
    fun `maps extracted PDF runs to fixed-layout IR with source mappings`() {
        val doc = PdfTextDocument(
            pageCount = 2,
            pages = listOf(
                PdfPageText(
                    pageIndex = 0,
                    size = PdfPageSize(612f, 792f),
                    rotationDegrees = 0,
                    runs = listOf(
                        PdfTextRun(
                            text = "Hello PDF",
                            bounds = PdfRect(10f, 20f, 110f, 40f),
                            mapping = PdfSourceMapping(0, "page-0", PdfExtractionMethod.PLATFORM_TEXT_CONTENTS),
                        ),
                        PdfTextRun(
                            text = "No geometry",
                            bounds = null,
                            mapping = PdfSourceMapping(0, "page-0", PdfExtractionMethod.PLATFORM_SELECTION),
                        ),
                    ),
                ),
                PdfPageText(
                    pageIndex = 1,
                    size = PdfPageSize(792f, 612f),
                    rotationDegrees = 90,
                    runs = listOf(
                        PdfTextRun(
                            text = "Landscape",
                            bounds = PdfRect(0f, 0f, 50f, 10f),
                            mapping = PdfSourceMapping(1, "page-1", PdfExtractionMethod.PLATFORM_TEXT_CONTENTS),
                        ),
                    ),
                ),
            ),
        )

        val result = NormalizationTestSupport.success(PdfTextNormalizer.normalize(doc, identity))

        val document = result.document
        assertEquals(2, document.pages.size)
        assertEquals(listOf(0, 1), document.pages.map { it.index })
        assertEquals(2, document.sourceInfo.pageCount)
        assertEquals(SourceType.PDF, document.sourceInfo.sourceType)
        assertEquals(PageOrientation.PORTRAIT, document.pages[0].size.orientation)
        assertEquals(LengthUnit.POINT, document.pages[0].size.unit)
        assertEquals(PageOrientation.LANDSCAPE, document.pages[1].size.orientation)

        val first = document.pages[0].elements[0]
        assertEquals("Hello PDF", first.text?.plainText)
        assertEquals("Hello PDF", first.text?.rawText)
        assertEquals(ElementType.PARAGRAPH, first.type)
        assertEquals(10.0, first.bounds?.x)
        assertEquals(20.0, first.bounds?.y)
        assertEquals(100.0, first.bounds?.width)
        assertEquals(20.0, first.bounds?.height)
        assertEquals(LengthUnit.POINT, first.bounds?.unit)
        assertEquals(ProvenanceState.DETECTED, first.provenance)
        assertEquals(Confidence.Unknown, first.confidence)
        assertEquals(SourceKind.PDF, first.sourceMapping?.sourceKind)
        assertEquals(0, first.sourceMapping?.pageIndex)
        assertEquals("page-0", first.sourceMapping?.packagePart)
        assertEquals(ExtractionMethod.NATIVE_TEXT, first.sourceMapping?.extractionMethod)
        assertEquals("Hello PDF", first.sourceMapping?.rawText)
        assertEquals("PLATFORM_TEXT_CONTENTS", first.sourceMapping?.extensions?.get("pdfMethod").toString().trim('"'))

        val second = document.pages[0].elements[1]
        assertNull(second.bounds)
        assertNull(second.sourceMapping?.bounds)
        assertEquals("PLATFORM_SELECTION", second.sourceMapping?.extensions?.get("pdfMethod").toString().trim('"'))

        val rotated = document.pages[1]
        assertEquals("90", rotated.extensions.getValue("rotationDegrees").toString())
        assertEquals("Landscape", rotated.elements.single().text?.plainText)
        assertEquals(3, result.report.mappedElementCount)
        assertEquals(0, result.report.unmappedElementIds.size)
        assertEquals(1, result.report.elementsWithoutBounds)
        assertEquals(3, result.report.elementsWithoutKnownConfidence)
        assertEquals(3, result.report.sourceMappingIndex.byMethod(ExtractionMethod.NATIVE_TEXT).count { it.ownerKind == MappingOwnerKind.ELEMENT })
        assertEquals(2, result.report.sourceMappingIndex.byPackagePart("page-0").count { it.ownerKind == MappingOwnerKind.ELEMENT })
        assertEquals(
            document,
            DocumentIrCodec.decode(DocumentIrCodec.encode(document)),
        )
    }

    @Test
    fun `does not invent pages omitted by a truncated extraction`() {
        val doc = PdfTextDocument(
            pageCount = 3,
            pages = listOf(
                PdfPageText(
                    pageIndex = 0,
                    size = PdfPageSize(595f, 842f),
                    rotationDegrees = 0,
                    runs = listOf(
                        PdfTextRun(
                            text = "page zero",
                            bounds = PdfRect(0f, 0f, 10f, 10f),
                            mapping = PdfSourceMapping(0, "part-0", PdfExtractionMethod.PLATFORM_TEXT_CONTENTS),
                        ),
                    ),
                ),
                PdfPageText(
                    pageIndex = 2,
                    size = PdfPageSize(595f, 842f),
                    rotationDegrees = 0,
                    runs = emptyList(),
                    truncated = true,
                ),
            ),
            truncated = true,
        )

        val result = NormalizationTestSupport.success(PdfTextNormalizer.normalize(doc, identity))

        assertEquals(listOf(0, 2), result.document.pages.map { it.index })
        assertEquals(3, result.document.sourceInfo.pageCount)
        assertTrue(result.report.diagnostics.any { it.code == NormalizationDiagnosticCode.PDF_PAGES_NOT_EXTRACTED })
        val truncated = result.report.diagnostics.single { it.code == NormalizationDiagnosticCode.PDF_PAGE_TRUNCATED }
        assertEquals(2, truncated.pageIndex)
        assertEquals("true", result.document.pages[1].extensions.getValue("truncated").toString())
        assertTrue(result.document.pages[1].elements.isEmpty())
    }
}
