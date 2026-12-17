package com.universaldocumentstudio.app.ui.editor

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.domain.editor.ConnectorEditResult
import com.universaldocumentstudio.app.domain.editor.DiagramEditorHistory
import com.universaldocumentstudio.app.domain.editor.DiagramPreview
import com.universaldocumentstudio.app.domain.editor.DocumentIrShapeEditor
import com.universaldocumentstudio.app.domain.editor.EditableConnector
import com.universaldocumentstudio.app.domain.editor.EditableDiagram
import com.universaldocumentstudio.app.domain.editor.EditableDiagramElement
import com.universaldocumentstudio.app.domain.editor.EditableGroup
import com.universaldocumentstudio.app.domain.editor.EditableShape
import com.universaldocumentstudio.app.domain.editor.GroupEditResult
import com.universaldocumentstudio.app.domain.editor.ShapeEditFailure
import com.universaldocumentstudio.app.domain.editor.ShapeEditResult
import com.universaldocumentstudio.app.domain.editor.ShapeMappingOutcome
import com.universaldocumentstudio.app.domain.editor.diagramPreview
import com.universaldocumentstudio.app.domain.ir.Bounds
import com.universaldocumentstudio.app.domain.ir.ConnectorKind
import com.universaldocumentstudio.app.domain.ir.ConnectorPayload
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.GroupPayload
import com.universaldocumentstudio.app.domain.ir.LengthUnit
import com.universaldocumentstudio.app.domain.ir.ShapeKind
import com.universaldocumentstudio.app.domain.ir.ShapePayload
import com.universaldocumentstudio.app.ui.theme.StudioSpacing
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object ShapeEditorTestTags {
    const val SURFACE = "production-shape-editor"
    const val PREVIEW = "production-shape-preview"
    const val UNDO = "production-shape-undo"
    const val REDO = "production-shape-redo"
    const val LOAD_SAMPLE = "production-shape-load-sample"
    const val CLEAR = "production-shape-clear"
    const val ERROR = "production-shape-error"
    const val BOUNDS_X = "production-shape-bounds-x"
    const val BOUNDS_Y = "production-shape-bounds-y"
    const val BOUNDS_WIDTH = "production-shape-bounds-width"
    const val BOUNDS_HEIGHT = "production-shape-bounds-height"
    const val STROKE_WIDTH = "production-shape-stroke-width"
    const val ROTATION = "production-shape-rotation"
    const val ROTATE_LEFT = "production-shape-rotate-left"
    const val ROTATE_RIGHT = "production-shape-rotate-right"
    const val RESET_ROTATION = "production-shape-reset-rotation"
    const val SEND_BACKWARD = "production-shape-send-backward"
    const val BRING_FORWARD = "production-shape-bring-forward"
    const val PATH_DATA = "production-shape-path-data"
    const val GROUP_EXPANDED = "production-shape-group-expanded"

    fun element(elementId: String): String = "production-shape-element-$elementId"

    fun shapeKind(kind: ShapeKind): String = "production-shape-kind-${kind.name.lowercase()}"

    fun connectorKind(kind: ConnectorKind): String =
        "production-shape-connector-kind-${kind.name.lowercase()}"

    fun fillColor(option: ShapePaletteColor): String =
        "production-shape-fill-${option.name.lowercase()}"

    fun strokeColor(option: ShapePaletteColor): String =
        "production-shape-stroke-${option.name.lowercase()}"
}

/** Small content palette for shape fill and stroke. UI chrome uses Material 3 colour roles only. */
enum class ShapePaletteColor(val argb: Long?) {
    NONE(null),
    BLUE(0xFF1565C0L),
    TEAL(0xFF00796BL),
    AMBER(0xFFF9A825L),
    RED(0xFFC62828L),
    INK(0xFF1C1B1FL),
}

@StringRes
private fun ShapePaletteColor.labelRes(): Int = when (this) {
    ShapePaletteColor.NONE -> R.string.shape_editor_color_none
    ShapePaletteColor.BLUE -> R.string.shape_editor_color_blue
    ShapePaletteColor.TEAL -> R.string.shape_editor_color_teal
    ShapePaletteColor.AMBER -> R.string.shape_editor_color_amber
    ShapePaletteColor.RED -> R.string.shape_editor_color_red
    ShapePaletteColor.INK -> R.string.shape_editor_color_ink
}

@StringRes
private fun ShapeKind.labelRes(): Int = when (this) {
    ShapeKind.RECTANGLE -> R.string.shape_editor_shape_kind_rectangle
    ShapeKind.ELLIPSE -> R.string.shape_editor_shape_kind_ellipse
    ShapeKind.LINE -> R.string.shape_editor_shape_kind_line
    ShapeKind.PATH -> R.string.shape_editor_shape_kind_path
    ShapeKind.TEXT_BOX -> R.string.shape_editor_shape_kind_text_box
    ShapeKind.OTHER -> R.string.shape_editor_shape_kind_other
    ShapeKind.UNKNOWN -> R.string.shape_editor_shape_kind_unknown
}

@StringRes
private fun ConnectorKind.labelRes(): Int = when (this) {
    ConnectorKind.STRAIGHT -> R.string.shape_editor_connector_kind_straight
    ConnectorKind.ELBOW -> R.string.shape_editor_connector_kind_elbow
    ConnectorKind.CURVED -> R.string.shape_editor_connector_kind_curved
    ConnectorKind.UNKNOWN -> R.string.shape_editor_connector_kind_unknown
}

@StringRes
private fun ShapeEditFailure.messageRes(): Int = when (this) {
    ShapeEditFailure.INVALID_BOUNDS -> R.string.shape_error_invalid_bounds
    ShapeEditFailure.INVALID_COLOR_ARGB -> R.string.shape_error_invalid_color
    ShapeEditFailure.INVALID_STROKE_WIDTH -> R.string.shape_error_invalid_stroke_width
    ShapeEditFailure.INVALID_ROTATION -> R.string.shape_error_invalid_rotation
    ShapeEditFailure.PATH_DATA_REQUIRES_PATH_KIND -> R.string.shape_error_path_requires_path_kind
    ShapeEditFailure.BLANK_ELEMENT_ID -> R.string.shape_error_blank_element_id
    ShapeEditFailure.UNKNOWN_ELEMENT -> R.string.shape_error_unknown_element
    ShapeEditFailure.DUPLICATE_CHILD_ID -> R.string.shape_error_duplicate_child
    ShapeEditFailure.EMPTY_CHILDREN -> R.string.shape_error_empty_children
    ShapeEditFailure.SELF_REFERENCE -> R.string.shape_error_self_reference
}

private fun mapSampleElement(element: DocumentElement): EditableDiagramElement =
    when (val outcome = DocumentIrShapeEditor.fromElement(element)) {
        is ShapeMappingOutcome.Success -> outcome.element
        is ShapeMappingOutcome.Failure -> error("Sample diagram element must map: ${outcome.reason}")
    }

/** Synthetic in-memory diagram sample: two shapes, a connector and a group. */
fun sampleEditableDiagram(): EditableDiagram {
    val shapeStart = mapSampleElement(
        DocumentElement(
            id = "shape-start",
            type = ElementType.SHAPE,
            bounds = Bounds(40.0, 60.0, 160.0, 80.0, LengthUnit.POINT),
            shape = ShapePayload(
                kind = ShapeKind.RECTANGLE,
                fillColorArgb = ShapePaletteColor.BLUE.argb,
                strokeColorArgb = ShapePaletteColor.INK.argb,
                strokeWidthPt = 1.5,
                zIndex = 0,
            ),
        ),
    ) as EditableShape
    val shapeDecision = mapSampleElement(
        DocumentElement(
            id = "shape-decision",
            type = ElementType.SHAPE,
            bounds = Bounds(260.0, 40.0, 160.0, 120.0, LengthUnit.POINT),
            shape = ShapePayload(
                kind = ShapeKind.ELLIPSE,
                fillColorArgb = ShapePaletteColor.AMBER.argb,
                strokeColorArgb = ShapePaletteColor.INK.argb,
                strokeWidthPt = 1.5,
                zIndex = 1,
            ),
        ),
    ) as EditableShape
    val connectorFlow = mapSampleElement(
        DocumentElement(
            id = "connector-flow",
            type = ElementType.CONNECTOR,
            connector = ConnectorPayload(
                fromElementId = "shape-start",
                toElementId = "shape-decision",
                kind = ConnectorKind.STRAIGHT,
                strokeColorArgb = ShapePaletteColor.INK.argb,
                strokeWidthPt = 1.5,
            ),
        ),
    ) as EditableConnector
    val groupFlow = mapSampleElement(
        DocumentElement(
            id = "group-flow",
            type = ElementType.GROUP,
            group = GroupPayload(
                childElementIds = listOf("shape-start", "shape-decision", "connector-flow"),
                expanded = true,
            ),
        ),
    ) as EditableGroup
    return EditableDiagram(
        shapes = listOf(shapeStart, shapeDecision),
        connectors = listOf(connectorFlow),
        groups = listOf(groupFlow),
    )
}

private class ShapeEditorState(initial: EditableDiagram) {
    var diagram by mutableStateOf(initial)
        private set
    var selectedId by mutableStateOf(initial.elements.firstOrNull()?.elementId)
        private set
    var error by mutableStateOf<ShapeEditFailure?>(null)
        private set
    private val history = DiagramEditorHistory(initial)

    val canUndo: Boolean get() = history.canUndo
    val canRedo: Boolean get() = history.canRedo

    fun select(elementId: String) {
        if (diagram.element(elementId) == null) return
        selectedId = elementId
        error = null
    }

    fun editShape(elementId: String, block: EditableShape.() -> ShapeEditResult) {
        val shape = diagram.shape(elementId) ?: return
        when (val result = block(shape)) {
            is ShapeEditResult.Success -> apply(diagram.withShape(result.shape))
            is ShapeEditResult.Failure -> error = result.reason
        }
    }

    fun editConnector(elementId: String, block: EditableConnector.() -> ConnectorEditResult) {
        val connector = diagram.connector(elementId) ?: return
        when (val result = block(connector)) {
            is ConnectorEditResult.Success -> apply(diagram.withConnector(result.connector))
            is ConnectorEditResult.Failure -> error = result.reason
        }
    }

    fun editGroup(elementId: String, block: EditableGroup.() -> GroupEditResult) {
        val group = diagram.group(elementId) ?: return
        when (val result = block(group)) {
            is GroupEditResult.Success -> apply(diagram.withGroup(result.group))
            is GroupEditResult.Failure -> error = result.reason
        }
    }

    fun undo() {
        history.undo()?.let {
            error = null
            diagram = it
            ensureSelection()
        }
    }

    fun redo() {
        history.redo()?.let {
            error = null
            diagram = it
            ensureSelection()
        }
    }

    fun loadSample() {
        val next = sampleEditableDiagram()
        error = null
        history.reset(next)
        diagram = next
        selectedId = next.elements.firstOrNull()?.elementId
    }

    fun clear() {
        error = null
        selectedId = null
        diagram = history.record(EditableDiagram())
    }

    private fun apply(next: EditableDiagram) {
        error = null
        diagram = history.record(next)
    }

    private fun ensureSelection() {
        val current = selectedId
        if (current == null || diagram.element(current) == null) {
            selectedId = diagram.elements.firstOrNull()?.elementId
        }
    }
}

@Composable
fun ShapeEditorRoute(modifier: Modifier = Modifier) {
    val state = remember { ShapeEditorState(sampleEditableDiagram()) }
    ShapeEditorScreen(
        diagram = state.diagram,
        selectedElementId = state.selectedId,
        canUndo = state.canUndo,
        canRedo = state.canRedo,
        error = state.error,
        onSelectElement = state::select,
        onShapeKindChange = { id, kind -> state.editShape(id) { withKind(kind) } },
        onShapeBoundsChange = { id, x, y, width, height ->
            state.editShape(id) { withBounds(x, y, width, height) }
        },
        onShapeFillChange = { id, argb -> state.editShape(id) { withFillColor(argb) } },
        onShapeStrokeChange = { id, argb -> state.editShape(id) { withStrokeColor(argb) } },
        onShapeStrokeWidthChange = { id, width ->
            state.editShape(id) { withStrokeWidth(width) }
        },
        onShapeRotationChange = { id, degrees -> state.editShape(id) { withRotation(degrees) } },
        onShapePathDataChange = { id, data -> state.editShape(id) { withPathData(data) } },
        onShapeZIndexChange = { id, index -> state.editShape(id) { withZIndex(index) } },
        onConnectorKindChange = { id, kind -> state.editConnector(id) { withKind(kind) } },
        onConnectorStrokeColorChange = { id, argb ->
            state.editConnector(id) { withStrokeColor(argb) }
        },
        onConnectorStrokeWidthChange = { id, width ->
            state.editConnector(id) { withStrokeWidth(width) }
        },
        onGroupExpandedChange = { id, expanded ->
            state.editGroup(id) { withExpanded(expanded) }
        },
        onUndo = state::undo,
        onRedo = state::redo,
        onLoadSample = state::loadSample,
        onClear = state::clear,
        modifier = modifier,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShapeEditorScreen(
    diagram: EditableDiagram,
    selectedElementId: String?,
    canUndo: Boolean,
    canRedo: Boolean,
    error: ShapeEditFailure?,
    onSelectElement: (String) -> Unit,
    onShapeKindChange: (String, ShapeKind) -> Unit,
    onShapeBoundsChange: (String, Double, Double, Double, Double) -> Unit,
    onShapeFillChange: (String, Long?) -> Unit,
    onShapeStrokeChange: (String, Long?) -> Unit,
    onShapeStrokeWidthChange: (String, Double?) -> Unit,
    onShapeRotationChange: (String, Double) -> Unit,
    onShapePathDataChange: (String, String) -> Unit,
    onShapeZIndexChange: (String, Int) -> Unit,
    onConnectorKindChange: (String, ConnectorKind) -> Unit,
    onConnectorStrokeColorChange: (String, Long?) -> Unit,
    onConnectorStrokeWidthChange: (String, Double?) -> Unit,
    onGroupExpandedChange: (String, Boolean) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onLoadSample: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val selected = diagram.element(selectedElementId ?: "") ?: diagram.elements.firstOrNull()
    val preview = remember(diagram) { diagramPreview(diagram) }
    val hasUnrenderedShape = diagram.shapes.any {
        it.kind == ShapeKind.PATH || it.kind == ShapeKind.OTHER || it.kind == ShapeKind.UNKNOWN
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = StudioSpacing.content, vertical = StudioSpacing.large)
            .testTag(ShapeEditorTestTags.SURFACE),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        Text(
            text = stringResource(R.string.shape_editor_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        DiagramPreviewSurface(
            preview = preview,
            isEmpty = diagram.isEmpty,
            selectedId = selected?.elementId,
        )
        if (preview.skippedElementIds.isNotEmpty()) {
            Text(
                text = stringResource(R.string.shape_editor_preview_skipped_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (hasUnrenderedShape) {
            Text(
                text = stringResource(R.string.shape_editor_preview_unrendered_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (selected != null) {
            val kindLabel = when (selected) {
                is EditableShape -> stringResource(R.string.shape_editor_kind_shape)
                is EditableConnector -> stringResource(R.string.shape_editor_kind_connector)
                is EditableGroup -> stringResource(R.string.shape_editor_kind_group)
            }
            Text(
                text = kindLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = stringResource(R.string.shape_editor_preview_selected, selected.elementId),
                style = MaterialTheme.typography.titleSmall,
            )
        }
        Text(
            text = stringResource(R.string.shape_editor_elements),
            style = MaterialTheme.typography.labelLarge,
        )
        if (diagram.elements.isEmpty()) {
            Text(
                text = stringResource(R.string.shape_editor_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
                diagram.elements.forEach { element ->
                    FilterChip(
                        selected = element.elementId == selected?.elementId,
                        onClick = { onSelectElement(element.elementId) },
                        label = { Text(element.elementId) },
                        modifier = Modifier.testTag(ShapeEditorTestTags.element(element.elementId)),
                    )
                }
            }
        }
        when (selected) {
            is EditableShape -> ShapeProperties(
                shape = selected,
                onKindChange = { onShapeKindChange(selected.elementId, it) },
                onBoundsChange = { x, y, width, height ->
                    onShapeBoundsChange(selected.elementId, x, y, width, height)
                },
                onFillChange = { onShapeFillChange(selected.elementId, it) },
                onStrokeChange = { onShapeStrokeChange(selected.elementId, it) },
                onStrokeWidthChange = { onShapeStrokeWidthChange(selected.elementId, it) },
                onRotationChange = { onShapeRotationChange(selected.elementId, it) },
                onPathDataChange = { onShapePathDataChange(selected.elementId, it) },
                onZIndexChange = { onShapeZIndexChange(selected.elementId, it) },
            )

            is EditableConnector -> ConnectorProperties(
                connector = selected,
                onKindChange = { onConnectorKindChange(selected.elementId, it) },
                onStrokeColorChange = { onConnectorStrokeColorChange(selected.elementId, it) },
                onStrokeWidthChange = { onConnectorStrokeWidthChange(selected.elementId, it) },
            )

            is EditableGroup -> GroupProperties(
                group = selected,
                onExpandedChange = { onGroupExpandedChange(selected.elementId, it) },
            )

            null -> Unit
        }
        error?.let { failure ->
            Text(
                text = stringResource(failure.messageRes()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag(ShapeEditorTestTags.ERROR),
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
            TextButton(
                onClick = onUndo,
                enabled = canUndo,
                modifier = Modifier.testTag(ShapeEditorTestTags.UNDO),
            ) {
                Text(stringResource(R.string.editor_undo))
            }
            TextButton(
                onClick = onRedo,
                enabled = canRedo,
                modifier = Modifier.testTag(ShapeEditorTestTags.REDO),
            ) {
                Text(stringResource(R.string.editor_redo))
            }
            TextButton(
                onClick = onLoadSample,
                modifier = Modifier.testTag(ShapeEditorTestTags.LOAD_SAMPLE),
            ) {
                Text(stringResource(R.string.shape_editor_load_sample))
            }
            TextButton(
                onClick = onClear,
                enabled = !diagram.isEmpty,
                modifier = Modifier.testTag(ShapeEditorTestTags.CLEAR),
            ) {
                Text(stringResource(R.string.editor_clear))
            }
        }
    }
}

@Composable
private fun DiagramPreviewSurface(
    preview: DiagramPreview,
    isEmpty: Boolean,
    selectedId: String?,
) {
    val description = stringResource(R.string.shape_editor_preview_description)
    val outline = MaterialTheme.colorScheme.outline
    val primary = MaterialTheme.colorScheme.primary
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val selectionEffect = remember { PathEffect.dashPathEffect(floatArrayOf(14f, 8f)) }
    val placeholderEffect = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f)) }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 10f)
            .testTag(ShapeEditorTestTags.PREVIEW),
    ) {
        if (isEmpty || preview.shapes.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(StudioSpacing.large),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.shape_editor_preview_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(StudioSpacing.large)
                    .semantics { contentDescription = description },
            ) {
                fun xFraction(value: Float): Float = value * size.width
                fun yFraction(value: Float): Float = value * size.height

                preview.connectors.forEach { connector ->
                    val start = Offset(
                        xFraction(connector.startXFraction),
                        yFraction(connector.startYFraction),
                    )
                    val end = Offset(
                        xFraction(connector.endXFraction),
                        yFraction(connector.endYFraction),
                    )
                    val color = connector.strokeColorArgb?.let { Color(it) } ?: outline
                    val width = (connector.strokeWidthPt ?: 1.0).toFloat().coerceIn(1f, 6f) * 2f
                    val midX = (start.x + end.x) / 2f
                    when (connector.kind) {
                        ConnectorKind.STRAIGHT -> drawLine(color, start, end, strokeWidth = width)
                        ConnectorKind.ELBOW -> {
                            val path = Path().apply {
                                moveTo(start.x, start.y)
                                lineTo(midX, start.y)
                                lineTo(midX, end.y)
                                lineTo(end.x, end.y)
                            }
                            drawPath(path, color, style = Stroke(width = width))
                        }

                        ConnectorKind.CURVED -> {
                            val path = Path().apply {
                                moveTo(start.x, start.y)
                                cubicTo(midX, start.y, midX, end.y, end.x, end.y)
                            }
                            drawPath(path, color, style = Stroke(width = width))
                        }

                        ConnectorKind.UNKNOWN -> drawLine(
                            color = color,
                            start = start,
                            end = end,
                            strokeWidth = width,
                            pathEffect = placeholderEffect,
                        )
                    }
                    if (connector.elementId == selectedId) {
                        val left = minOf(start.x, end.x) - 8f
                        val top = minOf(start.y, end.y) - 8f
                        val widthBox = abs(end.x - start.x) + 16f
                        val heightBox = abs(end.y - start.y) + 16f
                        drawRect(
                            color = primary,
                            topLeft = Offset(left, top),
                            size = Size(widthBox, heightBox),
                            style = Stroke(width = 3f, pathEffect = selectionEffect),
                        )
                    }
                }

                preview.shapes.forEach { shape ->
                    val topLeft = Offset(
                        xFraction(shape.leftFraction),
                        yFraction(shape.topFraction),
                    )
                    val shapeWidth = xFraction(shape.rightFraction) - topLeft.x
                    val shapeHeight = yFraction(shape.bottomFraction) - topLeft.y
                    val shapeSize = Size(shapeWidth.coerceAtLeast(0f), shapeHeight.coerceAtLeast(0f))
                    val center = Offset(topLeft.x + shapeSize.width / 2f, topLeft.y + shapeSize.height / 2f)
                    val strokeWidth = (shape.strokeWidthPt ?: 1.0).toFloat().coerceIn(1f, 6f) * 2f
                    val strokeColor = shape.strokeColorArgb?.let { Color(it) } ?: outline
                    val fillColor = shape.fillColorArgb?.let { Color(it) }
                    rotate(degrees = shape.rotationDegrees.toFloat(), pivot = center) {
                        when (shape.kind) {
                            ShapeKind.RECTANGLE, ShapeKind.TEXT_BOX -> {
                                if (fillColor != null) drawRect(fillColor, topLeft, shapeSize)
                                drawRect(
                                    color = strokeColor,
                                    topLeft = topLeft,
                                    size = shapeSize,
                                    style = Stroke(
                                        width = strokeWidth,
                                        pathEffect = if (shape.kind == ShapeKind.TEXT_BOX) {
                                            placeholderEffect
                                        } else {
                                            null
                                        },
                                    ),
                                )
                            }

                            ShapeKind.ELLIPSE -> {
                                if (fillColor != null) drawOval(fillColor, topLeft, shapeSize)
                                drawOval(
                                    color = strokeColor,
                                    topLeft = topLeft,
                                    size = shapeSize,
                                    style = Stroke(width = strokeWidth),
                                )
                            }

                            ShapeKind.LINE -> drawLine(
                                color = strokeColor,
                                start = topLeft,
                                end = Offset(topLeft.x + shapeSize.width, topLeft.y + shapeSize.height),
                                strokeWidth = strokeWidth,
                            )

                            ShapeKind.PATH, ShapeKind.OTHER, ShapeKind.UNKNOWN -> drawRect(
                                color = outline,
                                topLeft = topLeft,
                                size = shapeSize,
                                style = Stroke(width = strokeWidth, pathEffect = placeholderEffect),
                            )
                        }
                    }
                    if (shape.elementId == selectedId) {
                        drawRoundRect(
                            color = primary,
                            topLeft = Offset(topLeft.x - 4f, topLeft.y - 4f),
                            size = Size(shapeSize.width + 8f, shapeSize.height + 8f),
                            cornerRadius = CornerRadius(8f, 8f),
                            style = Stroke(width = 3f, pathEffect = selectionEffect),
                        )
                    }
                }

                preview.groups.firstOrNull { it.elementId == selectedId }?.let { group ->
                    val left = xFraction(group.leftFraction)
                    val top = yFraction(group.topFraction)
                    val width = xFraction(group.rightFraction) - left
                    val height = yFraction(group.bottomFraction) - top
                    drawRoundRect(
                        color = primary,
                        topLeft = Offset(left - 8f, top - 8f),
                        size = Size(width + 16f, height + 16f),
                        cornerRadius = CornerRadius(12f, 12f),
                        style = Stroke(width = 3f, pathEffect = selectionEffect),
                    )
                }
            }
        }
    }
}

@Composable
private fun ShapeProperties(
    shape: EditableShape,
    onKindChange: (ShapeKind) -> Unit,
    onBoundsChange: (Double, Double, Double, Double) -> Unit,
    onFillChange: (Long?) -> Unit,
    onStrokeChange: (Long?) -> Unit,
    onStrokeWidthChange: (Double?) -> Unit,
    onRotationChange: (Double) -> Unit,
    onPathDataChange: (String) -> Unit,
    onZIndexChange: (Int) -> Unit,
) {
    val editableKinds = listOf(
        ShapeKind.RECTANGLE,
        ShapeKind.ELLIPSE,
        ShapeKind.LINE,
        ShapeKind.TEXT_BOX,
        ShapeKind.PATH,
    )
    Text(
        text = stringResource(R.string.shape_editor_kind_heading),
        style = MaterialTheme.typography.labelLarge,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
        editableKinds.forEach { kind ->
            FilterChip(
                selected = shape.kind == kind,
                onClick = { onKindChange(kind) },
                label = { Text(stringResource(kind.labelRes())) },
                modifier = Modifier.testTag(ShapeEditorTestTags.shapeKind(kind)),
            )
        }
    }
    if (shape.kind == ShapeKind.OTHER || shape.kind == ShapeKind.UNKNOWN) {
        Text(
            text = stringResource(R.string.shape_editor_shape_kind_unknown_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (shape.kind == ShapeKind.PATH) {
        OutlinedTextField(
            value = shape.pathData,
            onValueChange = onPathDataChange,
            label = { Text(stringResource(R.string.shape_editor_path_data)) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag(ShapeEditorTestTags.PATH_DATA),
            minLines = 1,
            maxLines = 4,
        )
        Text(
            text = stringResource(R.string.shape_editor_path_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Text(
        text = stringResource(R.string.shape_editor_bounds_heading),
        style = MaterialTheme.typography.labelLarge,
    )
    val bounds = shape.bounds
    if (bounds == null) {
        Text(
            text = stringResource(R.string.shape_editor_no_bounds),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
            NumberField(
                label = stringResource(R.string.shape_editor_bounds_x),
                value = bounds.x,
                onValueChange = { x -> x?.let { onBoundsChange(it, bounds.y, bounds.width, bounds.height) } },
                testTag = ShapeEditorTestTags.BOUNDS_X,
                modifier = Modifier.weight(1f),
            )
            NumberField(
                label = stringResource(R.string.shape_editor_bounds_y),
                value = bounds.y,
                onValueChange = { y -> y?.let { onBoundsChange(bounds.x, it, bounds.width, bounds.height) } },
                testTag = ShapeEditorTestTags.BOUNDS_Y,
                modifier = Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
            NumberField(
                label = stringResource(R.string.shape_editor_bounds_width),
                value = bounds.width,
                onValueChange = { w ->
                    w?.let { onBoundsChange(bounds.x, bounds.y, it, bounds.height) }
                },
                testTag = ShapeEditorTestTags.BOUNDS_WIDTH,
                modifier = Modifier.weight(1f),
            )
            NumberField(
                label = stringResource(R.string.shape_editor_bounds_height),
                value = bounds.height,
                onValueChange = { h ->
                    h?.let { onBoundsChange(bounds.x, bounds.y, bounds.width, it) }
                },
                testTag = ShapeEditorTestTags.BOUNDS_HEIGHT,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = stringResource(R.string.shape_editor_bounds_unit, bounds.unit.name.lowercase()),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    ColorPicker(
        label = stringResource(R.string.shape_editor_fill),
        selectedArgb = shape.fillColorArgb,
        onSelect = onFillChange,
        tagFor = ShapeEditorTestTags::fillColor,
    )
    ColorPicker(
        label = stringResource(R.string.shape_editor_stroke),
        selectedArgb = shape.strokeColorArgb,
        onSelect = onStrokeChange,
        tagFor = ShapeEditorTestTags::strokeColor,
    )
    NumberField(
        label = stringResource(R.string.shape_editor_stroke_width),
        value = shape.strokeWidthPt,
        onValueChange = onStrokeWidthChange,
        testTag = ShapeEditorTestTags.STROKE_WIDTH,
        modifier = Modifier.fillMaxWidth(),
    )
    Text(
        text = stringResource(
            R.string.shape_editor_rotation_value,
            shape.rotationDegrees.roundToInt(),
        ),
        style = MaterialTheme.typography.labelLarge,
    )
    Slider(
        value = shape.rotationDegrees.toFloat(),
        onValueChange = { onRotationChange(it.roundToInt().toDouble()) },
        valueRange = 0f..359f,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ShapeEditorTestTags.ROTATION),
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
        TextButton(
            onClick = { onRotationChange(shape.rotationDegrees - 90.0) },
            modifier = Modifier.testTag(ShapeEditorTestTags.ROTATE_LEFT),
        ) {
            Text(stringResource(R.string.shape_editor_rotate_left))
        }
        TextButton(
            onClick = { onRotationChange(shape.rotationDegrees + 90.0) },
            modifier = Modifier.testTag(ShapeEditorTestTags.ROTATE_RIGHT),
        ) {
            Text(stringResource(R.string.shape_editor_rotate_right))
        }
        TextButton(
            onClick = { onRotationChange(shape.sourceRotationDegrees) },
            modifier = Modifier.testTag(ShapeEditorTestTags.RESET_ROTATION),
        ) {
            Text(stringResource(R.string.shape_editor_reset_rotation))
        }
    }
    Text(
        text = stringResource(R.string.shape_editor_layer_value, shape.zIndex),
        style = MaterialTheme.typography.labelLarge,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
        TextButton(
            onClick = { onZIndexChange(shape.zIndex - 1) },
            modifier = Modifier.testTag(ShapeEditorTestTags.SEND_BACKWARD),
        ) {
            Text(stringResource(R.string.shape_editor_send_backward))
        }
        TextButton(
            onClick = { onZIndexChange(shape.zIndex + 1) },
            modifier = Modifier.testTag(ShapeEditorTestTags.BRING_FORWARD),
        ) {
            Text(stringResource(R.string.shape_editor_bring_forward))
        }
    }
}

@Composable
private fun ConnectorProperties(
    connector: EditableConnector,
    onKindChange: (ConnectorKind) -> Unit,
    onStrokeColorChange: (Long?) -> Unit,
    onStrokeWidthChange: (Double?) -> Unit,
) {
    val editableKinds = listOf(ConnectorKind.STRAIGHT, ConnectorKind.ELBOW, ConnectorKind.CURVED)
    Text(
        text = stringResource(R.string.shape_editor_connector_kind_heading),
        style = MaterialTheme.typography.labelLarge,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
        editableKinds.forEach { kind ->
            FilterChip(
                selected = connector.kind == kind,
                onClick = { onKindChange(kind) },
                label = { Text(stringResource(kind.labelRes())) },
                modifier = Modifier.testTag(ShapeEditorTestTags.connectorKind(kind)),
            )
        }
    }
    if (connector.kind == ConnectorKind.UNKNOWN) {
        Text(
            text = stringResource(R.string.shape_editor_connector_kind_unknown_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    val noEndpoint = stringResource(R.string.shape_editor_connector_no_endpoint)
    Text(
        text = stringResource(
            R.string.shape_editor_connector_from,
            connector.fromElementId ?: noEndpoint,
        ),
        style = MaterialTheme.typography.bodyMedium,
    )
    Text(
        text = stringResource(
            R.string.shape_editor_connector_to,
            connector.toElementId ?: noEndpoint,
        ),
        style = MaterialTheme.typography.bodyMedium,
    )
    ColorPicker(
        label = stringResource(R.string.shape_editor_stroke),
        selectedArgb = connector.strokeColorArgb,
        onSelect = onStrokeColorChange,
        tagFor = ShapeEditorTestTags::strokeColor,
    )
    NumberField(
        label = stringResource(R.string.shape_editor_stroke_width),
        value = connector.strokeWidthPt,
        onValueChange = onStrokeWidthChange,
        testTag = ShapeEditorTestTags.STROKE_WIDTH,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun GroupProperties(
    group: EditableGroup,
    onExpandedChange: (Boolean) -> Unit,
) {
    val noChildren = stringResource(R.string.shape_editor_group_no_children)
    val children = if (group.childElementIds.isEmpty()) {
        noChildren
    } else {
        group.childElementIds.joinToString(", ")
    }
    Text(
        text = stringResource(R.string.shape_editor_group_children, children),
        style = MaterialTheme.typography.bodyMedium,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.shape_editor_group_expanded),
            style = MaterialTheme.typography.bodyMedium,
        )
        Switch(
            checked = group.expanded,
            onCheckedChange = onExpandedChange,
            modifier = Modifier.testTag(ShapeEditorTestTags.GROUP_EXPANDED),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorPicker(
    label: String,
    selectedArgb: Long?,
    onSelect: (Long?) -> Unit,
    tagFor: (ShapePaletteColor) -> String,
) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
        ShapePaletteColor.entries.forEach { option ->
            FilterChip(
                selected = selectedArgb == option.argb,
                onClick = { onSelect(option.argb) },
                label = { Text(stringResource(option.labelRes())) },
                modifier = Modifier.testTag(tagFor(option)),
            )
        }
    }
    if (selectedArgb != null && ShapePaletteColor.entries.none { it.argb == selectedArgb }) {
        Text(
            text = stringResource(
                R.string.shape_editor_color_other,
                String.format(Locale.ROOT, "0x%08X", selectedArgb),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun NumberField(
    label: String,
    value: Double?,
    onValueChange: (Double?) -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    var text by remember(value) { mutableStateOf(value?.let(::formatNumber).orEmpty()) }
    val trimmed = text.trim()
    val invalid = trimmed.isNotEmpty() &&
        (trimmed.toDoubleOrNull()?.isFinite() != true)
    OutlinedTextField(
        value = text,
        onValueChange = { input ->
            text = input
            val next = input.trim()
            if (next.isEmpty()) {
                onValueChange(null)
            } else {
                val number = next.toDoubleOrNull()
                if (number != null && number.isFinite()) onValueChange(number)
            }
        },
        label = { Text(label) },
        isError = invalid,
        supportingText = if (invalid) {
            { Text(stringResource(R.string.shape_editor_invalid_number)) }
        } else {
            null
        },
        singleLine = true,
        modifier = modifier.testTag(testTag),
    )
}

private fun formatNumber(value: Double): String =
    if (abs(value) < 1e15 && value % 1.0 == 0.0) {
        value.toLong().toString()
    } else {
        value.toString()
    }
