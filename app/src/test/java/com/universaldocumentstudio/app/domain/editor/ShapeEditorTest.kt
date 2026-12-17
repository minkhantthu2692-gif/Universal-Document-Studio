package com.universaldocumentstudio.app.domain.editor

import com.universaldocumentstudio.app.domain.ir.Bounds
import com.universaldocumentstudio.app.domain.ir.Confidence
import com.universaldocumentstudio.app.domain.ir.ConfidenceField
import com.universaldocumentstudio.app.domain.ir.ConfidenceScale
import com.universaldocumentstudio.app.domain.ir.ConfidenceSource
import com.universaldocumentstudio.app.domain.ir.ConnectorKind
import com.universaldocumentstudio.app.domain.ir.ConnectorPayload
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.Editability
import com.universaldocumentstudio.app.domain.ir.ElementStyle
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.EngineProvenance
import com.universaldocumentstudio.app.domain.ir.GroupPayload
import com.universaldocumentstudio.app.domain.ir.LayoutMode
import com.universaldocumentstudio.app.domain.ir.LengthUnit
import com.universaldocumentstudio.app.domain.ir.ProvenanceState
import com.universaldocumentstudio.app.domain.ir.ShapeKind
import com.universaldocumentstudio.app.domain.ir.ShapePayload
import com.universaldocumentstudio.app.domain.ir.SourceKind
import com.universaldocumentstudio.app.domain.ir.SourceMapping
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ShapeEditorTest {
    private fun baseElement(
        id: String,
        type: ElementType,
    ) = DocumentElement(
        id = id,
        type = type,
        parentId = "section-1",
        order = 2,
        layoutMode = LayoutMode.FIXED,
        bounds = Bounds(10.0, 20.0, 120.0, 60.0, LengthUnit.POINT),
        style = ElementStyle(reference = "DiagramShape"),
        sourceMapping = SourceMapping(
            sourceKind = SourceKind.PPTX,
            pageIndex = 1,
            packagePart = "ppt/slides/slide2.xml",
        ),
        confidence = Confidence.Reported(
            value = 0.82,
            scale = ConfidenceScale.PROBABILITY_0_1,
            source = ConfidenceSource.NATIVE,
        ),
        provenance = ProvenanceState.DETECTED,
        engine = EngineProvenance(engineId = "test-pptx-engine"),
        fieldConfidences = listOf(
            ConfidenceField("geometry", Confidence.Unknown, isCritical = true),
        ),
        editability = Editability.NATIVE,
        extensions = mapOf("keepElement" to JsonPrimitive("yes")),
    )

    private fun shapePayload() = ShapePayload(
        kind = ShapeKind.RECTANGLE,
        pathData = null,
        fillColorArgb = 0xFF1565C0,
        strokeColorArgb = 0xFF0D47A1,
        strokeWidthPt = 1.5,
        rotationDegrees = 0.0,
        zIndex = 1,
        extensions = mapOf("keepShape" to JsonPrimitive("yes")),
    )

    private fun connectorPayload() = ConnectorPayload(
        fromElementId = "shape-a",
        toElementId = "shape-b",
        kind = ConnectorKind.ELBOW,
        strokeColorArgb = 0xFF1C1B1F,
        strokeWidthPt = 2.0,
        extensions = mapOf("keepConnector" to JsonPrimitive("yes")),
    )

    private fun groupPayload() = GroupPayload(
        childElementIds = listOf("shape-a", "shape-b", "connector-1"),
        expanded = true,
        extensions = mapOf("keepGroup" to JsonPrimitive("yes")),
    )

    private fun shapeElement(
        id: String = "shape-a",
        shape: ShapePayload? = shapePayload(),
        bounds: Bounds? = Bounds(10.0, 20.0, 120.0, 60.0, LengthUnit.POINT),
    ) = baseElement(id, ElementType.SHAPE).copy(shape = shape, bounds = bounds)

    private fun connectorElement(
        id: String = "connector-1",
        connector: ConnectorPayload? = connectorPayload(),
    ) = baseElement(id, ElementType.CONNECTOR).copy(connector = connector)

    private fun groupElement(
        id: String = "group-1",
        group: GroupPayload? = groupPayload(),
    ) = baseElement(id, ElementType.GROUP).copy(group = group)

    private fun mapped(element: DocumentElement): EditableDiagramElement =
        when (val outcome = DocumentIrShapeEditor.fromElement(element)) {
            is ShapeMappingOutcome.Success -> outcome.element
            is ShapeMappingOutcome.Failure -> error("Expected success but got ${outcome.reason}")
        }

    private fun mappedShape(element: DocumentElement = shapeElement()): EditableShape =
        mapped(element) as EditableShape

    private fun mappedConnector(element: DocumentElement = connectorElement()): EditableConnector =
        mapped(element) as EditableConnector

    private fun mappedGroup(element: DocumentElement = groupElement()): EditableGroup =
        mapped(element) as EditableGroup

    private fun successElement(result: ShapeElementOutcome): DocumentElement =
        when (result) {
            is ShapeElementOutcome.Success -> result.element
            is ShapeElementOutcome.Failure -> error("Expected success but got ${result.reason}")
        }

    private fun successShape(result: ShapeEditResult): EditableShape =
        when (result) {
            is ShapeEditResult.Success -> result.shape
            is ShapeEditResult.Failure -> error("Expected success but got ${result.reason}")
        }

    private fun successConnector(result: ConnectorEditResult): EditableConnector =
        when (result) {
            is ConnectorEditResult.Success -> result.connector
            is ConnectorEditResult.Failure -> error("Expected success but got ${result.reason}")
        }

    private fun successGroup(result: GroupEditResult): EditableGroup =
        when (result) {
            is GroupEditResult.Success -> result.group
            is GroupEditResult.Failure -> error("Expected success but got ${result.reason}")
        }

    @Test
    fun `shape element maps to editable model and round trips unchanged`() {
        val element = shapeElement()
        val shape = mappedShape(element)

        assertEquals("shape-a", shape.elementId)
        assertEquals(ShapeKind.RECTANGLE, shape.kind)
        assertEquals(element.bounds, shape.bounds)
        assertEquals("", shape.pathData)
        assertEquals(0xFF1565C0L, shape.fillColorArgb)
        assertEquals(0xFF0D47A1L, shape.strokeColorArgb)
        assertEquals(1.5, shape.strokeWidthPt!!, 0.0)
        assertEquals(0.0, shape.rotationDegrees, 0.0)
        assertEquals(1, shape.zIndex)
        assertFalse(shape.isEdited)
        assertSame(element.shape, shape.sourceShape)
        assertEquals(element, successElement(DocumentIrShapeEditor.toElement(element, shape)))
    }

    @Test
    fun `mapping returns typed failures for unsupported types missing payloads and blank ids`() {
        val paragraph = DocumentElement(id = "p", type = ElementType.PARAGRAPH)

        assertEquals(
            ShapeMappingOutcome.Failure(ShapeMappingFailure.UNSUPPORTED_ELEMENT_TYPE),
            DocumentIrShapeEditor.fromElement(paragraph),
        )
        assertEquals(
            ShapeMappingOutcome.Failure(ShapeMappingFailure.MISSING_SHAPE_PAYLOAD),
            DocumentIrShapeEditor.fromElement(shapeElement(shape = null)),
        )
        assertEquals(
            ShapeMappingOutcome.Failure(ShapeMappingFailure.MISSING_CONNECTOR_PAYLOAD),
            DocumentIrShapeEditor.fromElement(connectorElement(connector = null)),
        )
        assertEquals(
            ShapeMappingOutcome.Failure(ShapeMappingFailure.MISSING_GROUP_PAYLOAD),
            DocumentIrShapeEditor.fromElement(groupElement(group = null)),
        )
        assertEquals(
            ShapeMappingOutcome.Failure(ShapeMappingFailure.BLANK_ELEMENT_ID),
            DocumentIrShapeEditor.fromElement(DocumentElement(id = " ", type = ElementType.SHAPE)),
        )
        assertEquals(
            ShapeElementOutcome.Failure(ShapeMappingFailure.UNSUPPORTED_ELEMENT_TYPE),
            DocumentIrShapeEditor.toElement(paragraph, mappedShape()),
        )
    }

    @Test
    fun `mapping rejects invalid source values with typed failures`() {
        fun shapeFailure(shape: ShapePayload?, bounds: Bounds? = null): ShapeMappingFailure {
            val outcome = DocumentIrShapeEditor.fromElement(shapeElement(shape = shape, bounds = bounds))
            return (outcome as ShapeMappingOutcome.Failure).reason
        }

        assertEquals(
            ShapeMappingFailure.INVALID_ROTATION,
            shapeFailure(shapePayload().copy(rotationDegrees = Double.NaN)),
        )
        assertEquals(
            ShapeMappingFailure.INVALID_STROKE_WIDTH,
            shapeFailure(shapePayload().copy(strokeWidthPt = -1.0)),
        )
        assertEquals(
            ShapeMappingFailure.INVALID_COLOR_ARGB,
            shapeFailure(shapePayload().copy(fillColorArgb = -1L)),
        )
        assertEquals(
            ShapeMappingFailure.INVALID_COLOR_ARGB,
            shapeFailure(shapePayload().copy(strokeColorArgb = 0x1_0000_0000L)),
        )
        assertEquals(
            ShapeMappingFailure.INVALID_BOUNDS,
            shapeFailure(shapePayload(), Bounds(0.0, 0.0, -5.0, 10.0)),
        )
        assertEquals(
            ShapeMappingFailure.BLANK_ELEMENT_ID,
            (DocumentIrShapeEditor.fromElement(
                connectorElement(connector = connectorPayload().copy(fromElementId = " ")),
            ) as ShapeMappingOutcome.Failure).reason,
        )
        assertEquals(
            ShapeMappingFailure.SELF_REFERENCE,
            (DocumentIrShapeEditor.fromElement(
                connectorElement(connector = connectorPayload().copy(toElementId = "connector-1")),
            ) as ShapeMappingOutcome.Failure).reason,
        )
        assertEquals(
            ShapeMappingFailure.DUPLICATE_CHILD_ID,
            (DocumentIrShapeEditor.fromElement(
                groupElement(group = groupPayload().copy(childElementIds = listOf("a", "a"))),
            ) as ShapeMappingOutcome.Failure).reason,
        )
        assertEquals(
            ShapeMappingFailure.SELF_REFERENCE,
            (DocumentIrShapeEditor.fromElement(
                groupElement(id = "self", group = groupPayload().copy(childElementIds = listOf("self"))),
            ) as ShapeMappingOutcome.Failure).reason,
        )
    }

    @Test
    fun `toElement refuses missing payloads element kind mismatch and id mismatch`() {
        val shape = mappedShape()
        assertEquals(
            ShapeElementOutcome.Failure(ShapeMappingFailure.MISSING_SHAPE_PAYLOAD),
            DocumentIrShapeEditor.toElement(shapeElement(shape = null), shape),
        )
        assertEquals(
            ShapeElementOutcome.Failure(ShapeMappingFailure.ELEMENT_KIND_MISMATCH),
            DocumentIrShapeEditor.toElement(connectorElement(), shape),
        )
        assertEquals(
            ShapeElementOutcome.Failure(ShapeMappingFailure.ELEMENT_ID_MISMATCH),
            DocumentIrShapeEditor.toElement(shapeElement(id = "other-shape"), shape),
        )
        assertEquals(
            ShapeElementOutcome.Failure(ShapeMappingFailure.ELEMENT_KIND_MISMATCH),
            DocumentIrShapeEditor.toElement(shapeElement(), mappedConnector()),
        )
        assertEquals(
            ShapeElementOutcome.Failure(ShapeMappingFailure.ELEMENT_ID_MISMATCH),
            DocumentIrShapeEditor.toElement(groupElement(id = "other-group"), mappedGroup()),
        )
    }

    @Test
    fun `shape edit preserves metadata and clears edited fields to null`() {
        val element = shapeElement()
        val shape = mappedShape(element)

        val filled = successShape(shape.withFillColor(0xFFC62828L))
        val noStroke = successShape(filled.withStrokeColor(null))
        val edited = successShape(noStroke.withStrokeWidth(null))
        assertTrue(edited.isEdited)

        val result = successElement(DocumentIrShapeEditor.toElement(element, edited))
        assertEquals(0xFFC62828L, result.shape?.fillColorArgb)
        assertNull(result.shape?.strokeColorArgb)
        assertNull(result.shape?.strokeWidthPt)
        assertEquals(element.shape?.extensions, result.shape?.extensions)
        assertEquals(element.shape?.zIndex, result.shape?.zIndex)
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
        assertEquals(0xFF1565C0L, element.shape?.fillColorArgb)
    }

    @Test
    fun `shape bounds edits validate values and rewrite element bounds only when changed`() {
        val element = shapeElement()
        val shape = mappedShape(element)

        assertSame(shape, successShape(shape.withBounds(10.0, 20.0, 120.0, 60.0)))

        val moved = successShape(shape.withBounds(30.0, 40.0, 200.0, 90.0))
        val movedElement = successElement(DocumentIrShapeEditor.toElement(element, moved))
        assertEquals(Bounds(30.0, 40.0, 200.0, 90.0, LengthUnit.POINT), movedElement.bounds)

        val cleared = successShape(moved.withoutBounds())
        assertNull(cleared.bounds)
        assertNull(successElement(DocumentIrShapeEditor.toElement(element, cleared)).bounds)

        assertEquals(
            ShapeEditResult.Failure(ShapeEditFailure.INVALID_BOUNDS),
            shape.withBounds(0.0, 0.0, -1.0, 10.0),
        )
        assertEquals(
            ShapeEditResult.Failure(ShapeEditFailure.INVALID_BOUNDS),
            shape.withBounds(0.0, Double.NaN, 10.0, 10.0),
        )
        assertEquals(
            ShapeEditResult.Failure(ShapeEditFailure.INVALID_BOUNDS),
            shape.withBounds(0.0, 0.0, Double.POSITIVE_INFINITY, 10.0),
        )

        val unbounded = mappedShape(shapeElement(bounds = null))
        assertEquals(ShapeEditResult.Success(unbounded), unbounded.withoutBounds())
        val bounded = successShape(unbounded.withBounds(5.0, 6.0, 7.0, 8.0))
        assertEquals(Bounds(5.0, 6.0, 7.0, 8.0, LengthUnit.POINT), bounded.bounds)
        assertEquals(
            Bounds(5.0, 6.0, 7.0, 8.0, LengthUnit.POINT),
            successElement(DocumentIrShapeEditor.toElement(shapeElement(bounds = null), bounded)).bounds,
        )
    }

    @Test
    fun `shape rotation normalizes and keeps the raw source rotation when unchanged`() {
        val element = shapeElement(shape = shapePayload().copy(rotationDegrees = 450.0))
        val shape = mappedShape(element)
        assertEquals(90.0, shape.rotationDegrees, 0.0)
        assertFalse(shape.isEdited)
        assertEquals(450.0, successElement(DocumentIrShapeEditor.toElement(element, shape)).shape?.rotationDegrees!!, 0.0)

        val rotated = successShape(shape.withRotation(-45.0))
        assertEquals(315.0, rotated.rotationDegrees, 0.0)
        assertEquals(315.0, successElement(DocumentIrShapeEditor.toElement(element, rotated)).shape?.rotationDegrees!!, 0.0)
        assertSame(shape, successShape(shape.withRotation(450.0)))
        assertEquals(
            ShapeEditResult.Failure(ShapeEditFailure.INVALID_ROTATION),
            shape.withRotation(Double.NaN),
        )
        assertEquals(
            ShapeElementOutcome.Failure(ShapeMappingFailure.INVALID_ROTATION),
            DocumentIrShapeEditor.toElement(
                shapeElement(shape = shapePayload().copy(rotationDegrees = Double.NaN)),
                shape,
            ),
        )
    }

    @Test
    fun `shape kind colour stroke width and layer edits are validated`() {
        val shape = mappedShape()

        assertEquals(
            ShapeEditResult.Failure(ShapeEditFailure.INVALID_COLOR_ARGB),
            shape.withFillColor(-1L),
        )
        assertEquals(
            ShapeEditResult.Failure(ShapeEditFailure.INVALID_COLOR_ARGB),
            shape.withStrokeColor(0x1_0000_0000L),
        )
        assertEquals(
            ShapeEditResult.Failure(ShapeEditFailure.INVALID_STROKE_WIDTH),
            shape.withStrokeWidth(-0.5),
        )
        assertEquals(
            ShapeEditResult.Failure(ShapeEditFailure.INVALID_STROKE_WIDTH),
            shape.withStrokeWidth(Double.NaN),
        )
        assertSame(shape, successShape(shape.withKind(ShapeKind.RECTANGLE)))
        assertSame(shape, successShape(shape.withZIndex(1)))
        assertSame(shape, successShape(shape.withStrokeWidth(1.5)))

        val retyped = successShape(shape.withKind(ShapeKind.ELLIPSE))
        val lowered = successShape(retyped.withZIndex(0))
        val edited = successShape(lowered.withStrokeWidth(0.0))
        val result = successElement(DocumentIrShapeEditor.toElement(shapeElement(), edited))
        assertEquals(ShapeKind.ELLIPSE, result.shape?.kind)
        assertEquals(0, result.shape?.zIndex)
        assertEquals(0.0, result.shape?.strokeWidthPt!!, 0.0)
    }

    @Test
    fun `path data is editable only for path shapes and null versus empty round trips`() {
        val rectangle = mappedShape()
        assertSame(rectangle, successShape(rectangle.withPathData("")))
        assertEquals(
            ShapeEditResult.Failure(ShapeEditFailure.PATH_DATA_REQUIRES_PATH_KIND),
            rectangle.withPathData("M 0 0 L 10 10"),
        )

        val pathElement = shapeElement(
            shape = shapePayload().copy(
                kind = ShapeKind.PATH,
                pathData = null,
                fillColorArgb = null,
                strokeColorArgb = null,
                strokeWidthPt = null,
                extensions = emptyMap(),
            ),
        )
        val path = mappedShape(pathElement)
        assertEquals("", path.pathData)
        assertFalse(path.isEdited)
        assertEquals(pathElement, successElement(DocumentIrShapeEditor.toElement(pathElement, path)))

        val edited = successShape(path.withPathData("M 0 0 L 10 10"))
        assertEquals("M 0 0 L 10 10", successElement(DocumentIrShapeEditor.toElement(pathElement, edited)).shape?.pathData)
        assertEquals(
            pathElement,
            successElement(DocumentIrShapeEditor.toElement(pathElement, successShape(edited.withPathData("")))),
        )

        val sourceEmpty = shapeElement(
            shape = shapePayload().copy(kind = ShapeKind.PATH, pathData = ""),
        )
        val clearedEmpty = successShape(mappedShape(sourceEmpty).withPathData("M 1 1"))
        assertEquals("M 1 1", successElement(DocumentIrShapeEditor.toElement(sourceEmpty, clearedEmpty)).shape?.pathData)
        val clearedEmptyAgain = successShape(clearedEmpty.withPathData(""))
        assertEquals("", successElement(DocumentIrShapeEditor.toElement(sourceEmpty, clearedEmptyAgain)).shape?.pathData)
        assertEquals(sourceEmpty, successElement(DocumentIrShapeEditor.toElement(sourceEmpty, clearedEmptyAgain)))
    }

    @Test
    fun `connector maps round trips and validates endpoint edits`() {
        val element = connectorElement()
        val connector = mappedConnector(element)

        assertEquals("connector-1", connector.elementId)
        assertEquals("shape-a", connector.fromElementId)
        assertEquals("shape-b", connector.toElementId)
        assertEquals(ConnectorKind.ELBOW, connector.kind)
        assertFalse(connector.isEdited)
        assertEquals(element, successElement(DocumentIrShapeEditor.toElement(element, connector)))

        val known = setOf("shape-a", "shape-b", "shape-c", "connector-1")
        val curved = successConnector(connector.withKind(ConnectorKind.CURVED))
        val rewired = successConnector(curved.withEndpoints("shape-b", "shape-c", known))
        val recolored = successConnector(rewired.withStrokeColor(0xFF00796B))
        val edited = successConnector(recolored.withStrokeWidth(3.0))
        assertEquals(
            ConnectorEditResult.Failure(ShapeEditFailure.UNKNOWN_ELEMENT),
            connector.withFromElement("missing", known),
        )
        assertEquals(
            ConnectorEditResult.Failure(ShapeEditFailure.BLANK_ELEMENT_ID),
            connector.withToElement(" ", known),
        )
        assertEquals(
            ConnectorEditResult.Failure(ShapeEditFailure.INVALID_COLOR_ARGB),
            connector.withStrokeColor(-1L),
        )
        assertEquals(
            ConnectorEditResult.Failure(ShapeEditFailure.INVALID_STROKE_WIDTH),
            connector.withStrokeWidth(-1.0),
        )
        assertSame(connector, successConnector(connector.withKind(ConnectorKind.ELBOW)))

        val result = successElement(DocumentIrShapeEditor.toElement(element, edited))
        assertEquals("shape-b", result.connector?.fromElementId)
        assertEquals("shape-c", result.connector?.toElementId)
        assertEquals(ConnectorKind.CURVED, result.connector?.kind)
        assertEquals(0xFF00796BL, result.connector?.strokeColorArgb)
        assertEquals(3.0, result.connector?.strokeWidthPt!!, 0.0)
        assertEquals(element.connector?.extensions, result.connector?.extensions)
        assertEquals(element.style, result.style)

        val endpointsCleared = successConnector(connector.withEndpoints(null, null, known))
        val clearedElement = successElement(DocumentIrShapeEditor.toElement(element, endpointsCleared))
        assertNull(clearedElement.connector?.fromElementId)
        assertNull(clearedElement.connector?.toElementId)
    }

    @Test
    fun `group maps round trips toggles expanded and validates children`() {
        val element = groupElement()
        val group = mappedGroup(element)

        assertEquals(listOf("shape-a", "shape-b", "connector-1"), group.childElementIds)
        assertTrue(group.expanded)
        assertFalse(group.isEdited)
        assertEquals(element, successElement(DocumentIrShapeEditor.toElement(element, group)))

        val known = setOf("shape-a", "shape-b", "shape-c", "connector-1")
        val collapsed = successGroup(group.withExpanded(false))
        val collapsedElement = successElement(DocumentIrShapeEditor.toElement(element, collapsed))
        assertFalse(collapsedElement.group?.expanded ?: true)
        assertEquals(element.group?.extensions, collapsedElement.group?.extensions)

        val grouped = successGroup(group.withChildren(listOf("shape-a", "shape-c"), known))
        assertEquals(
            listOf("shape-a", "shape-c"),
            successElement(DocumentIrShapeEditor.toElement(element, grouped)).group?.childElementIds,
        )

        assertEquals(
            GroupEditResult.Failure(ShapeEditFailure.EMPTY_CHILDREN),
            group.withChildren(emptyList(), known),
        )
        assertEquals(
            GroupEditResult.Failure(ShapeEditFailure.BLANK_ELEMENT_ID),
            group.withChildren(listOf("shape-a", " "), known),
        )
        assertEquals(
            GroupEditResult.Failure(ShapeEditFailure.DUPLICATE_CHILD_ID),
            group.withChildren(listOf("shape-a", "shape-a"), known),
        )
        assertEquals(
            GroupEditResult.Failure(ShapeEditFailure.UNKNOWN_ELEMENT),
            group.withChildren(listOf("shape-a", "missing"), known),
        )
        assertEquals(
            GroupEditResult.Failure(ShapeEditFailure.SELF_REFERENCE),
            group.withChildren(listOf("group-1"), known),
        )
        assertSame(group, successGroup(group.withChildren(listOf("shape-a", "shape-b", "connector-1"), known)))
    }

    @Test
    fun `all-null shape payload maps to editable defaults and round trips exactly`() {
        val element = shapeElement(
            shape = ShapePayload(
                kind = ShapeKind.OTHER,
                pathData = null,
                fillColorArgb = null,
                strokeColorArgb = null,
                strokeWidthPt = null,
                rotationDegrees = 0.0,
                zIndex = 0,
                extensions = emptyMap(),
            ),
            bounds = null,
        )
        val shape = mappedShape(element)

        assertEquals("", shape.pathData)
        assertNull(shape.bounds)
        assertNull(shape.fillColorArgb)
        assertNull(shape.strokeColorArgb)
        assertFalse(shape.isEdited)
        assertEquals(element, successElement(DocumentIrShapeEditor.toElement(element, shape)))
    }

    @Test
    fun `diagram snapshot helpers replace append and report edit state`() {
        val firstElement = shapeElement(id = "shape-a")
        val secondElement = shapeElement(id = "shape-b")
        val first = mappedShape(firstElement)
        val second = mappedShape(secondElement)
        val connector = mappedConnector()
        val group = mappedGroup()

        val diagram = EditableDiagram()
            .withShape(first)
            .withShape(second)
            .withConnector(connector)
            .withGroup(group)
        assertEquals(setOf("shape-a", "shape-b", "connector-1", "group-1"), diagram.elementIds)
        assertEquals(4, diagram.elements.size)
        assertFalse(diagram.isEdited)
        assertFalse(diagram.isEmpty)
        assertEquals(first, diagram.shape("shape-a"))
        assertNull(diagram.shape("missing"))
        assertEquals(group, diagram.group("group-1"))

        val editedShape = successShape(first.withZIndex(5))
        val updated = diagram.withShape(editedShape)
        assertEquals(2, updated.shapes.size)
        assertTrue(updated.isEdited)
        assertEquals(1, diagram.shape("shape-a")?.zIndex)
        assertEquals(5, updated.shape("shape-a")?.zIndex)
        assertTrue(EditableDiagram().isEmpty)
    }

    @Test
    fun `diagram history is bounded and supports undo redo reset`() {
        val diagram = EditableDiagram().withShape(mappedShape())
        val history = DiagramEditorHistory(diagram, limit = 2)
        val first = diagram.withShape(mappedShape(shapeElement(id = "shape-b")))
        val second = diagram.withShape(mappedShape(shapeElement(id = "shape-c")))
        val third = diagram.withShape(mappedShape(shapeElement(id = "shape-d")))

        history.record(first)
        history.record(second)
        history.record(third)
        history.record(third)
        assertTrue(history.canUndo)
        assertFalse(history.canRedo)
        assertEquals(second, history.undo())
        assertEquals(first, history.undo())
        assertNull(history.undo())
        assertTrue(history.canRedo)
        assertEquals(second, history.redo())
        assertEquals(third, history.redo())
        assertNull(history.redo())

        history.reset(diagram)
        assertFalse(history.canUndo)
        assertFalse(history.canRedo)
        assertEquals(diagram, history.current)
    }

    @Test
    fun `diagram preview normalizes shapes connectors and groups and reports skipped objects`() {
        val shapeA = mappedShape(
            shapeElement(
                id = "shape-a",
                shape = shapePayload().copy(zIndex = 2),
                bounds = Bounds(0.0, 0.0, 100.0, 50.0),
            ),
        )
        val shapeB = mappedShape(
            shapeElement(
                id = "shape-b",
                shape = shapePayload().copy(kind = ShapeKind.ELLIPSE, zIndex = 1),
                bounds = Bounds(100.0, 50.0, 100.0, 50.0),
            ),
        )
        val unbounded = mappedShape(shapeElement(id = "shape-c", bounds = null))
        val connector = mappedConnector()
        val orphanConnector = mappedConnector(
            connectorElement(
                id = "connector-2",
                connector = connectorPayload().copy(fromElementId = "shape-a", toElementId = "shape-c"),
            ),
        )
        val group = mappedGroup(groupElement(group = groupPayload()))
        val emptyGroup = mappedGroup(
            groupElement(
                id = "group-empty",
                group = groupPayload().copy(childElementIds = listOf("shape-c")),
            ),
        )
        val diagram = EditableDiagram(
            shapes = listOf(shapeA, shapeB, unbounded),
            connectors = listOf(connector, orphanConnector),
            groups = listOf(group, emptyGroup),
        )

        val preview = diagramPreview(diagram)
        assertEquals(listOf("shape-b", "shape-a"), preview.shapes.map { it.elementId })
        val a = preview.shapes.first { it.elementId == "shape-a" }
        assertEquals(0f, a.leftFraction, 0.001f)
        assertEquals(0f, a.topFraction, 0.001f)
        assertEquals(0.5f, a.rightFraction, 0.001f)
        assertEquals(0.5f, a.bottomFraction, 0.001f)
        val b = preview.shapes.first { it.elementId == "shape-b" }
        assertEquals(0.5f, b.leftFraction, 0.001f)
        assertEquals(0.5f, b.topFraction, 0.001f)
        assertEquals(1f, b.rightFraction, 0.001f)
        assertEquals(1f, b.bottomFraction, 0.001f)

        val line = preview.connectors.single()
        assertEquals("connector-1", line.elementId)
        assertEquals(ConnectorKind.ELBOW, line.kind)
        assertEquals(0.25f, line.startXFraction, 0.001f)
        assertEquals(0.25f, line.startYFraction, 0.001f)
        assertEquals(0.75f, line.endXFraction, 0.001f)
        assertEquals(0.75f, line.endYFraction, 0.001f)

        val groupPreview = preview.groups.single()
        assertEquals("group-1", groupPreview.elementId)
        assertEquals(0f, groupPreview.leftFraction, 0.001f)
        assertEquals(1f, groupPreview.rightFraction, 0.001f)

        assertEquals(
            listOf("shape-c", "connector-2", "group-empty"),
            preview.skippedElementIds,
        )
    }

    @Test
    fun `diagram preview returns empty result for degenerate geometry`() {
        val zeroWidth = EditableDiagram(
            shapes = listOf(
                mappedShape(shapeElement(bounds = Bounds(5.0, 5.0, 0.0, 20.0))),
            ),
            connectors = listOf(mappedConnector()),
            groups = listOf(mappedGroup()),
        )
        val preview = diagramPreview(zeroWidth)
        assertTrue(preview.shapes.isEmpty())
        assertTrue(preview.connectors.isEmpty())
        assertTrue(preview.groups.isEmpty())
        assertEquals(setOf("shape-a", "connector-1", "group-1"), preview.skippedElementIds.toSet())

        val empty = diagramPreview(EditableDiagram())
        assertTrue(empty.shapes.isEmpty())
        assertTrue(empty.connectors.isEmpty())
        assertTrue(empty.groups.isEmpty())
        assertTrue(empty.skippedElementIds.isEmpty())
    }
}
