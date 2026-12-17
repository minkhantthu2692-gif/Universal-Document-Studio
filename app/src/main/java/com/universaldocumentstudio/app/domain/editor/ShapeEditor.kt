package com.universaldocumentstudio.app.domain.editor

import com.universaldocumentstudio.app.domain.ir.Bounds
import com.universaldocumentstudio.app.domain.ir.ConnectorKind
import com.universaldocumentstudio.app.domain.ir.ConnectorPayload
import com.universaldocumentstudio.app.domain.ir.GroupPayload
import com.universaldocumentstudio.app.domain.ir.LengthUnit
import com.universaldocumentstudio.app.domain.ir.ShapeKind
import com.universaldocumentstudio.app.domain.ir.ShapePayload

/** Typed failures for editable vector shape, connector and group operations. */
enum class ShapeEditFailure {
    INVALID_BOUNDS,
    INVALID_COLOR_ARGB,
    INVALID_STROKE_WIDTH,
    INVALID_ROTATION,
    PATH_DATA_REQUIRES_PATH_KIND,
    BLANK_ELEMENT_ID,
    UNKNOWN_ELEMENT,
    DUPLICATE_CHILD_ID,
    EMPTY_CHILDREN,
    SELF_REFERENCE,
}

sealed interface ShapeEditResult {
    data class Success(val shape: EditableShape) : ShapeEditResult

    data class Failure(val reason: ShapeEditFailure) : ShapeEditResult
}

sealed interface ConnectorEditResult {
    data class Success(val connector: EditableConnector) : ConnectorEditResult

    data class Failure(val reason: ShapeEditFailure) : ConnectorEditResult
}

sealed interface GroupEditResult {
    data class Success(val group: EditableGroup) : GroupEditResult

    data class Failure(val reason: ShapeEditFailure) : GroupEditResult
}

/** Common contract of the editable diagram objects mapped from Document IR visual elements. */
sealed interface EditableDiagramElement {
    val elementId: String
    val isEdited: Boolean
}

/**
 * Compose-free editable vector shape mapped from a Document IR `SHAPE` element.
 *
 * The model is in-memory only. It retains [sourceShape] and [sourceBounds] so unedited values,
 * extensions, source mappings, confidence and element metadata round-trip unchanged. Rotation is
 * normalized into [0, 360) for editing while the raw source value is kept when the user did not
 * rotate the shape. Path data is stored as text and is never parsed, validated or invented.
 */
data class EditableShape(
    override val elementId: String,
    val kind: ShapeKind = ShapeKind.RECTANGLE,
    val bounds: Bounds? = null,
    val pathData: String = "",
    val fillColorArgb: Long? = null,
    val strokeColorArgb: Long? = null,
    val strokeWidthPt: Double? = null,
    val rotationDegrees: Double = 0.0,
    val zIndex: Int = 0,
    val sourceShape: ShapePayload,
    val sourceBounds: Bounds? = null,
) : EditableDiagramElement {
    init {
        require(elementId.isNotBlank()) { "elementId must not be blank" }
        require(rotationDegrees.isFinite()) { "rotationDegrees must be finite" }
        require(rotationDegrees >= 0.0 && rotationDegrees < 360.0) {
            "rotationDegrees must be normalized into 0.0..<360.0"
        }
        fillColorArgb?.let { require(isValidColorArgb(it)) { "fill colour must be a valid ARGB value" } }
        strokeColorArgb?.let { require(isValidColorArgb(it)) { "stroke colour must be a valid ARGB value" } }
        strokeWidthPt?.let {
            require(it.isFinite() && it >= 0.0) { "stroke width must be finite and not negative" }
        }
        bounds?.let { requireBoundsValid(it) }
    }

    val sourceRotationDegrees: Double
        get() = if (sourceShape.rotationDegrees.isFinite()) {
            normalizeRotationDegrees(sourceShape.rotationDegrees)
        } else {
            sourceShape.rotationDegrees
        }

    override val isEdited: Boolean
        get() = kind != sourceShape.kind ||
            bounds != sourceBounds ||
            pathData != sourceShape.pathData.orEmpty() ||
            fillColorArgb != sourceShape.fillColorArgb ||
            strokeColorArgb != sourceShape.strokeColorArgb ||
            strokeWidthPt != sourceShape.strokeWidthPt ||
            rotationDegrees != sourceRotationDegrees ||
            zIndex != sourceShape.zIndex

    fun withKind(kind: ShapeKind): ShapeEditResult {
        if (kind == this.kind) return ShapeEditResult.Success(this)
        return ShapeEditResult.Success(copy(kind = kind))
    }

    /** Replaces the shape bounds. Bounds must be finite with a non-negative width and height. */
    fun withBounds(
        x: Double,
        y: Double,
        width: Double,
        height: Double,
        unit: LengthUnit = bounds?.unit ?: LengthUnit.POINT,
    ): ShapeEditResult {
        if (!x.isFinite() || !y.isFinite() || !width.isFinite() || !height.isFinite()) {
            return ShapeEditResult.Failure(ShapeEditFailure.INVALID_BOUNDS)
        }
        if (width < 0.0 || height < 0.0) {
            return ShapeEditResult.Failure(ShapeEditFailure.INVALID_BOUNDS)
        }
        val next = Bounds(x = x, y = y, width = width, height = height, unit = unit)
        if (next == bounds) return ShapeEditResult.Success(this)
        return ShapeEditResult.Success(copy(bounds = next))
    }

    /** Clears the recorded bounds; the preview skips shapes without bounds. */
    fun withoutBounds(): ShapeEditResult {
        if (bounds == null) return ShapeEditResult.Success(this)
        return ShapeEditResult.Success(copy(bounds = null))
    }

    /** Path data is editable only for [ShapeKind.PATH]; other kinds keep their source value. */
    fun withPathData(value: String): ShapeEditResult {
        if (kind != ShapeKind.PATH && value != pathData) {
            return ShapeEditResult.Failure(ShapeEditFailure.PATH_DATA_REQUIRES_PATH_KIND)
        }
        if (value == pathData) return ShapeEditResult.Success(this)
        return ShapeEditResult.Success(copy(pathData = value))
    }

    fun withFillColor(argb: Long?): ShapeEditResult {
        if (argb != null && !isValidColorArgb(argb)) {
            return ShapeEditResult.Failure(ShapeEditFailure.INVALID_COLOR_ARGB)
        }
        if (argb == fillColorArgb) return ShapeEditResult.Success(this)
        return ShapeEditResult.Success(copy(fillColorArgb = argb))
    }

    fun withStrokeColor(argb: Long?): ShapeEditResult {
        if (argb != null && !isValidColorArgb(argb)) {
            return ShapeEditResult.Failure(ShapeEditFailure.INVALID_COLOR_ARGB)
        }
        if (argb == strokeColorArgb) return ShapeEditResult.Success(this)
        return ShapeEditResult.Success(copy(strokeColorArgb = argb))
    }

    fun withStrokeWidth(widthPt: Double?): ShapeEditResult {
        if (widthPt != null && (!widthPt.isFinite() || widthPt < 0.0)) {
            return ShapeEditResult.Failure(ShapeEditFailure.INVALID_STROKE_WIDTH)
        }
        if (widthPt == strokeWidthPt) return ShapeEditResult.Success(this)
        return ShapeEditResult.Success(copy(strokeWidthPt = widthPt))
    }

    /** Rotates the shape, normalizing finite values into [0, 360). */
    fun withRotation(degrees: Double): ShapeEditResult {
        if (!degrees.isFinite()) return ShapeEditResult.Failure(ShapeEditFailure.INVALID_ROTATION)
        val normalized = normalizeRotationDegrees(degrees)
        if (normalized == rotationDegrees) return ShapeEditResult.Success(this)
        return ShapeEditResult.Success(copy(rotationDegrees = normalized))
    }

    fun withZIndex(index: Int): ShapeEditResult {
        if (index == zIndex) return ShapeEditResult.Success(this)
        return ShapeEditResult.Success(copy(zIndex = index))
    }

    companion object {
        const val MAX_ARGB: Long = 0xFFFFFFFFL

        fun isValidColorArgb(value: Long): Boolean = value in 0L..MAX_ARGB

        fun normalizeRotationDegrees(degrees: Double): Double {
            require(degrees.isFinite()) { "rotationDegrees must be finite" }
            val normalized = ((degrees % 360.0) + 360.0) % 360.0
            return if (normalized == 0.0) 0.0 else normalized
        }

        internal fun requireBoundsValid(bounds: Bounds) {
            require(
                bounds.x.isFinite() && bounds.y.isFinite() &&
                    bounds.width.isFinite() && bounds.height.isFinite(),
            ) { "bounds must be finite" }
            require(bounds.width >= 0.0 && bounds.height >= 0.0) {
                "bounds width and height must not be negative"
            }
        }
    }
}

/**
 * Compose-free editable connector mapped from a Document IR `CONNECTOR` element.
 *
 * Endpoints reference other diagram element ids. Endpoint edits are validated against the
 * caller's known element inventory so a connector never silently points at a missing element.
 */
data class EditableConnector(
    override val elementId: String,
    val fromElementId: String? = null,
    val toElementId: String? = null,
    val kind: ConnectorKind = ConnectorKind.STRAIGHT,
    val strokeColorArgb: Long? = null,
    val strokeWidthPt: Double? = null,
    val sourceConnector: ConnectorPayload,
) : EditableDiagramElement {
    init {
        require(elementId.isNotBlank()) { "elementId must not be blank" }
        strokeColorArgb?.let { require(EditableShape.isValidColorArgb(it)) { "stroke colour must be a valid ARGB value" } }
        strokeWidthPt?.let {
            require(it.isFinite() && it >= 0.0) { "stroke width must be finite and not negative" }
        }
    }

    override val isEdited: Boolean
        get() = fromElementId != sourceConnector.fromElementId ||
            toElementId != sourceConnector.toElementId ||
            kind != sourceConnector.kind ||
            strokeColorArgb != sourceConnector.strokeColorArgb ||
            strokeWidthPt != sourceConnector.strokeWidthPt

    fun withKind(kind: ConnectorKind): ConnectorEditResult {
        if (kind == this.kind) return ConnectorEditResult.Success(this)
        return ConnectorEditResult.Success(copy(kind = kind))
    }

    fun withStrokeColor(argb: Long?): ConnectorEditResult {
        if (argb != null && !EditableShape.isValidColorArgb(argb)) {
            return ConnectorEditResult.Failure(ShapeEditFailure.INVALID_COLOR_ARGB)
        }
        if (argb == strokeColorArgb) return ConnectorEditResult.Success(this)
        return ConnectorEditResult.Success(copy(strokeColorArgb = argb))
    }

    fun withStrokeWidth(widthPt: Double?): ConnectorEditResult {
        if (widthPt != null && (!widthPt.isFinite() || widthPt < 0.0)) {
            return ConnectorEditResult.Failure(ShapeEditFailure.INVALID_STROKE_WIDTH)
        }
        if (widthPt == strokeWidthPt) return ConnectorEditResult.Success(this)
        return ConnectorEditResult.Success(copy(strokeWidthPt = widthPt))
    }

    fun withFromElement(
        elementId: String?,
        knownElementIds: Set<String>,
    ): ConnectorEditResult = withEndpoints(elementId, toElementId, knownElementIds)

    fun withToElement(
        elementId: String?,
        knownElementIds: Set<String>,
    ): ConnectorEditResult = withEndpoints(fromElementId, elementId, knownElementIds)

    /** Sets both endpoints. A non-null endpoint must exist in [knownElementIds]. */
    fun withEndpoints(
        fromElementId: String?,
        toElementId: String?,
        knownElementIds: Set<String>,
    ): ConnectorEditResult {
        for (endpoint in listOf(fromElementId, toElementId)) {
            if (endpoint == null) continue
            if (endpoint.isBlank()) return ConnectorEditResult.Failure(ShapeEditFailure.BLANK_ELEMENT_ID)
            if (endpoint !in knownElementIds) {
                return ConnectorEditResult.Failure(ShapeEditFailure.UNKNOWN_ELEMENT)
            }
        }
        if (fromElementId == this.fromElementId && toElementId == this.toElementId) {
            return ConnectorEditResult.Success(this)
        }
        return ConnectorEditResult.Success(
            copy(fromElementId = fromElementId, toElementId = toElementId),
        )
    }
}

/**
 * Compose-free editable group mapped from a Document IR `GROUP` element.
 *
 * A group lists child element ids. Child edits refuse blanks, duplicates, self references,
 * unknown elements and an empty child list, so grouping never creates a dead container.
 */
data class EditableGroup(
    override val elementId: String,
    val childElementIds: List<String> = emptyList(),
    val expanded: Boolean = true,
    val sourceGroup: GroupPayload,
) : EditableDiagramElement {
    init {
        require(elementId.isNotBlank()) { "elementId must not be blank" }
    }

    override val isEdited: Boolean
        get() = childElementIds != sourceGroup.childElementIds ||
            expanded != sourceGroup.expanded

    fun withExpanded(expanded: Boolean): GroupEditResult {
        if (expanded == this.expanded) return GroupEditResult.Success(this)
        return GroupEditResult.Success(copy(expanded = expanded))
    }

    fun withChildren(
        childElementIds: List<String>,
        knownElementIds: Set<String>,
    ): GroupEditResult {
        if (childElementIds.isEmpty()) {
            return GroupEditResult.Failure(ShapeEditFailure.EMPTY_CHILDREN)
        }
        val seen = LinkedHashSet<String>()
        for (childId in childElementIds) {
            if (childId.isBlank()) return GroupEditResult.Failure(ShapeEditFailure.BLANK_ELEMENT_ID)
            if (childId == elementId) return GroupEditResult.Failure(ShapeEditFailure.SELF_REFERENCE)
            if (!seen.add(childId)) return GroupEditResult.Failure(ShapeEditFailure.DUPLICATE_CHILD_ID)
            if (childId !in knownElementIds) {
                return GroupEditResult.Failure(ShapeEditFailure.UNKNOWN_ELEMENT)
            }
        }
        if (childElementIds == this.childElementIds) return GroupEditResult.Success(this)
        return GroupEditResult.Success(copy(childElementIds = childElementIds))
    }
}

/**
 * In-memory diagram snapshot used by the editor screen and its bounded history.
 *
 * Snapshot helpers replace an object with the same id or append a new one; they never mutate
 * the previous snapshot.
 */
data class EditableDiagram(
    val shapes: List<EditableShape> = emptyList(),
    val connectors: List<EditableConnector> = emptyList(),
    val groups: List<EditableGroup> = emptyList(),
) {
    val elements: List<EditableDiagramElement>
        get() = shapes + connectors + groups

    val elementIds: Set<String>
        get() = elements.mapTo(LinkedHashSet()) { it.elementId }

    val isEmpty: Boolean
        get() = shapes.isEmpty() && connectors.isEmpty() && groups.isEmpty()

    val isEdited: Boolean
        get() = elements.any { it.isEdited }

    fun element(elementId: String): EditableDiagramElement? =
        elements.firstOrNull { it.elementId == elementId }

    fun shape(elementId: String): EditableShape? = shapes.firstOrNull { it.elementId == elementId }

    fun connector(elementId: String): EditableConnector? =
        connectors.firstOrNull { it.elementId == elementId }

    fun group(elementId: String): EditableGroup? = groups.firstOrNull { it.elementId == elementId }

    fun withShape(shape: EditableShape): EditableDiagram {
        val index = shapes.indexOfFirst { it.elementId == shape.elementId }
        val next = if (index >= 0) {
            shapes.toMutableList().also { it[index] = shape }
        } else {
            shapes + shape
        }
        return copy(shapes = next)
    }

    fun withConnector(connector: EditableConnector): EditableDiagram {
        val index = connectors.indexOfFirst { it.elementId == connector.elementId }
        val next = if (index >= 0) {
            connectors.toMutableList().also { it[index] = connector }
        } else {
            connectors + connector
        }
        return copy(connectors = next)
    }

    fun withGroup(group: EditableGroup): EditableDiagram {
        val index = groups.indexOfFirst { it.elementId == group.elementId }
        val next = if (index >= 0) {
            groups.toMutableList().also { it[index] = group }
        } else {
            groups + group
        }
        return copy(groups = next)
    }
}

/** Bounded in-memory snapshot history for diagram edits. P3.9 replaces this with commands. */
class DiagramEditorHistory(initial: EditableDiagram, limit: Int = 100) {
    init { require(limit > 0) { "history limit must be positive" } }
    private val limit = limit
    private val undoStack = ArrayDeque<EditableDiagram>()
    private val redoStack = ArrayDeque<EditableDiagram>()

    var current: EditableDiagram = initial
        private set

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun record(next: EditableDiagram): EditableDiagram {
        if (next == current) return current
        undoStack.addLast(current)
        while (undoStack.size > limit) undoStack.removeFirst()
        redoStack.clear()
        current = next
        return current
    }

    fun undo(): EditableDiagram? {
        val previous = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(current)
        current = previous
        return current
    }

    fun redo(): EditableDiagram? {
        val next = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(current)
        current = next
        return current
    }

    fun reset(diagram: EditableDiagram): EditableDiagram {
        undoStack.clear()
        redoStack.clear()
        current = diagram
        return current
    }
}
