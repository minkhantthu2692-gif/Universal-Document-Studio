package com.universaldocumentstudio.app.domain.math

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MathRecognitionModelsTest {
    private val checksum = "a".repeat(64)

    @Test
    fun mathRectAndSourceMappingValidateBounds() {
        assertEquals(10, MathRect.of(5, 5, 10, 10).width)
        assertThrows(IllegalArgumentException::class.java) { MathRect(-1, 0, 5, 5) }
        assertThrows(IllegalArgumentException::class.java) { MathRect(0, 0, 0, 5) }
        assertThrows(IllegalArgumentException::class.java) {
            MathSourceMapping(0, "region", MathRect(0, 0, 10, 10), "BAD")
        }
        assertThrows(IllegalArgumentException::class.java) {
            MathSourceMapping(-1, null, MathRect(0, 0, 10, 10), checksum)
        }
    }

    @Test
    fun expressionRecognitionOnlyCarriesLatexForRecognizedStatus() {
        val source = MathSourceMapping(0, "eq", MathRect(0, 0, 10, 10), checksum)
        val recognized = MathExpressionResult(
            0,
            source,
            MathExpressionStatus.RECOGNIZED,
            "E = mc^{2}",
        )
        assertEquals("E = mc^{2}", recognized.latex)
        assertEquals(MathConfidence.Unknown, recognized.confidence)
        assertThrows(IllegalArgumentException::class.java) {
            MathExpressionResult(
                0,
                source,
                MathExpressionStatus.UNCERTAIN,
                "invented",
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            MathExpressionResult(
                0,
                source,
                MathExpressionStatus.RECOGNIZED,
                " ",
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            MathExpressionResult(
                0,
                source,
                MathExpressionStatus.RECOGNIZED,
                "x".repeat(MathExpressionResult.MAX_LATEX_LENGTH + 1),
            )
        }
    }

    @Test
    fun confidenceAndOutcomeDetailsAreBbounded() {
        assertThrows(IllegalArgumentException::class.java) {
            MathConfidence.Reported(1.1f, MathConfidenceScale.PROBABILITY_0_1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            MathConfidence.Reported(Float.NaN, MathConfidenceScale.PERCENT_0_100)
        }
        assertThrows(IllegalArgumentException::class.java) {
            MathRecognitionOutcome.Unsupported(
                MathUnsupportedReason.RECOGNIZER_NOT_IMPLEMENTED,
                "x".repeat(201),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            MathRecognitionOutcome.Failure(
                MathFailureReason.UNKNOWN,
                "x".repeat(201),
            )
        }
    }

    @Test
    fun resultAndLimitsValidateIdsAndCaps() {
        val source = MathSourceMapping(0, null, MathRect(0, 0, 10, 10), checksum)
        val expression = MathExpressionResult(0, source, MathExpressionStatus.UNREADABLE)
        val result = MathRecognitionResult(
            listOf(expression),
            MathEngineId("test"),
            "1",
            setOf(MathUnsupportedFeature.SYMBOL_RECOGNITION),
        )
        assertEquals(1, result.expressions.size)
        assertThrows(IllegalArgumentException::class.java) {
            result.copy(expressions = listOf(expression, expression))
        }
        assertThrows(IllegalArgumentException::class.java) { MathRecognitionLimits(maxImageBytes = 0) }
        assertThrows(IllegalArgumentException::class.java) { MathRecognitionLimits(maxDimensionPx = 0) }
        assertThrows(IllegalArgumentException::class.java) { MathRecognitionLimits(maxPixelCount = 0) }
        assertThrows(IllegalArgumentException::class.java) { MathRecognitionLimits(maxExpressions = 0) }
        assertThrows(IllegalArgumentException::class.java) { MathEngineId(" ") }
    }
}
