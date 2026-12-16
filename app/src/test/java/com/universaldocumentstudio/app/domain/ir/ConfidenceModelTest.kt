package com.universaldocumentstudio.app.domain.ir

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfidenceModelTest {
    @Test
    fun `explicit unknown is not a reported zero`() {
        assertFalse(Confidence.Unknown.isKnown)
        assertNull(Confidence.Unknown.normalizedProbability)

        val reportedZero = Confidence.Reported(0.0, ConfidenceScale.PROBABILITY_0_1)
        assertTrue(reportedZero.isKnown)
        assertEquals(0.0, reportedZero.normalizedProbability!!, 0.0)
        assertTrue(Confidence.Unknown != reportedZero)
    }

    @Test
    fun `reported confidence validates finite and scale bounds`() {
        assertThrows(IllegalArgumentException::class.java) {
            Confidence.Reported(-0.01, ConfidenceScale.PROBABILITY_0_1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            Confidence.Reported(1.01, ConfidenceScale.PROBABILITY_0_1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            Confidence.Reported(100.1, ConfidenceScale.PERCENT_0_100)
        }
        assertThrows(IllegalArgumentException::class.java) {
            Confidence.Reported(Double.NaN, ConfidenceScale.PROBABILITY_0_1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            Confidence.Reported(Double.POSITIVE_INFINITY, ConfidenceScale.PERCENT_0_100)
        }

        assertEquals(
            0.5,
            Confidence.Reported(50.0, ConfidenceScale.PERCENT_0_100).normalizedProbability!!,
            0.0,
        )
        assertNull(
            Confidence.Reported(3.0, ConfidenceScale.LOGIT_UNBOUNDED).normalizedProbability,
        )
    }

    @Test
    fun `unknown confidence survives serialization`() {
        val element = paragraph(id = "unknown").copy(confidence = Confidence.Unknown)

        val decoded = DocumentIrCodec.decode(DocumentIrCodec.encode(document(element)))

        assertEquals(Confidence.Unknown, decoded.sections.single().elements.single().confidence)
    }

    @Test
    fun `per field and engine provenance survive serialization`() {
        val fixture = DocumentIrTestFixtures.sampleDocument()

        val decoded = DocumentIrCodec.decode(DocumentIrCodec.encode(fixture))

        val element = decoded.sections.single().elements.first()
        assertEquals(ProvenanceState.RECOGNIZED, element.provenance)
        assertEquals("synthetic-ocr", element.engine?.engineId)
        assertEquals(ExtractionMethod.OCR, element.engine?.extractionMethod)
        assertEquals(2, element.fieldConfidences.size)
        assertEquals(Confidence.Unknown, element.fieldConfidences[1].confidence)
        assertEquals(fixture, decoded)
    }

    @Test
    fun `a strong field cannot hide a critical low confidence field`() {
        val fields = listOf(
            ConfidenceField(
                fieldId = "value",
                confidence = Confidence.Reported(0.20, ConfidenceScale.PROBABILITY_0_1),
                isCritical = true,
            ),
            ConfidenceField(
                fieldId = "text",
                confidence = Confidence.Reported(0.99, ConfidenceScale.PROBABILITY_0_1),
            ),
        )

        val summary = ConfidenceAggregator.aggregate(elementConfidence = null, fields = fields)

        assertEquals(0.20, (summary.worstCritical as Confidence.Reported).value, 0.0)
        assertEquals(1, summary.reportedCount)
        assertTrue(summary.hasReportedLowConfidence)
        assertTrue(summary.flaggedLowConfidence)
        assertFalse(summary.isTrustworthy)
    }

    @Test
    fun `unknown critical field propagates unknown and flags review`() {
        val fields = listOf(
            ConfidenceField("value", Confidence.Unknown, isCritical = true),
            ConfidenceField("text", Confidence.Reported(0.99, ConfidenceScale.PROBABILITY_0_1)),
        )

        val summary = ConfidenceAggregator.aggregate(elementConfidence = null, fields = fields)

        assertEquals(Confidence.Unknown, summary.worstCritical)
        assertEquals(1, summary.unknownOrNonComparableCount)
        assertNull(summary.meanReportedNormalized)
        assertTrue(summary.flaggedLowConfidence)
    }

    @Test
    fun `incomparable logit critical field propagates unknown`() {
        val fields = listOf(
            ConfidenceField(
                "value",
                Confidence.Reported(3.5, ConfidenceScale.LOGIT_UNBOUNDED),
                isCritical = true,
            ),
            ConfidenceField("text", Confidence.Reported(0.99, ConfidenceScale.PROBABILITY_0_1)),
        )

        val summary = ConfidenceAggregator.aggregate(elementConfidence = null, fields = fields)

        assertEquals(Confidence.Unknown, summary.worstCritical)
        assertEquals(1, summary.unknownOrNonComparableCount)
        assertTrue(summary.flaggedLowConfidence)
    }

    @Test
    fun `comparable percent and probability values aggregate`() {
        val fields = listOf(
            ConfidenceField("a", Confidence.Reported(80.0, ConfidenceScale.PERCENT_0_100)),
            ConfidenceField("b", Confidence.Reported(0.90, ConfidenceScale.PROBABILITY_0_1)),
        )

        val summary = ConfidenceAggregator.aggregate(elementConfidence = null, fields = fields)

        assertEquals(0.80, (summary.worstCritical as Confidence.Reported).value, 0.0)
        assertEquals(0.85, summary.meanReportedNormalized!!, 1e-9)
        assertTrue(summary.isTrustworthy)
    }

    @Test
    fun `element confidence is used when no fields are present`() {
        val summary = ConfidenceAggregator.aggregate(
            elementConfidence = Confidence.Reported(0.9, ConfidenceScale.PROBABILITY_0_1),
        )

        assertEquals(0.9, (summary.worstCritical as Confidence.Reported).value, 0.0)
        assertTrue(summary.isTrustworthy)
    }

    @Test
    fun `absent evidence aggregates to explicit unknown`() {
        val summary = ConfidenceAggregator.aggregate(elementConfidence = null, fields = emptyList())

        assertEquals(Confidence.Unknown, summary.worstCritical)
        assertEquals(1, summary.unknownOrNonComparableCount)
        assertTrue(summary.flaggedLowConfidence)
    }

    @Test
    fun `legacy numeric confidence migrates to a reported probability`() {
        val decoded = DocumentIrCodec.decode(
            legacyDocument(
                """
                "confidence":{"score":0.8,"source":"OCR"}
                """.trimIndent(),
            ),
        )

        assertEquals(IR_SCHEMA_VERSION, decoded.schemaVersion)
        val element = decoded.sections.single().elements.single()
        assertEquals(
            Confidence.Reported(0.8, ConfidenceScale.PROBABILITY_0_1, ConfidenceSource.OCR),
            element.confidence,
        )
    }

    @Test
    fun `legacy nested cell confidence migrates`() {
        val decoded = DocumentIrCodec.decode(
            """
            {
              "schemaVersion": 1,
              "documentId": "doc-1",
              "sourceInfo": {"sourceType": "PDF"},
              "revisionInfo": {"revisionId": "rev-1", "createdAtEpochMillis": 1},
              "sections": [
                {"id": "s1", "elements": [
                  {"id": "t1", "type": "table", "table": {
                    "rows": [{"cells": [
                      {"id": "c1", "confidence": {"score": 0.7, "source": "LAYOUT"},
                       "text": {"plainText": "cell"}}
                    ]}]
                  }}
                ]}
              ]
            }
            """.trimIndent(),
        )

        val cell = decoded.sections.single().elements.single().table!!.rows.single().cells.single()
        assertEquals(
            Confidence.Reported(0.7, ConfidenceScale.PROBABILITY_0_1, ConfidenceSource.LAYOUT),
            cell.confidence,
        )
    }

    @Test
    fun `invalid legacy confidence becomes unknown instead of fabricated`() {
        val outOfRange = DocumentIrCodec.decode(
            legacyDocument(""""confidence":{"score":1.5,"source":"OCR"}"""),
        )
        assertEquals(
            Confidence.Unknown,
            outOfRange.sections.single().elements.single().confidence,
        )

        val missingScore = DocumentIrCodec.decode(
            legacyDocument(""""confidence":{"source":"OCR"}"""),
        )
        assertEquals(
            Confidence.Unknown,
            missingScore.sections.single().elements.single().confidence,
        )

        val stringScore = DocumentIrCodec.decode(
            legacyDocument(""""confidence":{"score":"0.8","source":"OCR"}"""),
        )
        assertEquals(
            Confidence.Unknown,
            stringScore.sections.single().elements.single().confidence,
        )
    }

    @Test
    fun `legacy document without confidence decodes without inventing a value`() {
        val decoded = DocumentIrCodec.decode(legacyDocument(confidenceField = null))

        assertNull(decoded.sections.single().elements.single().confidence)
    }

    private fun document(vararg elements: DocumentElement): DocumentIr =
        DocumentIrTestFixtures.sampleDocument().copy(
            sections = listOf(Section(id = "section", order = 0, elements = elements.toList())),
            pages = emptyList(),
            uncertaintyRegions = emptyList(),
        )

    private fun paragraph(id: String): DocumentElement = DocumentElement(
        id = id,
        type = ElementType.PARAGRAPH,
        text = TextPayload(plainText = "text"),
    )

    private fun legacyDocument(confidenceField: String?): String = buildString {
        append(
            """
            {
              "schemaVersion": 1,
              "documentId": "doc-1",
              "sourceInfo": {"sourceType": "PDF"},
              "revisionInfo": {"revisionId": "rev-1", "createdAtEpochMillis": 1},
              "sections": [
                {"id": "s1", "elements": [
                  {"id": "e1", "type": "paragraph",
            """.trimIndent(),
        )
        if (confidenceField != null) {
            append(confidenceField)
            append(",")
        }
        append(
            """
                   "text": {"plainText": "hello"}}
                ]}
              ]
            }
            """.trimIndent(),
        )
    }
}
