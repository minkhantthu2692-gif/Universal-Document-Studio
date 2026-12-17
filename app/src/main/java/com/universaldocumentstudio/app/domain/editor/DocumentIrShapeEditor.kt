package com.universaldocumentstudio.app.domain.editor

import com.universaldocumentstudio.app.domain.ir.Bounds
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.ElementType

/** Typed outcomes of mapping Document IR visual elements into the editable shape/diagram model. */
enum class ShapeMappingFailure {
    UNSUPPORTED_ELEMENT_TYPE,
    MISSING_SHAPE_PAYLOAD,
    MISSING_CONNECTOR_PAYLOAD,
    MISSING_GROUP_PAYLOAD,
    ELEMENT_KIND_MISMATCH,
    ELEMENT_ID_MISMATCH,
    BLANK_ELEMENT_ID,
    INVALID_BOUNDS,
    INVALID_ROTATION,
    INVALID_STROKE_WIDTH,
    INVALID_COLOR_ARGB,
    DUPLICATE_CHILD_ID,
    SELF_REFERENCE,
}

sealed interface ShapeMappingOutcome {
    data class Success(val element: EditableDiagramElement) : ShapeMappingOutcome

    data class Failure(val reason: ShapeMappingFailure) : ShapeMappingOutcome
}

sealed interface ShapeElementOutcome {
    data class Success(val element: DocumentElement) : ShapeElementOutcome

    data class Failure(val reason: ShapeMappingFailure) : ShapeElementOutcome
}

/**
 * Maps Document IR `SHAPE`, `CONNECTOR` and `GROUP` elements to the editable model and back
 * without mutating the source element.
 *
 * Mapping never invents geometry, colours, strokes, rotations, path data or references. The source
 * payload and source bounds are retained so unedited values round-trip exactly, including
 * extensions, source mappings, confidence and element metadata. Only fields the user changed are
 * rewritten when the element is produced again. Path data is kept as text and is never parsed.
 */
object DocumentIrShapeEditor {
    fun fromElement(element: DocumentElement): ShapeMappingOutcome {
        if (element.id.isBlank()) {
            return ShapeMappingOutcome.Failure(ShapeMappingFailure.BLANK_ELEMENT_ID)
        }
        return when (element.type) {
            ElementType.SHAPE -> fromShapeElement(element)
            ElementType.CONNECTOR -> fromConnectorElement(element)
            ElementType.GROUP -> fromGroupElement(element)
            else -> ShapeMappingOutcome.Failure(ShapeMappingFailure.UNSUPPORTED_ELEMENT_TYPE)
        }
    }

    fun toElement(
        element: DocumentElement,
        editable: EditableDiagramElement,
    ): ShapeElementOutcome {
        if (element.id.isBlank()) {
            return ShapeElementOutcome.Failure(ShapeMappingFailure.BLANK_ELEMENT_ID)
        }
        return when (element.type) {
            ElementType.SHAPE -> toShapeElement(element, editable)
            ElementType.CONNECTOR -> toConnectorElement(element, editable)
            ElementType.GROUP -> toGroupElement(element, editable)
            else -> ShapeElementOutcome.Failure(ShapeMappingFailure.UNSUPPORTED_ELEMENT_TYPE)
        }
    }

    private fun fromShapeElement(element: DocumentElement): ShapeMappingOutcome {
        val payload = element.shape
            ?: return ShapeMappingOutcome.Failure(ShapeMappingFailure.MISSING_SHAPE_PAYLOAD)
        if (!payload.rotationDegrees.isFinite()) {
            return ShapeMappingOutcome.Failure(ShapeMappingFailure.INVALID_ROTATION)
        }
        payload.strokeWidthPt?.let { width ->
            if (!width.isFinite() || width < 0.0) {
                return ShapeMappingOutcome.Failure(ShapeMappingFailure.INVALID_STROKE_WIDTH)
            }
        }
        if (!isValidColor(payload.fillColorArgb) || !isValidColor(payload.strokeColorArgb)) {
            return ShapeMappingOutcome.Failure(ShapeMappingFailure.INVALID_COLOR_ARGB)
        }
        val bounds = element.bounds
        if (bounds != null && !isValidBounds(bounds)) {
            return ShapeMappingOutcome.Failure(ShapeMappingFailure.INVALID_BOUNDS)
        }
        return ShapeMappingOutcome.Success(
            EditableShape(
                elementId = element.id,
                kind = payload.kind,
                bounds = bounds,
                pathData = payload.pathData.orEmpty(),
                fillColorArgb = payload.fillColorArgb,
                strokeColorArgb = payload.strokeColorArgb,
                strokeWidthPt = payload.strokeWidthPt,
                rotationDegrees = EditableShape.normalizeRotationDegrees(payload.rotationDegrees),
                zIndex = payload.zIndex,
                sourceShape = payload,
                sourceBounds = bounds,
            ),
        )
    }

    private fun fromConnectorElement(element: DocumentElement): ShapeMappingOutcome {
        val payload = element.connector
            ?: return ShapeMappingOutcome.Failure(ShapeMappingFailure.MISSING_CONNECTOR_PAYLOAD)
        payload.strokeWidthPt?.let { width ->
            if (!width.isFinite() || width < 0.0) {
                return ShapeMappingOutcome.Failure(ShapeMappingFailure.INVALID_STROKE_WIDTH)
            }
        }
        if (!isValidColor(payload.strokeColorArgb)) {
            return ShapeMappingOutcome.Failure(ShapeMappingFailure.INVALID_COLOR_ARGB)
        }
        val from = payload.fromElementId
        val to = payload.toElementId
        if (from?.isBlank() == true || to?.isBlank() == true) {
            return ShapeMappingOutcome.Failure(ShapeMappingFailure.BLANK_ELEMENT_ID)
        }
        if (from == element.id || to == element.id) {
            return ShapeMappingOutcome.Failure(ShapeMappingFailure.SELF_REFERENCE)
        }
        return ShapeMappingOutcome.Success(
            EditableConnector(
                elementId = element.id,
                fromElementId = from,
                toElementId = to,
                kind = payload.kind,
                strokeColorArgb = payload.strokeColorArgb,
                strokeWidthPt = payload.strokeWidthPt,
                sourceConnector = payload,
            ),
        )
    }

    private fun fromGroupElement(element: DocumentElement): ShapeMappingOutcome {
        val payload = element.group
            ?: return ShapeMappingOutcome.Failure(ShapeMappingFailure.MISSING_GROUP_PAYLOAD)
        val seen = LinkedHashSet<String>()
        for (childId in payload.childElementIds) {
            if (childId.isBlank()) {
                return ShapeMappingOutcome.Failure(ShapeMappingFailure.BLANK_ELEMENT_ID)
            }
            if (childId == element.id) {
                return ShapeMappingOutcome.Failure(ShapeMappingFailure.SELF_REFERENCE)
            }
            if (!seen.add(childId)) {
                return ShapeMappingOutcome.Failure(ShapeMappingFailure.DUPLICATE_CHILD_ID)
            }
        }
        return ShapeMappingOutcome.Success(
            EditableGroup(
                elementId = element.id,
                childElementIds = payload.childElementIds,
                expanded = payload.expanded,
                sourceGroup = payload,
            ),
        )
    }

    private fun toShapeElement(
        element: DocumentElement,
        editable: EditableDiagramElement,
    ): ShapeElementOutcome {
        if (editable !is EditableShape) {
            return ShapeElementOutcome.Failure(ShapeMappingFailure.ELEMENT_KIND_MISMATCH)
        }
        val source = element.shape
            ?: return ShapeElementOutcome.Failure(ShapeMappingFailure.MISSING_SHAPE_PAYLOAD)
        if (editable.elementId != element.id) {
            return ShapeElementOutcome.Failure(ShapeMappingFailure.ELEMENT_ID_MISMATCH)
        }
        if (!source.rotationDegrees.isFinite()) {
            return ShapeElementOutcome.Failure(ShapeMappingFailure.INVALID_ROTATION)
        }
        val sourceRotation = EditableShape.normalizeRotationDegrees(source.rotationDegrees)
        val rotation = if (editable.rotationDegrees == sourceRotation) {
            source.rotationDegrees
        } else {
            editable.rotationDegrees
        }
        val payload = source.copy(
            kind = editable.kind,
            pathData = rewriteText(editable.pathData, source.pathData),
            fillColorArgb = editable.fillColorArgb,
            strokeColorArgb = editable.strokeColorArgb,
            strokeWidthPt = editable.strokeWidthPt,
            rotationDegrees = rotation,
            zIndex = editable.zIndex,
        )
        val bounds = if (editable.bounds == editable.sourceBounds) {
            element.bounds
        } else {
            editable.bounds
        }
        return ShapeElementOutcome.Success(
            element.copy(shape = payload, bounds = bounds),
        )
    }

    private fun toConnectorElement(
        element: DocumentElement,
        editable: EditableDiagramElement,
    ): ShapeElementOutcome {
        if (editable !is EditableConnector) {
            return ShapeElementOutcome.Failure(ShapeMappingFailure.ELEMENT_KIND_MISMATCH)
        }
        val source = element.connector
            ?: return ShapeElementOutcome.Failure(ShapeMappingFailure.MISSING_CONNECTOR_PAYLOAD)
        if (editable.elementId != element.id) {
            return ShapeElementOutcome.Failure(ShapeMappingFailure.ELEMENT_ID_MISMATCH)
        }
        val payload = source.copy(
            fromElementId = editable.fromElementId,
            toElementId = editable.toElementId,
            kind = editable.kind,
            strokeColorArgb = editable.strokeColorArgb,
            strokeWidthPt = editable.strokeWidthPt,
        )
        return ShapeElementOutcome.Success(element.copy(connector = payload))
    }

    private fun toGroupElement(
        element: DocumentElement,
        editable: EditableDiagramElement,
    ): ShapeElementOutcome {
        if (editable !is EditableGroup) {
            return ShapeElementOutcome.Failure(ShapeMappingFailure.ELEMENT_KIND_MISMATCH)
        }
        val source = element.group
            ?: return ShapeElementOutcome.Failure(ShapeMappingFailure.MISSING_GROUP_PAYLOAD)
        if (editable.elementId != element.id) {
            return ShapeElementOutcome.Failure(ShapeMappingFailure.ELEMENT_ID_MISMATCH)
        }
        val payload = source.copy(
            childElementIds = editable.childElementIds,
            expanded = editable.expanded,
        )
        return ShapeElementOutcome.Success(element.copy(group = payload))
    }

    private fun isValidColor(value: Long?): Boolean =
        value == null || EditableShape.isValidColorArgb(value)

    private fun isValidBounds(bounds: Bounds): Boolean =
        bounds.x.isFinite() && bounds.y.isFinite() &&
            bounds.width.isFinite() && bounds.height.isFinite() &&
            bounds.width >= 0.0 && bounds.height >= 0.0

    private fun rewriteText(edited: String, source: String?): String? = when {
        edited == source.orEmpty() -> source
        edited.isEmpty() -> null
        else -> edited
    }
}
