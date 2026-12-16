package com.universaldocumentstudio.app.domain.review

import com.universaldocumentstudio.app.domain.ir.AnnotationPayload
import com.universaldocumentstudio.app.domain.ir.Bounds
import com.universaldocumentstudio.app.domain.ir.ChartPayload
import com.universaldocumentstudio.app.domain.ir.Confidence
import com.universaldocumentstudio.app.domain.ir.ConfidenceScale
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.EquationPayload
import com.universaldocumentstudio.app.domain.ir.ImagePayload
import com.universaldocumentstudio.app.domain.ir.Page
import com.universaldocumentstudio.app.domain.ir.PageSize
import com.universaldocumentstudio.app.domain.ir.ProvenanceState
import com.universaldocumentstudio.app.domain.ir.RevisionInfo
import com.universaldocumentstudio.app.domain.ir.Section
import com.universaldocumentstudio.app.domain.ir.SourceInfo
import com.universaldocumentstudio.app.domain.ir.SourceMapping
import com.universaldocumentstudio.app.domain.ir.TableCell
import com.universaldocumentstudio.app.domain.ir.TablePayload
import com.universaldocumentstudio.app.domain.ir.TableRow
import com.universaldocumentstudio.app.domain.ir.TextPayload
import com.universaldocumentstudio.app.domain.ir.UncertaintyRegion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentIrReviewTest {
    @Test
    fun `createSession maps section and page content with stable order`() {
        val document = document(
            sections = listOf(
                Section(
                    id = "s1",
                    elements = listOf(
                        textElement("e1", "alpha"),
                        textElement("e2", "beta"),
                    ),
                ),
            ),
            pages = listOf(page("p1", listOf(textElement("e3", "gamma")))),
        )

        val session = DocumentIrReviewer.createSession(document, timestampEpochMillis = 5L)

        assertEquals(listOf("e1", "e2", "e3"), session.items.map { it.id })
        assertEquals("s1", session.find("e1")!!.containerId)
        assertEquals(0, session.find("e1")!!.order)
        assertEquals(1, session.find("e2")!!.order)
        assertEquals("p1", session.find("e3")!!.containerId)
        assertEquals(0, session.find("e3")!!.order)
        assertEquals("alpha", session.find("e1")!!.fields.single().originalValue)
    }

    @Test
    fun `table cells become addressable fields and header cells stay critical`() {
        val table = DocumentElement(
            id = "t1",
            type = ElementType.TABLE,
            provenance = ProvenanceState.RECOGNIZED,
            confidence = reported(0.9),
            table = TablePayload(
                rows = listOf(
                    TableRow(
                        cells = listOf(cell("c00", "Name"), cell("c01", "Amount")),
                        isHeader = true,
                    ),
                    TableRow(cells = listOf(cell("c10", "Rent"), cell("c11", "100"))),
                ),
            ),
        )
        val session = DocumentIrReviewer.createSession(
            document(pages = listOf(page("p1", listOf(table)))),
            timestampEpochMillis = 5L,
        )

        val item = session.find("t1")!!
        assertEquals(
            listOf("cell-0-0", "cell-0-1", "cell-1-0", "cell-1-1"),
            item.fields.map { it.fieldId },
        )
        assertTrue(item.fields.filter { it.fieldId.startsWith("cell-0-") }.all { it.isCritical })
        assertFalse(item.fields.first { it.fieldId == "cell-1-0" }.isCritical)
    }

    @Test
    fun `payload fields are mapped without inventing values`() {
        val elements = listOf(
            DocumentElement(
                id = "eq",
                type = ElementType.EQUATION,
                provenance = ProvenanceState.RECOGNIZED,
                equation = EquationPayload(latex = "x^2", plainText = "x squared"),
            ),
            DocumentElement(
                id = "img",
                type = ElementType.IMAGE,
                provenance = ProvenanceState.RECOGNIZED,
                image = ImagePayload(assetId = "asset-1", altText = "A diagram"),
            ),
            DocumentElement(
                id = "note",
                type = ElementType.NOTE,
                provenance = ProvenanceState.RECOGNIZED,
                annotation = AnnotationPayload(text = "Check this"),
            ),
            DocumentElement(
                id = "chart",
                type = ElementType.CHART,
                provenance = ProvenanceState.RECOGNIZED,
                chart = ChartPayload(title = "Revenue"),
            ),
        )
        val session = DocumentIrReviewer.createSession(
            document(pages = listOf(page("p1", elements))),
            timestampEpochMillis = 5L,
        )

        assertEquals(
            mapOf(
                "latex" to "x^2",
                "plain-text" to "x squared",
            ),
            session.find("eq")!!.fields.associate { it.fieldId to it.originalValue },
        )
        assertEquals("A diagram", session.find("img")!!.fields.single().originalValue)
        assertEquals("Check this", session.find("note")!!.fields.single().originalValue)
        assertEquals("Revenue", session.find("chart")!!.fields.single().originalValue)
    }

    @Test
    fun `linked uncertainty regions attach to their element`() {
        val document = document(
            sections = listOf(Section(id = "s1", elements = listOf(textElement("e1", "alpha")))),
            regions = listOf(
                UncertaintyRegion(id = "r1", elementId = "e1", provenance = ProvenanceState.UNCERTAIN),
            ),
        )

        val session = DocumentIrReviewer.createSession(document, timestampEpochMillis = 5L)

        assertEquals(listOf("r1"), session.find("e1")!!.uncertaintyRegionIds)
        assertEquals(1, session.items.size)
    }

    @Test
    fun `standalone uncertainty regions become content-free pseudo items`() {
        val document = document(
            regions = listOf(
                UncertaintyRegion(
                    id = "r1",
                    provenance = ProvenanceState.UNCERTAIN,
                    sourceMapping = SourceMapping(pageIndex = 2, bounds = Bounds(1.0, 2.0, 3.0, 4.0)),
                    note = "Smudged area",
                ),
            ),
        )

        val session = DocumentIrReviewer.createSession(document, timestampEpochMillis = 5L)

        val region = session.find(DocumentIrReviewer.regionItemId("r1"))!!
        assertEquals(DocumentIrReviewer.REGION_CONTAINER, region.containerId)
        assertEquals(2, region.pageIndex)
        assertEquals("Smudged area", region.label)
        assertTrue(region.fields.isEmpty())
        assertTrue(region.needsAttention())
    }

    @Test
    fun `applying a text correction updates a copy and leaves the source unchanged`() {
        val document = document(
            sections = listOf(Section(id = "s1", elements = listOf(textElement("e1", "alpha")))),
        )
        val session = DocumentIrReviewer.createSession(document, timestampEpochMillis = 5L)
            .correctText("e1", DocumentIrReviewer.FIELD_TEXT, "ALPHA", timestampEpochMillis = 10L)

        val result = DocumentIrReviewer.apply(session, document)

        assertEquals(
            "ALPHA",
            result.document.sections.single().elements.single().text!!.plainText,
        )
        assertEquals(
            ProvenanceState.USER_CORRECTED,
            result.document.sections.single().elements.single().provenance,
        )
        assertEquals(
            "alpha",
            document.sections.single().elements.single().text!!.plainText,
        )
    }

    @Test
    fun `applying a table cell correction writes only that cell`() {
        val table = DocumentElement(
            id = "t1",
            type = ElementType.TABLE,
            provenance = ProvenanceState.RECOGNIZED,
            table = TablePayload(
                rows = listOf(TableRow(cells = listOf(cell("c00", "A"), cell("c01", "B")))),
            ),
        )
        val document = document(pages = listOf(page("p1", listOf(table))))
        val session = DocumentIrReviewer.createSession(document, timestampEpochMillis = 5L)
            .correctText("t1", "cell-0-1", "B2", timestampEpochMillis = 10L)

        val updated = DocumentIrReviewer.apply(session, document)
            .document.pages.single().elements.single().table!!

        assertEquals("A", updated.rows.single().cells[0].text!!.plainText)
        assertEquals("B2", updated.rows.single().cells[1].text!!.plainText)
    }

    @Test
    fun `applying reading order and reclassification updates the element`() {
        val document = document(
            sections = listOf(
                Section(
                    id = "s1",
                    elements = listOf(
                        textElement("e1", "alpha"),
                        textElement("e2", "beta"),
                    ),
                ),
            ),
        )
        val session = DocumentIrReviewer.createSession(document, timestampEpochMillis = 5L)
            .move("e2", ReviewMoveDirection.UP, timestampEpochMillis = 10L)
            .reclassify("e2", ElementType.HEADING, timestampEpochMillis = 11L)

        val elements = DocumentIrReviewer.apply(session, document)
            .document.sections.single().elements

        assertEquals(ElementType.HEADING, elements.first { it.id == "e2" }.type)
        assertEquals(0, elements.first { it.id == "e2" }.order)
        assertEquals(1, elements.first { it.id == "e1" }.order)
    }

    @Test
    fun `marking missing clears content and records missing provenance`() {
        val document = document(
            sections = listOf(Section(id = "s1", elements = listOf(textElement("e1", "alpha")))),
        )
        val session = DocumentIrReviewer.createSession(document, timestampEpochMillis = 5L)
            .markIntentionallyMissing("e1", timestampEpochMillis = 10L)

        val element = DocumentIrReviewer.apply(session, document)
            .document.sections.single().elements.single()

        assertEquals("", element.text!!.plainText)
        assertNull(element.text!!.rawText)
        assertEquals(ProvenanceState.MISSING, element.provenance)
    }

    @Test
    fun `excluded elements and unresolved items are reported on apply`() {
        val document = document(
            sections = listOf(
                Section(
                    id = "s1",
                    elements = listOf(
                        textElement("e1", "alpha", ProvenanceState.UNCERTAIN),
                        textElement("e2", "beta"),
                    ),
                ),
            ),
        )
        val session = DocumentIrReviewer.createSession(document, timestampEpochMillis = 5L)
            .setExcludedFromExport("e2", true, timestampEpochMillis = 10L)

        val result = DocumentIrReviewer.apply(session, document)

        assertEquals(setOf("e2"), result.excludedElementIds)
        assertEquals(listOf("e1"), result.unresolvedItemIds)
        assertFalse(result.isSafeToExportAsReviewed)

        val resolved = DocumentIrReviewer.apply(
            session.confirm("e1", timestampEpochMillis = 20L),
            document,
        )
        assertTrue(resolved.isSafeToExportAsReviewed)
    }

    private fun document(
        sections: List<Section> = emptyList(),
        pages: List<Page> = emptyList(),
        regions: List<UncertaintyRegion> = emptyList(),
    ): DocumentIr = DocumentIr(
        documentId = "doc",
        title = "Document",
        sourceInfo = SourceInfo(),
        sections = sections,
        pages = pages,
        uncertaintyRegions = regions,
        revisionInfo = RevisionInfo(revisionId = "rev-1", createdAtEpochMillis = 1L),
    )

    private fun page(id: String, elements: List<DocumentElement>): Page = Page(
        id = id,
        index = 0,
        size = PageSize(width = 612.0, height = 792.0),
        elements = elements,
    )

    private fun textElement(
        id: String,
        text: String,
        provenance: ProvenanceState = ProvenanceState.RECOGNIZED,
    ): DocumentElement = DocumentElement(
        id = id,
        type = ElementType.PARAGRAPH,
        provenance = provenance,
        confidence = reported(0.9),
        text = TextPayload(plainText = text),
    )

    private fun cell(id: String, text: String): TableCell = TableCell(
        id = id,
        text = TextPayload(plainText = text),
        confidence = reported(0.95),
    )

    private fun reported(value: Double): Confidence =
        Confidence.Reported(value, ConfidenceScale.PROBABILITY_0_1)
}
