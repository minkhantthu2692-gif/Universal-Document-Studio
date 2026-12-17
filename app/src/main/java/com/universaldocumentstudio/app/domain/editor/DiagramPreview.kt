package com.universaldocumentstudio.app.domain.editor

import com.universaldocumentstudio.app.domain.ir.ConnectorKind
import com.universaldocumentstudio.app.domain.ir.ShapeKind

/**
 * Compose-free preview geometry for a diagram in normalized canvas fractions.
 *
 * Fractions are in 0.0..1.0 relative to the union bounds of all shapes that have bounds, so the UI
 * can draw the diagram into any canvas size without owning geometry rules. Shapes and connectors
 * without usable geometry are reported in [DiagramPreview.skippedElementIds] instead of being
 * invented or drawn at an arbitrary position.
 */
data class DiagramPreviewShape(
    val elementId: String,
    val kind: ShapeKind,
    val leftFraction: Float,
    val topFraction: Float,
    val rightFraction: Float,
    val bottomFraction: Float,
    val fillColorArgb: Long?,
    val strokeColorArgb: Long?,
    val strokeWidthPt: Double?,
    val rotationDegrees: Double,
    val zIndex: Int,
)

data class DiagramPreviewConnector(
    val elementId: String,
    val kind: ConnectorKind,
    val startXFraction: Float,
    val startYFraction: Float,
    val endXFraction: Float,
    val endYFraction: Float,
    val strokeColorArgb: Long?,
    val strokeWidthPt: Double?,
)

data class DiagramPreviewGroup(
    val elementId: String,
    val childElementIds: List<String>,
    val leftFraction: Float,
    val topFraction: Float,
    val rightFraction: Float,
    val bottomFraction: Float,
    val expanded: Boolean,
)

data class DiagramPreview(
    val shapes: List<DiagramPreviewShape>,
    val connectors: List<DiagramPreviewConnector>,
    val groups: List<DiagramPreviewGroup>,
    val skippedElementIds: List<String>,
)

/**
 * Builds the drawable preview for [diagram].
 *
 * The union bounds of all bounded shapes define the normalized canvas. If no shape has positive
 * area, or the union has zero width or height, nothing is drawn and every element is reported as
 * skipped. Connectors resolve the centers of their endpoint shapes; a missing endpoint or an
 * endpoint without bounds skips the connector. Group boxes union their bounded shape children and
 * are skipped when they have no bounded child.
 */
fun diagramPreview(diagram: EditableDiagram): DiagramPreview {
    val skipped = mutableListOf<String>()
    val boundedShapes = diagram.shapes.filter { it.bounds != null }
    val unboundedIds = diagram.shapes.filter { it.bounds == null }.map { it.elementId }
    skipped += unboundedIds

    val minX = boundedShapes.minOfOrNull { it.bounds!!.x }
    val minY = boundedShapes.minOfOrNull { it.bounds!!.y }
    val maxX = boundedShapes.maxOfOrNull { it.bounds!!.x + it.bounds!!.width }
    val maxY = boundedShapes.maxOfOrNull { it.bounds!!.y + it.bounds!!.height }
    val extentWidth = if (minX != null && maxX != null) maxX - minX else 0.0
    val extentHeight = if (minY != null && maxY != null) maxY - minY else 0.0
    if (minX == null || minY == null || extentWidth <= 0.0 || extentHeight <= 0.0) {
        skipped += boundedShapes.map { it.elementId }
        skipped += diagram.connectors.map { it.elementId }
        skipped += diagram.groups.map { it.elementId }
        return DiagramPreview(
            shapes = emptyList(),
            connectors = emptyList(),
            groups = emptyList(),
            skippedElementIds = skipped.distinct(),
        )
    }

    fun xFraction(value: Double): Float = ((value - minX) / extentWidth).toFloat()
    fun yFraction(value: Double): Float = ((value - minY) / extentHeight).toFloat()

    val shapes = boundedShapes.map { shape ->
        val bounds = shape.bounds!!
        DiagramPreviewShape(
            elementId = shape.elementId,
            kind = shape.kind,
            leftFraction = xFraction(bounds.x),
            topFraction = yFraction(bounds.y),
            rightFraction = xFraction(bounds.x + bounds.width),
            bottomFraction = yFraction(bounds.y + bounds.height),
            fillColorArgb = shape.fillColorArgb,
            strokeColorArgb = shape.strokeColorArgb,
            strokeWidthPt = shape.strokeWidthPt,
            rotationDegrees = shape.rotationDegrees,
            zIndex = shape.zIndex,
        )
    }
    val fractionById = shapes.associateBy { it.elementId }

    val connectors = diagram.connectors.mapNotNull { connector ->
        val from = connector.fromElementId?.let { fractionById[it] }
        val to = connector.toElementId?.let { fractionById[it] }
        if (from == null || to == null) {
            skipped += connector.elementId
            return@mapNotNull null
        }
        DiagramPreviewConnector(
            elementId = connector.elementId,
            kind = connector.kind,
            startXFraction = (from.leftFraction + from.rightFraction) / 2f,
            startYFraction = (from.topFraction + from.bottomFraction) / 2f,
            endXFraction = (to.leftFraction + to.rightFraction) / 2f,
            endYFraction = (to.topFraction + to.bottomFraction) / 2f,
            strokeColorArgb = connector.strokeColorArgb,
            strokeWidthPt = connector.strokeWidthPt,
        )
    }

    val groups = diagram.groups.mapNotNull { group ->
        val childShapes = group.childElementIds.mapNotNull { fractionById[it] }
        if (childShapes.isEmpty()) {
            skipped += group.elementId
            return@mapNotNull null
        }
        DiagramPreviewGroup(
            elementId = group.elementId,
            childElementIds = group.childElementIds,
            leftFraction = childShapes.minOf { it.leftFraction },
            topFraction = childShapes.minOf { it.topFraction },
            rightFraction = childShapes.maxOf { it.rightFraction },
            bottomFraction = childShapes.maxOf { it.bottomFraction },
            expanded = group.expanded,
        )
    }

    return DiagramPreview(
        shapes = shapes.sortedWith(compareBy({ it.zIndex }, { it.elementId })),
        connectors = connectors,
        groups = groups,
        skippedElementIds = skipped.distinct(),
    )
}
