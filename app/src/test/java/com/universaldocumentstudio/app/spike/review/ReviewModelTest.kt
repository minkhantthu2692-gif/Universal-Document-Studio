package com.universaldocumentstudio.app.spike.review

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewModelTest {

    private val sample = ReviewSampleData.session()

    @Test
    fun `uncertain content is not verified until an explicit decision`() {
        val item = sample.find("item-handwriting")!!

        assertFalse(item.isVerified)
        assertTrue(item.needsAttention())

        val confirmed = sample.confirm("item-handwriting").find("item-handwriting")!!

        assertTrue(confirmed.isVerified)
        assertFalse(confirmed.needsAttention())
    }

    @Test
    fun `confirm records an audit entry without changing provenance or value`() {
        val item = sample.find("item-body")!!
        val confirmed = sample.confirm("item-body")

        val event = confirmed.history.single()
        val updated = confirmed.find("item-body")!!

        assertEquals(ReviewStatus.CONFIRMED, updated.status)
        assertEquals(CorrectionType.CONFIRM, event.type)
        assertEquals(item.provenance, event.beforeProvenance)
        assertEquals(item.provenance, event.afterProvenance)
        assertEquals(item.primaryField.currentValue, event.beforeValue)
        assertEquals(item.primaryField.currentValue, event.afterValue)
        assertEquals(1, event.sequence)
    }

    @Test
    fun `correction transitions provenance to user corrected and keeps original value`() {
        val corrected = sample.correctText(
            itemId = "item-body",
            fieldId = "text",
            newValue = "Total revenue increased by 12 percent in Q3.",
        )
        val item = corrected.find("item-body")!!
        val field = item.primaryField
        val event = corrected.history.single()

        assertEquals(ProvenanceState.USER_CORRECTED, item.provenance)
        assertEquals(ReviewStatus.CORRECTED, item.status)
        assertEquals(ProvenanceState.USER_CORRECTED, field.provenance)
        assertEquals("Total revenue increased by 12 percent in Q3.", field.currentValue)
        assertEquals("Total revenue increased by 12% in Q3.", field.originalValue)
        assertTrue(item.isVerified)
        assertEquals(CorrectionType.CORRECT_TEXT, event.type)
        assertEquals("Total revenue increased by 12% in Q3.", event.beforeValue)
        assertEquals("Total revenue increased by 12 percent in Q3.", event.afterValue)
    }

    @Test
    fun `marking missing clears the candidate but preserves it in history`() {
        val marked = sample.markIntentionallyMissing("item-handwriting")
        val item = marked.find("item-handwriting")!!
        val field = item.primaryField
        val event = marked.history.single()

        assertEquals(ProvenanceState.MISSING, item.provenance)
        assertEquals(ReviewStatus.INTENTIONALLY_MISSING, item.status)
        assertEquals(ProvenanceState.MISSING, field.provenance)
        assertEquals("", field.currentValue)
        assertEquals("Approved by A. Tan", field.originalValue)
        assertFalse(item.isVerified)
        assertFalse(item.needsAttention())
        assertEquals(CorrectionType.MARK_INTENTIONALLY_MISSING, event.type)
        assertEquals("Approved by A. Tan", event.beforeValue)
        assertEquals("", event.afterValue)
    }

    @Test
    fun `missing content cannot carry a fabricated value`() {
        assertThrows(IllegalArgumentException::class.java) {
            ReviewField(
                fieldId = "latex",
                originalValue = "",
                currentValue = "x = 1",
                provenance = ProvenanceState.MISSING,
                isCritical = true,
            )
        }
    }

    @Test
    fun `missing and uncertain content are counted separately`() {
        val summary = sample.summary()

        assertEquals(1, summary.missing)
        assertEquals(1, summary.uncertain)
        assertEquals(1, summary.inferred)
        assertEquals(2, summary.lowConfidence)
        assertEquals(2, summary.unreportedConfidence)
    }

    @Test
    fun `low confidence filter excludes items that are merely unreported`() {
        val ids = sample.filtered(ReviewFilter.LOW_CONFIDENCE).map { it.id }.toSet()

        assertEquals(setOf("item-body", "item-handwriting"), ids)
    }

    @Test
    fun `unknown confidence stays explicit and never becomes zero`() {
        assertFalse(Confidence.Unknown.isKnown)
        assertNull(Confidence.Unknown.normalized)

        val hasCandidate = Confidence.Reported(0.0, ConfidenceScale.PROBABILITY_0_1)
        assertTrue(hasCandidate.isKnown)
        assertEquals(0.0, hasCandidate.normalized!!, 0.0)
    }

    @Test
    fun `percent and logit scales normalize only when comparable`() {
        val percent = Confidence.Reported(58.0, ConfidenceScale.PERCENT_0_100)
        val logit = Confidence.Reported(3.2, ConfidenceScale.LOGIT_UNBOUNDED)

        assertEquals(0.58, percent.normalized!!, 1e-9)
        assertNull(logit.normalized)
    }

    @Test
    fun `probability confidence outside range is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            Confidence.Reported(1.5, ConfidenceScale.PROBABILITY_0_1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            Confidence.Reported(120.0, ConfidenceScale.PERCENT_0_100)
        }
    }

    @Test
    fun `aggregation stays unknown when a critical field has no confidence`() {
        val summary = ConfidenceAggregator.summarize(sample.find("item-table-cell")!!)

        assertEquals(Confidence.Unknown, summary.worstCritical)
        assertEquals(1, summary.unknownOrNonComparableCount)
        assertNull(summary.meanReportedNormalized)
        assertTrue(summary.flaggedLowConfidence)
        assertFalse(summary.isTrustworthy)
    }

    @Test
    fun `aggregation uses the worst critical value and cannot hide a low field`() {
        val item = ReviewItem(
            id = "item-mixed-confidence",
            pageIndex = 0,
            kind = ContentKind.PARAGRAPH,
            label = "Mixed confidence (test)",
            provenance = ProvenanceState.RECOGNIZED,
            elementConfidence = Confidence.Reported(0.95, ConfidenceScale.PROBABILITY_0_1),
            fields = listOf(
                ReviewField(
                    fieldId = "text",
                    originalValue = "a",
                    provenance = ProvenanceState.RECOGNIZED,
                    confidence = Confidence.Reported(0.95, ConfidenceScale.PROBABILITY_0_1),
                    isCritical = true,
                ),
                ReviewField(
                    fieldId = "value",
                    originalValue = "b",
                    provenance = ProvenanceState.RECOGNIZED,
                    confidence = Confidence.Reported(0.20, ConfidenceScale.PROBABILITY_0_1),
                    isCritical = true,
                ),
            ),
        )

        val summary = ConfidenceAggregator.summarize(item)

        assertEquals(0.20, summary.worstCritical.normalized!!, 1e-9)
        assertEquals(0.575, summary.meanReportedNormalized!!, 1e-9)
        assertTrue(summary.flaggedLowConfidence)
        assertFalse(summary.isTrustworthy)
    }

    @Test
    fun `non-comparable logit confidence is flagged for review`() {
        val summary = ConfidenceAggregator.summarize(sample.find("item-footer")!!)

        assertEquals(Confidence.Unknown, summary.worstCritical)
        assertEquals(1, summary.unknownOrNonComparableCount)
        assertTrue(summary.flaggedLowConfidence)
    }

    @Test
    fun `review order puts risky unresolved content first`() {
        val ordered = sample.filtered(ReviewFilter.ALL).map { it.id }

        assertEquals(
            listOf(
                "item-equation",
                "item-handwriting",
                "item-table-cell",
                "item-body",
                "item-footer",
                "item-title",
            ),
            ordered,
        )
    }

    @Test
    fun `filters select only the requested provenance`() {
        assertEquals(listOf("item-equation"), sample.filtered(ReviewFilter.MISSING).map { it.id })
        assertEquals(listOf("item-handwriting"), sample.filtered(ReviewFilter.UNCERTAIN).map { it.id })
        assertEquals(listOf("item-table-cell"), sample.filtered(ReviewFilter.INFERRED).map { it.id })
    }

    @Test
    fun `unresolved critical content blocks a reviewed export state`() {
        val initial = sample.summary()
        assertFalse(initial.isSafeToExportAsReviewed)
        assertTrue(initial.criticalUnresolved > 0)

        val resolved = sample
            .confirm("item-body")
            .confirm("item-table-cell")
            .confirm("item-handwriting")
            .confirm("item-footer")
            .markIntentionallyMissing("item-equation")
        val summary = resolved.summary()

        assertEquals(0, summary.needsReview)
        assertEquals(0, summary.criticalUnresolved)
        assertTrue(summary.isSafeToExportAsReviewed)
    }

    @Test
    fun `repeating a missing decision does not duplicate the audit entry`() {
        val once = sample.markIntentionallyMissing("item-equation")
        val twice = once.markIntentionallyMissing("item-equation")

        assertEquals(1, once.history.size)
        assertEquals(once, twice)
    }

    @Test
    fun `session with corrections and history survives a JSON round trip`() {
        val session = sample
            .confirm("item-body")
            .correctText("item-handwriting", "text", "Approved by A. Tan (verified)")
            .markIntentionallyMissing("item-equation")

        val decoded = ReviewCodec.decode(ReviewCodec.encode(session))

        assertEquals(session, decoded)
        assertEquals(3, decoded.history.size)
        assertEquals(ProvenanceState.USER_CORRECTED, decoded.find("item-handwriting")!!.provenance)
        assertEquals(ProvenanceState.MISSING, decoded.find("item-equation")!!.provenance)
    }

    @Test
    fun `unknown confidence survives a JSON round trip`() {
        val decoded = ReviewCodec.decode(ReviewCodec.encode(sample))
        val title = decoded.find("item-title")!!

        assertEquals(Confidence.Unknown, title.elementConfidence)
    }
}
