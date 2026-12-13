package com.universaldocumentstudio.app.domain.ir

import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentIrValidatorTest {
    private val fixture = DocumentIrTestFixtures.sampleDocument()

    @Test
    fun `valid fixture has no issues`() {
        val issues = DocumentIrValidator.validate(fixture)

        assertTrue(issues.toString(), issues.isEmpty())
    }

    @Test
    fun `duplicate element ids are reported`() {
        val element = paragraph(id = "dup")
        val document = withElements(element, element)

        assertIssue(document, "Duplicate element id")
    }

    @Test
    fun `unknown parent references are reported`() {
        val document = withElements(paragraph(id = "child", parentId = "missing-parent"))

        assertIssue(document, "Unknown parent")
    }

    @Test
    fun `missing payload for element type is reported`() {
        val document = withElements(DocumentElement(id = "table", type = ElementType.TABLE))

        assertIssue(document, "table payload")
    }

    @Test
    fun `confidence outside zero to one is reported`() {
        val document = withElements(
            paragraph(id = "confident").copy(confidence = Confidence(1.5)),
        )

        assertIssue(document, "Confidence score")
    }

    @Test
    fun `negative bounds are reported`() {
        val document = withElements(
            paragraph(id = "bounded").copy(bounds = Bounds(0.0, 0.0, -1.0, 10.0)),
        )

        assertIssue(document, "Bounds width and height")
    }

    @Test
    fun `unknown asset references are reported`() {
        val document = withElements(
            DocumentElement(
                id = "image",
                type = ElementType.IMAGE,
                image = ImagePayload(assetId = "missing-asset"),
            ),
        )

        assertIssue(document, "Unknown asset reference")
    }

    private fun paragraph(
        id: String,
        parentId: String? = null,
    ): DocumentElement = DocumentElement(
        id = id,
        type = ElementType.PARAGRAPH,
        parentId = parentId,
        text = TextPayload(plainText = "text"),
    )

    private fun withElements(vararg elements: DocumentElement): DocumentIr =
        fixture.copy(
            sections = listOf(Section(id = "section-a", order = 0, elements = elements.toList())),
            pages = emptyList(),
        )

    private fun assertIssue(document: DocumentIr, expected: String) {
        val issues = DocumentIrValidator.validate(document)
        assertTrue(issues.toString(), issues.any { it.message.contains(expected) })
    }
}
