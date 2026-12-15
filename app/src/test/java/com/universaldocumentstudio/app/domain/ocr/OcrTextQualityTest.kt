package com.universaldocumentstudio.app.domain.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrTextQualityTest {

    @Test
    fun `blank text is unreadable regardless of confidence`() {
        assertEquals(
            OcrTextDisposition.UNREADABLE,
            OcrTextQuality.classify("   \n\t", OcrConfidence.percentOrUnknown(99f)),
        )
        assertEquals(
            OcrTextDisposition.UNREADABLE,
            OcrTextQuality.classify("", OcrConfidence.Unknown),
        )
    }

    @Test
    fun `reported percent below the threshold is low confidence`() {
        assertEquals(
            OcrTextDisposition.LOW_CONFIDENCE,
            OcrTextQuality.classify("မြန်မာ", OcrConfidence.percentOrUnknown(59.9f)),
        )
    }

    @Test
    fun `reported score at or above the threshold is recognized`() {
        assertEquals(
            OcrTextDisposition.RECOGNIZED,
            OcrTextQuality.classify("Hello", OcrConfidence.percentOrUnknown(60f)),
        )
        assertEquals(
            OcrTextDisposition.RECOGNIZED,
            OcrTextQuality.classify("Hello", OcrConfidence.percentOrUnknown(95f), 90f),
        )
    }

    @Test
    fun `probability scale is converted before comparison`() {
        assertEquals(
            OcrTextDisposition.LOW_CONFIDENCE,
            OcrTextQuality.classify(
                "text",
                OcrConfidence.Reported(0.5f, OcrConfidenceScale.PROBABILITY_0_1),
            ),
        )
        assertEquals(
            OcrTextDisposition.RECOGNIZED,
            OcrTextQuality.classify(
                "text",
                OcrConfidence.Reported(0.8f, OcrConfidenceScale.PROBABILITY_0_1),
            ),
        )
    }

    @Test
    fun `unknown confidence is distinct from low and recognized`() {
        assertEquals(
            OcrTextDisposition.UNKNOWN_CONFIDENCE,
            OcrTextQuality.classify("text", OcrConfidence.Unknown),
        )
    }

    @Test
    fun `word and block overloads use their own confidence`() {
        assertEquals(
            OcrTextDisposition.LOW_CONFIDENCE,
            OcrTextQuality.classify(OcrWord("word", null, OcrConfidence.percentOrUnknown(10f))),
        )
        assertEquals(
            OcrTextDisposition.RECOGNIZED,
            OcrTextQuality.classify(OcrTextBlock("block", null, OcrConfidence.percentOrUnknown(90f))),
        )
    }

    @Test
    fun `invalid threshold is rejected`() {
        assertIllegalArgument { OcrTextQuality.classify("x", OcrConfidence.Unknown, -1f) }
        assertIllegalArgument { OcrTextQuality.classify("x", OcrConfidence.Unknown, 101f) }
        assertIllegalArgument {
            OcrTextQuality.classify("x", OcrConfidence.Unknown, Float.NaN)
        }
    }

    @Test
    fun `page helpers surface low confidence words and blank pages`() {
        val page = page(
            rawText = "အမည် low",
            words = listOf(
                OcrWord("အမည်", null, OcrConfidence.percentOrUnknown(90f)),
                OcrWord("low", null, OcrConfidence.percentOrUnknown(20f)),
            ),
        )
        assertEquals(listOf("low"), OcrTextQuality.lowConfidenceWords(page).map { it.text })
        assertFalse(OcrTextQuality.isUnreadable(page))

        val blank = page(rawText = "  ", words = emptyList())
        assertTrue(OcrTextQuality.isUnreadable(blank))
    }

    private fun page(rawText: String, words: List<OcrWord>) = PrintedOcrPage(
        rawText = rawText,
        normalizedText = normalizeOcrText(rawText),
        words = words,
        blocks = emptyList(),
        meanConfidence = OcrConfidence.Unknown,
        engine = OcrEngineId("test"),
        engineVersion = null,
        packId = OcrPackId("tesseract-mya"),
        packVersionCode = 1,
        packVersionLabel = "1",
        preprocessing = OcrPreprocessingVariant.NONE,
        imageWidthPx = 10,
        imageHeightPx = 10,
    )

    private fun assertIllegalArgument(block: () -> Unit) {
        try {
            block()
        } catch (expected: IllegalArgumentException) {
            return
        }
        throw AssertionError("Expected IllegalArgumentException")
    }
}
