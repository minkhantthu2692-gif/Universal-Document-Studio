package com.universaldocumentstudio.app.domain.normalize

import com.universaldocumentstudio.app.domain.ir.Confidence
import com.universaldocumentstudio.app.domain.ir.ConfidenceScale
import com.universaldocumentstudio.app.domain.ir.ConfidenceSource
import com.universaldocumentstudio.app.domain.ir.DocumentIrCodec
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.ExtractionMethod
import com.universaldocumentstudio.app.domain.ir.LengthUnit
import com.universaldocumentstudio.app.domain.ir.PageOrientation
import com.universaldocumentstudio.app.domain.ir.ProvenanceState
import com.universaldocumentstudio.app.domain.ir.SourceKind
import com.universaldocumentstudio.app.domain.ir.SourceType
import com.universaldocumentstudio.app.domain.ocr.OcrConfidence
import com.universaldocumentstudio.app.domain.ocr.OcrConfidenceScale
import com.universaldocumentstudio.app.domain.ocr.OcrEngineId
import com.universaldocumentstudio.app.domain.ocr.OcrPackId
import com.universaldocumentstudio.app.domain.ocr.OcrPackReference
import com.universaldocumentstudio.app.domain.ocr.OcrPixelRect
import com.universaldocumentstudio.app.domain.ocr.OcrPreprocessingVariant
import com.universaldocumentstudio.app.domain.ocr.OcrTextBlock
import com.universaldocumentstudio.app.domain.ocr.OcrWord
import com.universaldocumentstudio.app.domain.ocr.PrintedOcrPage
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrintedOcrNormalizerTest {

    private val identity = NormalizationTestSupport.identity(SourceType.IMAGE)

    private fun page(
        rawText: String,
        normalizedText: String = rawText.replace("\r\n", "\n").replace('\r', '\n'),
        blocks: List<OcrTextBlock> = emptyList(),
        words: List<OcrWord> = emptyList(),
        meanConfidence: OcrConfidence = OcrConfidence.Unknown,
    ) = PrintedOcrPage(
        rawText = rawText,
        normalizedText = normalizedText,
        words = words,
        blocks = blocks,
        meanConfidence = meanConfidence,
        engine = OcrEngineId("tesseract"),
        engineVersion = "5.3.0",
        packId = OcrPackId("tesseract-mya"),
        packVersionCode = 42,
        packVersionLabel = "mya-42",
        preprocessing = OcrPreprocessingVariant.NONE,
        imageWidthPx = 1200,
        imageHeightPx = 1600,
    )

    @Test
    fun `maps OCR blocks with pixel bounds, confidence and full provenance`() {
        val source = page(
            rawText = "Hello\r\nWorld",
            blocks = listOf(
                OcrTextBlock(
                    text = "Hello",
                    boundingBox = OcrPixelRect(10, 20, 110, 60),
                    confidence = OcrConfidence.Reported(88f, OcrConfidenceScale.PERCENT_0_100),
                ),
                OcrTextBlock(
                    text = "World",
                    boundingBox = null,
                    confidence = OcrConfidence.Unknown,
                ),
            ),
            words = listOf(
                OcrWord(
                    text = "Hello",
                    boundingBox = OcrPixelRect(10, 20, 110, 60),
                    confidence = OcrConfidence.Reported(91f, OcrConfidenceScale.PERCENT_0_100),
                ),
            ),
            meanConfidence = OcrConfidence.Reported(82.5f, OcrConfidenceScale.PERCENT_0_100),
        ).copy(
            companionPacks = listOf(OcrPackReference(OcrPackId("tesseract-eng"), 7, "eng-7")),
        )

        val result = NormalizationTestSupport.success(PrintedOcrNormalizer.normalize(source, identity))

        val document = result.document
        assertEquals(SourceType.IMAGE, document.sourceInfo.sourceType)
        assertEquals(1, document.sourceInfo.pageCount)
        assertEquals(1, document.pages.size)
        val irPage = document.pages.single()
        assertEquals(LengthUnit.PIXEL, irPage.size.unit)
        assertEquals(1200.0, irPage.size.width, 0.0)
        assertEquals(1600.0, irPage.size.height, 0.0)
        assertEquals(PageOrientation.PORTRAIT, irPage.size.orientation)
        assertEquals("Hello\r\nWorld", irPage.sourceMapping?.rawText)
        assertEquals("Hello\r\nWorld", irPage.extensions.getValue("ocrRawText").jsonPrimitive.content)
        assertEquals("Hello\nWorld", irPage.extensions.getValue("ocrNormalizedText").jsonPrimitive.content)
        val wordsJson = irPage.extensions.getValue("ocrWords").toString()
        assertTrue(wordsJson.contains("Hello"))
        assertTrue(wordsJson.contains("91.0"))
        assertEquals(SourceKind.OCR, irPage.sourceMapping?.sourceKind)

        val first = irPage.elements[0]
        assertEquals("Hello", first.text?.plainText)
        assertEquals("Hello", first.text?.rawText)
        assertEquals(ElementType.PARAGRAPH, first.type)
        assertEquals(10.0, first.bounds?.x)
        assertEquals(20.0, first.bounds?.y)
        assertEquals(100.0, first.bounds?.width)
        assertEquals(40.0, first.bounds?.height)
        assertEquals(LengthUnit.PIXEL, first.bounds?.unit)
        assertEquals(
            Confidence.Reported(88.0, ConfidenceScale.PERCENT_0_100, ConfidenceSource.OCR),
            first.confidence,
        )
        assertEquals(ProvenanceState.RECOGNIZED, first.provenance)
        assertEquals("tesseract", first.engine?.engineId)
        assertEquals("5.3.0", first.engine?.engineVersion)
        assertEquals("tesseract-mya", first.engine?.packId)
        assertEquals("mya-42", first.engine?.packVersion)
        assertEquals("NONE", first.engine?.preprocessingVariant)
        assertEquals(ExtractionMethod.OCR, first.engine?.extractionMethod)
        assertEquals("42", first.engine?.extensions?.get("packVersionCode").toString())
        assertTrue(first.engine?.extensions?.get("companionPacks").toString()!!.contains("tesseract-eng"))
        assertEquals(SourceKind.OCR, first.sourceMapping?.sourceKind)
        assertEquals(0, first.sourceMapping?.pageIndex)
        assertEquals(0, first.sourceMapping?.pageIndex)
        assertEquals("Hello", first.sourceMapping?.rawText)
        assertEquals(ExtractionMethod.OCR, first.sourceMapping?.extractionMethod)

        val second = irPage.elements[1]
        assertNull(second.bounds)
        assertNull(second.sourceMapping?.bounds)
        assertEquals(Confidence.Unknown, second.confidence)
        assertEquals("World", second.text?.rawText)

        assertEquals(2, result.report.elementCount)
        assertEquals(2, result.report.mappedElementCount)
        assertEquals(0, result.report.unmappedElementIds.size)
        assertEquals(1, result.report.elementsWithoutBounds)
        assertEquals(1, result.report.elementsWithoutKnownConfidence)
        assertEquals(2, result.report.sourceMappingIndex.byMethod(ExtractionMethod.OCR).count { it.ownerKind == MappingOwnerKind.ELEMENT })
        assertEquals(
            document,
            DocumentIrCodec.decode(DocumentIrCodec.encode(document)),
        )
    }

    @Test
    fun `falls back to one page paragraph without structured blocks and keeps mean confidence there`() {
        val source = page(
            rawText = "Line one\rLine two",
            meanConfidence = OcrConfidence.Reported(0.75f, OcrConfidenceScale.PROBABILITY_0_1),
        )

        val result = NormalizationTestSupport.success(PrintedOcrNormalizer.normalize(source, identity))

        val element = result.document.pages.single().elements.single()
        assertEquals("Line one\nLine two", element.text?.plainText)
        assertEquals("Line one\rLine two", element.text?.rawText)
        assertEquals("Line one\rLine two", element.sourceMapping?.rawText)
        assertNull(element.bounds)
        assertEquals(
            Confidence.Reported(0.75, ConfidenceScale.PROBABILITY_0_1, ConfidenceSource.OCR),
            element.confidence,
        )
        assertEquals(0, result.report.unmappedElementIds.size)
        assertFalse(result.report.diagnostics.isNotEmpty())
    }

    @Test
    fun `empty OCR output creates an explicit empty page without inventing content`() {
        val result = NormalizationTestSupport.success(PrintedOcrNormalizer.normalize(page(""), identity))

        val irPage = result.document.pages.single()
        assertTrue(irPage.elements.isEmpty())
        assertEquals("", irPage.sourceMapping?.rawText)
        assertEquals(0, result.report.elementCount)
    }
}
