package com.universaldocumentstudio.app.domain.handwriting

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class HandwritingRecognitionModelsTest {
    private val checksum = "a".repeat(64)

    private fun source() = HandwritingSourceMapping(0, "line", HandwritingRect(0, 0, 40, 16), checksum)

    @Test
    fun rectAndSourceMappingRejectMalformedBounds() {
        assertEquals(10, HandwritingRect.of(5, 5, 10, 10).width)
        assertThrows(IllegalArgumentException::class.java) { HandwritingRect(-1, 0, 5, 5) }
        assertThrows(IllegalArgumentException::class.java) { HandwritingRect(0, -1, 5, 5) }
        assertThrows(IllegalArgumentException::class.java) { HandwritingRect(0, 0, 0, 5) }
        assertThrows(IllegalArgumentException::class.java) { HandwritingRect(0, 0, 5, 0) }
        assertThrows(IllegalArgumentException::class.java) {
            HandwritingRect.of(Int.MAX_VALUE, 0, 1, 1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            HandwritingSourceMapping(0, "region", HandwritingRect(0, 0, 10, 10), "BAD")
        }
        assertThrows(IllegalArgumentException::class.java) {
            HandwritingSourceMapping(-1, null, HandwritingRect(0, 0, 10, 10), checksum)
        }
        assertThrows(IllegalArgumentException::class.java) {
            HandwritingSourceMapping(0, " ", HandwritingRect(0, 0, 10, 10), checksum)
        }
        assertThrows(IllegalArgumentException::class.java) { HandwritingImageDimensions(0, 10) }
        assertThrows(IllegalArgumentException::class.java) { HandwritingEngineId(" ") }
    }

    @Test
    fun confidenceAndAlternativesStayWithinEngineBounds() {
        val reported = HandwritingConfidence.Reported(0.42f, HandwritingConfidenceScale.PROBABILITY_0_1)
        val alternative = HandwritingAlternative("other", reported)
        assertEquals("other", alternative.text)
        assertThrows(IllegalArgumentException::class.java) {
            HandwritingConfidence.Reported(1.1f, HandwritingConfidenceScale.PROBABILITY_0_1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            HandwritingConfidence.Reported(Float.NaN, HandwritingConfidenceScale.PERCENT_0_100)
        }
        assertThrows(IllegalArgumentException::class.java) {
            HandwritingConfidence.Reported(-1f, HandwritingConfidenceScale.PERCENT_0_100)
        }
        assertThrows(IllegalArgumentException::class.java) { HandwritingAlternative(" ") }
        assertThrows(IllegalArgumentException::class.java) {
            HandwritingAlternative("x".repeat(HandwritingLineResult.MAX_TEXT_LENGTH + 1))
        }
    }

    @Test
    fun lineStatusDistinguishesRecognizedLowConfidenceUnreadableAndUnsupported() {
        val source = source()
        val reported = HandwritingConfidence.Reported(40f, HandwritingConfidenceScale.PERCENT_0_100)
        val recognized = HandwritingLineResult(
            0,
            source,
            HandwritingLineStatus.RECOGNIZED,
            "hello",
            listOf(HandwritingAlternative("helo", HandwritingConfidence.Unknown)),
            reported,
            HandwritingScript.LATIN,
            HandwritingStyle.CURSIVE,
        )
        assertEquals("hello", recognized.text)
        assertEquals(1, recognized.alternatives.size)

        HandwritingLineResult(
            1,
            source,
            HandwritingLineStatus.LOW_CONFIDENCE,
            "hello",
            confidence = reported,
        )
        HandwritingLineResult(
            2,
            source,
            HandwritingLineStatus.UNKNOWN_CONFIDENCE,
            "hello",
        )
        HandwritingLineResult(3, source, HandwritingLineStatus.UNREADABLE)
        HandwritingLineResult(4, source, HandwritingLineStatus.UNSUPPORTED)

        assertThrows(IllegalArgumentException::class.java) {
            HandwritingLineResult(
                0,
                source,
                HandwritingLineStatus.RECOGNIZED,
                "hello",
                confidence = HandwritingConfidence.Unknown,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            HandwritingLineResult(
                0,
                source,
                HandwritingLineStatus.LOW_CONFIDENCE,
                "hello",
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            HandwritingLineResult(
                0,
                source,
                HandwritingLineStatus.UNKNOWN_CONFIDENCE,
                "hello",
                confidence = reported,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            HandwritingLineResult(
                0,
                source,
                HandwritingLineStatus.UNREADABLE,
                "invented",
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            HandwritingLineResult(
                0,
                source,
                HandwritingLineStatus.UNSUPPORTED,
                alternatives = listOf(HandwritingAlternative("guess")),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            HandwritingLineResult(
                0,
                source,
                HandwritingLineStatus.RECOGNIZED,
                " ",
                confidence = reported,
            )
        }
    }

    @Test
    fun outcomesResultsAndLimitsRejectOverCapValues() {
        assertThrows(IllegalArgumentException::class.java) {
            HandwritingRecognitionOutcome.Unsupported(
                HandwritingUnsupportedReason.RECOGNIZER_NOT_IMPLEMENTED,
                "x".repeat(201),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            HandwritingRecognitionOutcome.Failure(
                HandwritingFailureReason.UNKNOWN,
                "x".repeat(201),
            )
        }
        val line = HandwritingLineResult(0, source(), HandwritingLineStatus.UNREADABLE)
        val result = HandwritingRecognitionResult(
            listOf(line),
            HandwritingEngineId("test"),
            "1",
            setOf(HandwritingUnsupportedFeature.CALIBRATED_CONFIDENCE),
        )
        assertEquals(1, result.lines.size)
        assertThrows(IllegalArgumentException::class.java) {
            result.copy(lines = listOf(line, line))
        }
        assertThrows(IllegalArgumentException::class.java) {
            HandwritingRecognitionLimits(maxImageBytes = 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            HandwritingRecognitionLimits(maxDimensionPx = 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            HandwritingRecognitionLimits(minCropEdgePx = 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            HandwritingRecognitionLimits(maxLines = 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            HandwritingRecognitionLimits(maxTextChars = 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            HandwritingRecognitionLimits(maxAlternatives = 0)
        }
    }
}
