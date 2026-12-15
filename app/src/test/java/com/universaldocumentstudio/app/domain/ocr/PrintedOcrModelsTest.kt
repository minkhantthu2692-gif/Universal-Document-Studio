package com.universaldocumentstudio.app.domain.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PrintedOcrModelsTest {

    @Test
    fun normalizeUnifiesLineEndingsAndPreservesOtherCharacters() {
        val raw = "Line one\r\nLine two\rLine three\n\u200B\u1031\u102C\u103A\tend "
        assertEquals(
            "Line one\nLine two\nLine three\n\u200B\u1031\u102C\u103A\tend ",
            normalizeOcrText(raw),
        )
    }

    @Test
    fun normalizePreservesEmptyAndLoneNewlines() {
        assertEquals("", normalizeOcrText(""))
        assertEquals("\n\n", normalizeOcrText("\r\n\r\n"))
    }

    @Test
    fun pixelRectValidatesAndComputesSize() {
        val rect = OcrPixelRect(left = 2, top = 3, right = 12, bottom = 9)
        assertEquals(10, rect.width)
        assertEquals(6, rect.height)
        assertIllegalArgument { OcrPixelRect(5, 0, 5, 1) }
        assertIllegalArgument { OcrPixelRect(0, 5, 1, 5) }
        assertIllegalArgument { OcrPixelRect(-1, 0, 1, 1) }
    }

    @Test
    fun reportedConfidenceEnforcesItsScale() {
        assertEquals(
            OcrConfidence.Reported(0.5f, OcrConfidenceScale.PROBABILITY_0_1),
            OcrConfidence.Reported(0.5f, OcrConfidenceScale.PROBABILITY_0_1),
        )
        assertIllegalArgument { OcrConfidence.Reported(1.5f, OcrConfidenceScale.PROBABILITY_0_1) }
        assertIllegalArgument { OcrConfidence.Reported(101f, OcrConfidenceScale.PERCENT_0_100) }
        assertIllegalArgument { OcrConfidence.Reported(Float.NaN, OcrConfidenceScale.PERCENT_0_100) }
    }

    @Test
    fun percentOrUnknownRejectsOutOfRangeScores() {
        assertEquals(
            OcrConfidence.Reported(93f, OcrConfidenceScale.PERCENT_0_100),
            OcrConfidence.percentOrUnknown(93f),
        )
        assertEquals(OcrConfidence.Unknown, OcrConfidence.percentOrUnknown(-1f))
        assertEquals(OcrConfidence.Unknown, OcrConfidence.percentOrUnknown(101f))
        assertEquals(OcrConfidence.Unknown, OcrConfidence.percentOrUnknown(Float.POSITIVE_INFINITY))
    }

    @Test
    fun wordAndBlockRejectEmptyText() {
        assertIllegalArgument { OcrWord("", null) }
        assertIllegalArgument { OcrTextBlock("", null) }
        assertEquals("hi", OcrWord("hi", null).text)
        assertEquals("hi", OcrTextBlock("hi", OcrPixelRect(0, 0, 1, 1)).text)
    }

    @Test
    fun pageRequiresDerivedNormalizedText() {
        val page = samplePage(rawText = "a\r\nb", maxWidth = 10)
        assertEquals("a\nb", page.normalizedText)
        assertIllegalArgument { samplePage(rawText = "a\r\nb", maxWidth = 10, normalized = "raw") }
    }

    @Test
    fun pageRequiresPositiveDimensionsAndVersion() {
        assertIllegalArgument { samplePage(rawText = "x", maxWidth = 0) }
        assertIllegalArgument { samplePage(rawText = "x", maxWidth = 10, packVersionCode = 0) }
    }

    @Test
    fun limitsRejectNonPositiveValues() {
        assertIllegalArgument { OcrRecognitionLimits(maxImageBytes = 0) }
        assertIllegalArgument { OcrRecognitionLimits(maxDimensionPx = 0) }
        assertIllegalArgument { OcrRecognitionLimits(maxPixelCount = 0) }
        assertIllegalArgument { OcrRecognitionLimits(maxOutputChars = 0) }
        assertTrue(OcrRecognitionLimits().maxOutputChars > 0)
    }

    @Test
    fun pageRecordsCompanionPackProvenance() {
        val reference = OcrPackReference(OcrPackId("tesseract-eng"), versionCode = 2, versionLabel = "2")
        val page = samplePage(rawText = "x", maxWidth = 10)
            .copy(companionPacks = listOf(reference))
        assertEquals(listOf(reference), page.companionPacks)
        assertEquals(emptyList<OcrPackReference>(), samplePage(rawText = "x", maxWidth = 10).companionPacks)
    }

    @Test
    fun packReferenceRejectsInvalidVersion() {
        assertIllegalArgument { OcrPackReference(OcrPackId("tesseract-eng"), versionCode = 0, versionLabel = "1") }
        assertIllegalArgument { OcrPackReference(OcrPackId("tesseract-eng"), versionCode = 1, versionLabel = " ") }
    }

    private fun samplePage(
        rawText: String,
        maxWidth: Int,
        normalized: String = normalizeOcrText(rawText),
        packVersionCode: Long = 1L,
    ) = PrintedOcrPage(
        rawText = rawText,
        normalizedText = normalized,
        words = emptyList(),
        blocks = emptyList(),
        meanConfidence = OcrConfidence.Unknown,
        engine = OcrEngineId("test"),
        engineVersion = null,
        packId = OcrPackId("test-pack"),
        packVersionCode = packVersionCode,
        packVersionLabel = "1",
        preprocessing = OcrPreprocessingVariant.NONE,
        imageWidthPx = maxWidth,
        imageHeightPx = 10,
    )
}

private fun assertIllegalArgument(block: () -> Unit) {
    try {
        block()
    } catch (expected: IllegalArgumentException) {
        return
    }
    throw AssertionError("Expected IllegalArgumentException")
}
