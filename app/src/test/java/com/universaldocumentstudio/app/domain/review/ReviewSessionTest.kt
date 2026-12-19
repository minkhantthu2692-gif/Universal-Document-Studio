package com.universaldocumentstudio.app.domain.review

import com.universaldocumentstudio.app.domain.ir.Confidence
import com.universaldocumentstudio.app.domain.ir.ConfidenceScale
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.ProvenanceState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewSessionTest {
    @Test
    fun `confirm records an explicit decision and audit entry`() {
        val session = session(item("a", order = 0))

        val confirmed = session.confirm("a", timestampEpochMillis = 10L)

        val item = confirmed.find("a")!!
        assertEquals(ReviewStatus.CONFIRMED, item.status)
        assertTrue(item.isVerified)
        assertEquals(CorrectionType.CONFIRM, confirmed.history.single().type)
        assertEquals(ProvenanceState.RECOGNIZED, confirmed.history.single().beforeProvenance)
        assertTrue(confirmed.canUndo)
    }

    @Test
    fun `confirm ignores missing content and unloaded items`() {
        val session = session(item("m", order = 0, provenance = ProvenanceState.MISSING))

        assertSame(session, session.confirm("m", timestampEpochMillis = 10L))
        assertSame(session, session.confirm("missing", timestampEpochMillis = 10L))
    }

    @Test
    fun `correctText preserves the engine value and marks user correction`() {
        val session = session(item("a", order = 0))

        val corrected = session.correctText("a", "text", "world", timestampEpochMillis = 20L)

        val field = corrected.find("a")!!.fields.single()
        assertEquals("hello", field.originalValue)
        assertEquals("world", field.currentValue)
        assertEquals(ProvenanceState.USER_CORRECTED, field.provenance)
        val event = corrected.history.single()
        assertEquals(CorrectionType.CORRECT_TEXT, event.type)
        assertEquals("text", event.fieldId)
        assertEquals("hello", event.beforeValue)
        assertEquals("world", event.afterValue)
    }

    @Test
    fun `unchanged or unknown corrections are no-ops`() {
        val session = session(item("a", order = 0))

        assertSame(session, session.correctText("a", "text", "hello", timestampEpochMillis = 20L))
        assertSame(session, session.correctText("a", "unknown", "value", timestampEpochMillis = 20L))
        assertSame(session, session.correctText("missing", "text", "value", timestampEpochMillis = 20L))
    }

    @Test
    fun `marking intentionally missing clears fabricated values`() {
        val session = session(item("a", order = 0))

        val missing = session.markIntentionallyMissing("a", timestampEpochMillis = 30L)

        val item = missing.find("a")!!
        assertEquals(ReviewStatus.INTENTIONALLY_MISSING, item.status)
        assertEquals(ProvenanceState.MISSING, item.provenance)
        assertTrue(item.fields.all { it.currentValue.isEmpty() })
        assertFalse(item.isVerified)
        assertFalse(item.needsAttention())
        assertEquals(1, missing.summary().missing)
    }

    @Test
    fun `reclassification only accepts payload-compatible text roles`() {
        val session = session(item("a", order = 0, type = ElementType.PARAGRAPH))

        val heading = session.reclassify("a", ElementType.HEADING, timestampEpochMillis = 40L)
        assertEquals(ElementType.HEADING, heading.find("a")!!.elementType)

        assertEquals(heading, heading.reclassify("a", ElementType.TABLE, timestampEpochMillis = 41L))
        assertFalse(ReviewElementTypes.canReclassify(ElementType.TABLE, ElementType.PARAGRAPH))
        assertTrue(ReviewElementTypes.canReclassify(ElementType.PARAGRAPH, ElementType.HEADING))
    }

    @Test
    fun `move swaps reading order with the adjacent sibling only`() {
        val session = session(
            item("a", order = 0),
            item("b", order = 1),
            item("c", order = 2),
        )

        val moved = session.move("b", ReviewMoveDirection.UP, timestampEpochMillis = 50L)
        assertEquals(0, moved.find("b")!!.order)
        assertEquals(1, moved.find("a")!!.order)
        assertEquals(CorrectionType.MOVE, moved.history.single().type)

        assertSame(session, session.move("a", ReviewMoveDirection.UP, timestampEpochMillis = 51L))
        assertSame(session, session.move("c", ReviewMoveDirection.DOWN, timestampEpochMillis = 52L))
    }

    @Test
    fun `move never crosses containers`() {
        val session = session(
            item("a", order = 0, container = "one"),
            item("b", order = 0, container = "two"),
        )

        assertSame(session, session.move("a", ReviewMoveDirection.DOWN, timestampEpochMillis = 60L))
    }

    @Test
    fun `excluding from export records a decision and removes review pressure`() {
        val session = session(item("a", order = 0, provenance = ProvenanceState.UNCERTAIN))

        val excluded = session.setExcludedFromExport("a", true, timestampEpochMillis = 70L)

        val item = excluded.find("a")!!
        assertTrue(item.excludedFromExport)
        assertFalse(item.needsAttention())
        assertEquals(1, excluded.summary().excluded)
        assertSame(excluded, excluded.setExcludedFromExport("a", true, timestampEpochMillis = 71L))
    }

    @Test
    fun `undo and redo restore exact field and item state`() {
        val session = session(item("a", order = 0))
            .confirm("a", timestampEpochMillis = 10L)
            .correctText("a", "text", "new", timestampEpochMillis = 20L)

        val undone = session.undo(timestampEpochMillis = 30L)
        assertEquals("hello", undone.find("a")!!.fields.single().currentValue)
        assertEquals(ReviewStatus.CONFIRMED, undone.find("a")!!.status)
        assertEquals(CorrectionType.UNDO, undone.history.last().type)
        assertTrue(undone.canRedo)

        val redone = undone.redo(timestampEpochMillis = 40L)
        assertEquals("new", redone.find("a")!!.fields.single().currentValue)
        assertEquals(CorrectionType.REDO, redone.history.last().type)
        assertTrue(redone.canUndo)
    }

    @Test
    fun `a new correction clears the redo stack`() {
        val undone = session(item("a", order = 0))
            .confirm("a", timestampEpochMillis = 10L)
            .undo(timestampEpochMillis = 20L)
        assertTrue(undone.canRedo)

        val corrected = undone.correctText("a", "text", "new", timestampEpochMillis = 30L)

        assertFalse(corrected.canRedo)
    }

    @Test
    fun `summary separates explicit missing content from unresolved content`() {
        val unresolved = session(
            item("a", order = 0, provenance = ProvenanceState.MISSING),
            item("b", order = 1, provenance = ProvenanceState.INFERRED),
        ).summary()
        assertEquals(2, unresolved.needsReview)
        assertFalse(unresolved.isSafeToExportAsReviewed)

        val resolved = session(
            item("a", order = 0, provenance = ProvenanceState.MISSING),
        ).markIntentionallyMissing("a", timestampEpochMillis = 10L).summary()
        assertEquals(0, resolved.needsReview)
        assertEquals(1, resolved.missing)
        assertTrue(resolved.isSafeToExportAsReviewed)
    }

    @Test
    fun `filters never surface excluded content as needing review`() {
        val session = session(
            item("a", order = 0, provenance = ProvenanceState.UNCERTAIN),
            item("b", order = 1, provenance = ProvenanceState.UNCERTAIN)
                .copy(excludedFromExport = true),
        )

        assertEquals(listOf("a"), session.filtered(ReviewFilter.NEEDS_REVIEW).map { it.id })
        assertEquals(listOf("b"), session.filtered(ReviewFilter.EXCLUDED).map { it.id })
    }

    @Test
    fun `filtered orders missing inferred and low-confidence items before confident content`() {
        val lowConfidence = item("low", order = 1).let { item ->
            item.copy(
                elementConfidence = reported(0.3),
                fields = item.fields.map { it.copy(confidence = reported(0.3)) },
            )
        }
        val session = session(
            item("detected", order = 0, provenance = ProvenanceState.DETECTED),
            lowConfidence,
            item("inferred", order = 2, provenance = ProvenanceState.INFERRED),
            item("missing", order = 3, provenance = ProvenanceState.MISSING),
        )

        assertEquals(
            listOf("missing", "inferred", "low", "detected"),
            session.filtered(ReviewFilter.ALL).map { it.id },
        )
    }

    @Test
    fun `session rejects duplicate reading orders inside one container`() {
        assertThrows(IllegalArgumentException::class.java) {
            session(item("a", order = 0), item("b", order = 0))
        }
    }

    @Test
    fun `missing fields must not carry a current value`() {
        assertThrows(IllegalArgumentException::class.java) {
            ReviewField(
                fieldId = "text",
                originalValue = "invented",
                provenance = ProvenanceState.MISSING,
            )
        }
    }

    private fun session(vararg items: ReviewItem): ReviewSession = ReviewSession(
        sessionId = "session",
        documentId = "document",
        createdAtEpochMillis = 1L,
        items = items.toList(),
    )

    private fun item(
        id: String,
        order: Int,
        container: String = "section",
        type: ElementType = ElementType.PARAGRAPH,
        provenance: ProvenanceState = ProvenanceState.RECOGNIZED,
    ): ReviewItem = ReviewItem(
        id = id,
        containerId = container,
        pageIndex = 0,
        elementType = type,
        label = id,
        provenance = provenance,
        elementConfidence = reported(0.9),
        fields = if (provenance == ProvenanceState.MISSING) {
            emptyList()
        } else {
            listOf(
                ReviewField(
                    fieldId = "text",
                    originalValue = "hello",
                    provenance = provenance,
                    confidence = reported(0.9),
                    isCritical = true,
                ),
            )
        },
        order = order,
    )

    private fun reported(value: Double): Confidence =
        Confidence.Reported(value, ConfidenceScale.PROBABILITY_0_1)
}
