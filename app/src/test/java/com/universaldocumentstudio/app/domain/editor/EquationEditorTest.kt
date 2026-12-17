package com.universaldocumentstudio.app.domain.editor

import com.universaldocumentstudio.app.domain.ir.Bounds
import com.universaldocumentstudio.app.domain.ir.Confidence
import com.universaldocumentstudio.app.domain.ir.ConfidenceField
import com.universaldocumentstudio.app.domain.ir.ConfidenceScale
import com.universaldocumentstudio.app.domain.ir.ConfidenceSource
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.Editability
import com.universaldocumentstudio.app.domain.ir.ElementStyle
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.EngineProvenance
import com.universaldocumentstudio.app.domain.ir.EquationPayload
import com.universaldocumentstudio.app.domain.ir.LayoutMode
import com.universaldocumentstudio.app.domain.ir.LengthUnit
import com.universaldocumentstudio.app.domain.ir.ProvenanceState
import com.universaldocumentstudio.app.domain.ir.SourceKind
import com.universaldocumentstudio.app.domain.ir.SourceMapping
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class EquationEditorTest {
    private fun equationElement(
        equation: EquationPayload? = defaultEquationPayload(),
    ) = DocumentElement(
        id = "equation-1",
        type = ElementType.EQUATION,
        parentId = "section-1",
        order = 3,
        layoutMode = LayoutMode.FIXED,
        bounds = Bounds(12.0, 24.0, 180.0, 42.0, LengthUnit.POINT),
        style = ElementStyle(reference = "DisplayEquation"),
        sourceMapping = SourceMapping(
            sourceKind = SourceKind.PDF,
            pageIndex = 2,
            packagePart = "page/2",
        ),
        confidence = Confidence.Reported(
            value = 0.78,
            scale = ConfidenceScale.PROBABILITY_0_1,
            source = ConfidenceSource.NATIVE,
        ),
        provenance = ProvenanceState.RECONSTRUCTED,
        engine = EngineProvenance(engineId = "test-math-engine"),
        fieldConfidences = listOf(
            ConfidenceField("latex", Confidence.Unknown, isCritical = true),
        ),
        editability = Editability.NATIVE,
        extensions = mapOf("keepElement" to JsonPrimitive("yes")),
        equation = equation,
    )

    private fun defaultEquationPayload() = EquationPayload(
        latex = "a^2 + b^2 = c^2",
        mathMl = "<math><msup><mi>a</mi><mn>2</mn></msup></math>",
        plainText = "a squared plus b squared equals c squared",
        sourceAssetId = "equation-crop-1",
        confidence = Confidence.Unknown,
        extensions = mapOf("keepEquation" to JsonPrimitive("yes")),
    )

    private fun mapped(element: DocumentElement): EditableEquation =
        when (val outcome = DocumentIrEquationEditor.fromElement(element)) {
            is EquationMappingOutcome.Success -> outcome.equation
            is EquationMappingOutcome.Failure -> error("Expected success but got ${outcome.reason}")
        }

    private fun mappedEquation(payload: EquationPayload): EditableEquation =
        when (val outcome = DocumentIrEquationEditor.fromEquationPayload(payload)) {
            is EquationMappingOutcome.Success -> outcome.equation
            is EquationMappingOutcome.Failure -> error("Expected success but got ${outcome.reason}")
        }

    private fun successElement(result: EquationElementOutcome): DocumentElement =
        when (result) {
            is EquationElementOutcome.Success -> result.element
            is EquationElementOutcome.Failure -> error("Expected success but got ${result.reason}")
        }

    @Test
    fun `equation payload maps to editable model and round trips unchanged`() {
        val element = equationElement()
        val equation = mapped(element)

        assertEquals("a^2 + b^2 = c^2", equation.latex)
        assertEquals("<math><msup><mi>a</mi><mn>2</mn></msup></math>", equation.mathMl)
        assertEquals("a squared plus b squared equals c squared", equation.plainText)
        assertEquals("equation-crop-1", equation.sourceEquation.sourceAssetId)
        assertFalse(equation.isEdited)
        assertFalse(equation.isEmpty)

        assertEquals(element, successElement(DocumentIrEquationEditor.toElement(element, equation)))
    }

    @Test
    fun `mapping returns typed failures for unsupported types and missing payloads`() {
        val paragraph = DocumentElement(id = "p", type = ElementType.PARAGRAPH)

        assertEquals(
            EquationMappingOutcome.Failure(EquationMappingFailure.UNSUPPORTED_ELEMENT_TYPE),
            DocumentIrEquationEditor.fromElement(paragraph),
        )
        assertEquals(
            EquationMappingOutcome.Failure(EquationMappingFailure.MISSING_EQUATION_PAYLOAD),
            DocumentIrEquationEditor.fromElement(equationElement(equation = null)),
        )
    }

    @Test
    fun `toElement refuses unsupported types and missing payloads`() {
        val equation = mapped(equationElement())

        assertEquals(
            EquationElementOutcome.Failure(EquationMappingFailure.UNSUPPORTED_ELEMENT_TYPE),
            DocumentIrEquationEditor.toElement(
                DocumentElement(id = "p", type = ElementType.PARAGRAPH),
                equation,
            ),
        )
        assertEquals(
            EquationElementOutcome.Failure(EquationMappingFailure.MISSING_EQUATION_PAYLOAD),
            DocumentIrEquationEditor.toElement(equationElement(equation = null), equation),
        )
    }

    @Test
    fun `representation edit preserves metadata and clears an emptied field to null`() {
        val element = equationElement()
        val equation = mapped(element)
        val edited = equation.withLatex("E = mc^2")
        assertTrue(edited.isEdited)

        val result = successElement(DocumentIrEquationEditor.toElement(element, edited))
        assertEquals("E = mc^2", result.equation?.latex)
        assertEquals(element.equation?.mathMl, result.equation?.mathMl)
        assertEquals(element.equation?.plainText, result.equation?.plainText)
        assertEquals(element.equation?.sourceAssetId, result.equation?.sourceAssetId)
        assertEquals(element.equation?.confidence, result.equation?.confidence)
        assertEquals(element.equation?.extensions, result.equation?.extensions)
        assertEquals(element.id, result.id)
        assertEquals(element.type, result.type)
        assertEquals(element.parentId, result.parentId)
        assertEquals(element.order, result.order)
        assertEquals(element.layoutMode, result.layoutMode)
        assertEquals(element.bounds, result.bounds)
        assertEquals(element.style, result.style)
        assertEquals(element.sourceMapping, result.sourceMapping)
        assertEquals(element.confidence, result.confidence)
        assertEquals(element.provenance, result.provenance)
        assertEquals(element.engine, result.engine)
        assertEquals(element.fieldConfidences, result.fieldConfidences)
        assertEquals(element.editability, result.editability)
        assertEquals(element.extensions, result.extensions)
        assertEquals("a^2 + b^2 = c^2", element.equation?.latex)

        val cleared = successElement(
            DocumentIrEquationEditor.toElement(element, edited.withLatex("")),
        )
        assertNull(cleared.equation?.latex)
        assertEquals(element.equation?.mathMl, cleared.equation?.mathMl)
        assertEquals(element, equationElement())
    }

    @Test
    fun `mathMl and plain text edits are independent and unchanged values reuse the instance`() {
        val element = equationElement()
        val equation = mapped(element)

        assertSame(equation, equation.withLatex(equation.latex))
        assertSame(equation, equation.withMathMl(equation.mathMl))
        assertSame(equation, equation.withPlainText(equation.plainText))

        val edited = equation
            .withMathMl("<math><mi>x</mi></math>")
            .withPlainText("x")
        val result = successElement(DocumentIrEquationEditor.toElement(element, edited))
        assertEquals(element.equation?.latex, result.equation?.latex)
        assertEquals("<math><mi>x</mi></math>", result.equation?.mathMl)
        assertEquals("x", result.equation?.plainText)
        assertEquals(element.equation?.sourceAssetId, result.equation?.sourceAssetId)
        assertEquals(element.equation?.confidence, result.equation?.confidence)
        assertEquals(element.equation?.extensions, result.equation?.extensions)

        val cleared = successElement(
            DocumentIrEquationEditor.toElement(element, edited.withPlainText("")),
        )
        assertNull(cleared.equation?.plainText)
        assertEquals("<math><mi>x</mi></math>", cleared.equation?.mathMl)
    }

    @Test
    fun `null and empty source representations round trip exactly without invented values`() {
        val payload = defaultEquationPayload().copy(
            latex = null,
            mathMl = "",
            plainText = "already plain",
            sourceAssetId = null,
            confidence = null,
            extensions = emptyMap(),
        )
        val element = equationElement(payload)
        val equation = mapped(element)

        assertEquals("", equation.latex)
        assertEquals("", equation.mathMl)
        assertEquals("already plain", equation.plainText)
        assertFalse(equation.isEdited)
        assertFalse(equation.isEmpty)
        assertEquals(element, successElement(DocumentIrEquationEditor.toElement(element, equation)))

        val edited = equation.withLatex("x + 1")
        val updated = successElement(DocumentIrEquationEditor.toElement(element, edited))
        assertEquals("x + 1", updated.equation?.latex)
        assertNull(updated.equation?.sourceAssetId)
        assertNull(updated.equation?.confidence)
        assertTrue(updated.equation?.extensions?.isEmpty() == true)
        assertEquals(
            element,
            successElement(DocumentIrEquationEditor.toElement(element, edited.withLatex(""))),
        )

        val cleared = successElement(
            DocumentIrEquationEditor.toElement(element, equation.withPlainText("")),
        )
        assertNull(cleared.equation?.plainText)
        assertEquals("", cleared.equation?.mathMl)
    }

    @Test
    fun `all-null payload maps to empty editable representations`() {
        val payload = EquationPayload()
        val element = equationElement(payload)
        val equation = mapped(element)

        assertEquals("", equation.latex)
        assertEquals("", equation.mathMl)
        assertEquals("", equation.plainText)
        assertFalse(equation.isEdited)
        assertTrue(equation.isEmpty)
        assertEquals(element, successElement(DocumentIrEquationEditor.toElement(element, equation)))
    }

    @Test
    fun `convenience mapping preserves payload as source`() {
        val payload = defaultEquationPayload()
        val equation = mappedEquation(payload)

        assertSame(payload, equation.sourceEquation)
        assertEquals(payload.latex, equation.latex)
        assertEquals(payload.mathMl, equation.mathMl)
        assertEquals(payload.plainText, equation.plainText)
    }

    @Test
    fun `history supports bounded undo redo and reset`() {
        val equation = mapped(equationElement())
        val history = EquationEditorHistory(equation, limit = 2)
        val first = equation.withLatex("x")
        val second = first.withPlainText("x")

        assertEquals(equation, history.current)
        history.record(first)
        history.record(second)
        history.record(second)
        assertTrue(history.canUndo)
        assertFalse(history.canRedo)
        assertEquals(first, history.undo())
        assertEquals(equation, history.undo())
        assertNull(history.undo())
        assertEquals(first, history.redo())
        assertEquals(second, history.redo())
        assertNull(history.redo())
        history.reset(equation)
        assertFalse(history.canUndo)
        assertFalse(history.canRedo)
        assertEquals(equation, history.current)
    }

    @Test
    fun `history keeps only the bounded number of most recent snapshots`() {
        val equation = mapped(equationElement())
        val history = EquationEditorHistory(equation, limit = 2)
        val first = equation.withLatex("one")
        val second = first.withLatex("two")
        val third = second.withLatex("three")

        history.record(first)
        history.record(second)
        history.record(third)

        assertEquals(second, history.undo())
        assertEquals(first, history.undo())
        assertNull(history.undo())
        assertEquals(second, history.redo())
        assertEquals(third, history.redo())
        assertNull(history.redo())
    }
}
