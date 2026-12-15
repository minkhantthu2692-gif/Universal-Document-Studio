package com.universaldocumentstudio.app.data.layout

import com.universaldocumentstudio.app.domain.layout.LayoutEngineId
import com.universaldocumentstudio.app.domain.layout.LayoutRect
import com.universaldocumentstudio.app.domain.layout.LayoutRegionCandidate
import com.universaldocumentstudio.app.domain.layout.LayoutRegionClassification
import com.universaldocumentstudio.app.domain.layout.LayoutRegionKind
import com.universaldocumentstudio.app.domain.layout.LayoutRegionZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ProjectionCompositionTest {
    private val classifier = ProjectionRegionClassifier()
    private val resolver = ProjectionReadingOrderResolver()

    @Test
    fun candidateRequiresLinesAndNonNegativeColumnIndex() {
        assertThrows(IllegalArgumentException::class.java) {
            LayoutRegionCandidate(
                bounds = LayoutRect(0, 0, 10, 10),
                lines = emptyList(),
                zone = LayoutRegionZone.BODY,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            LayoutRegionCandidate(
                bounds = LayoutRect(0, 0, 10, 10),
                lines = listOf(LayoutRect(0, 0, 10, 10)),
                zone = LayoutRegionZone.BODY,
                columnIndex = -1,
            )
        }
    }

    @Test
    fun thresholdsValidateClassificationAndTableBounds() {
        val defaults = ProjectionLayoutThresholds()
        assertEquals(0.09, defaults.bodyBandTopFraction, 0.0)
        assertEquals(6, defaults.marginLineGapPx)
        assertEquals(8, defaults.maximumEquationLineCount)
        assertThrows(IllegalArgumentException::class.java) {
            defaults.copy(marginLineGapPx = -1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            defaults.copy(blockGapMultiplier = 0.0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            defaults.copy(minimumBlockGapPx = -1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            defaults.copy(tableRowCenterToleranceLineHeightFraction = 1.1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            defaults.copy(tableMinimumRowGapLineHeightMultiplier = 0.0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            defaults.copy(maximumEquationWidthFraction = 1.1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            defaults.copy(equationCenterToleranceFraction = -0.1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            defaults.copy(equationLineCenterToleranceFraction = 1.1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            defaults.copy(minimumEquationCenteredLineFraction = -0.1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            defaults.copy(maximumEquationLineCount = 0)
        }
    }

    @Test
    fun classifierLabelsMarginsAndUsesEquationPriorWithoutRecognizingMaths() {
        val heading = LayoutRegionCandidate(
            bounds = LayoutRect(200, 50, 800, 90),
            lines = listOf(LayoutRect(200, 50, 800, 90)),
            zone = LayoutRegionZone.TOP_MARGIN,
        )
        val footer = LayoutRegionCandidate(
            bounds = LayoutRect(300, 1300, 700, 1320),
            lines = listOf(LayoutRect(300, 1300, 700, 1320)),
            zone = LayoutRegionZone.BOTTOM_MARGIN,
        )
        val equation = LayoutRegionCandidate(
            bounds = LayoutRect(420, 400, 580, 470),
            lines = listOf(
                LayoutRect(450, 400, 550, 430),
                LayoutRect(420, 440, 580, 470),
            ),
            zone = LayoutRegionZone.BODY,
        )
        val offCenter = LayoutRegionCandidate(
            bounds = LayoutRect(100, 400, 300, 430),
            lines = listOf(LayoutRect(100, 400, 300, 430)),
            zone = LayoutRegionZone.BODY,
        )
        val tooWide = LayoutRegionCandidate(
            bounds = LayoutRect(100, 400, 900, 430),
            lines = listOf(LayoutRect(100, 400, 900, 430)),
            zone = LayoutRegionZone.BODY,
        )
        val leftAligned = LayoutRegionCandidate(
            bounds = LayoutRect(350, 400, 650, 520),
            lines = listOf(
                LayoutRect(350, 400, 450, 420),
                LayoutRect(350, 430, 650, 450),
                LayoutRect(350, 460, 500, 480),
                LayoutRect(350, 490, 450, 510),
            ),
            zone = LayoutRegionZone.BODY,
        )
        val manyLines = LayoutRegionCandidate(
            bounds = LayoutRect(420, 100, 580, 500),
            lines = (0 until 9).map { index ->
                LayoutRect(450, 100 + index * 40, 550, 120 + index * 40)
            },
            zone = LayoutRegionZone.BODY,
        )

        assertEquals(LayoutRegionKind.HEADING, classifier.classify(heading, 1000, 1400))
        assertEquals(LayoutRegionKind.FOOTER, classifier.classify(footer, 1000, 1400))
        assertEquals(LayoutRegionKind.EQUATION, classifier.classify(equation, 1000, 1400))
        assertEquals(LayoutRegionKind.COLUMN, classifier.classify(offCenter, 1000, 1400))
        assertEquals(LayoutRegionKind.COLUMN, classifier.classify(tooWide, 1000, 1400))
        assertEquals(LayoutRegionKind.COLUMN, classifier.classify(leftAligned, 1000, 1400))
        assertEquals(LayoutRegionKind.COLUMN, classifier.classify(manyLines, 1000, 1400))
        assertEquals(LayoutEngineId("projection-region-classifier"), classifier.classifierId)
    }

    @Test
    fun resolverOrdersMarginsBodyColumnsBlocksThenFooter() {
        fun body(column: Int, top: Int, right: Int = 300 + column * 200): LayoutRegionCandidate =
            LayoutRegionCandidate(
                bounds = LayoutRect(50 + column * 250, top, right, top + 30),
                lines = listOf(LayoutRect(50 + column * 250, top, right, top + 30)),
                zone = LayoutRegionZone.BODY,
                columnIndex = column,
            )

        val input = listOf(
            LayoutRegionClassification(body(1, 600), LayoutRegionKind.COLUMN),
            LayoutRegionClassification(
                LayoutRegionCandidate(
                    bounds = LayoutRect(300, 1300, 700, 1320),
                    lines = listOf(LayoutRect(300, 1300, 700, 1320)),
                    zone = LayoutRegionZone.BOTTOM_MARGIN,
                ),
                LayoutRegionKind.FOOTER,
            ),
            LayoutRegionClassification(body(1, 200), LayoutRegionKind.COLUMN),
            LayoutRegionClassification(body(0, 500), LayoutRegionKind.COLUMN),
            LayoutRegionClassification(
                LayoutRegionCandidate(
                    bounds = LayoutRect(200, 50, 800, 90),
                    lines = listOf(LayoutRect(200, 50, 800, 90)),
                    zone = LayoutRegionZone.TOP_MARGIN,
                ),
                LayoutRegionKind.HEADING,
            ),
            LayoutRegionClassification(body(0, 100), LayoutRegionKind.COLUMN),
        )

        assertEquals(listOf(4, 5, 3, 2, 0, 1), resolver.resolve(input))
        assertEquals(emptyList<Int>(), resolver.resolve(emptyList()))
        assertEquals(LayoutEngineId("projection-reading-order"), resolver.resolverId)
    }
}
