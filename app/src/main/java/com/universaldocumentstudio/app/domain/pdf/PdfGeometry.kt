package com.universaldocumentstudio.app.domain.pdf

/**
 * An axis-aligned rectangle in PDF page coordinates.
 *
 * Coordinates are in typographic points (1/72 inch) with a top-left origin, matching the platform
 * `PdfRenderer.Page` coordinate space. Values must be finite and the rectangle must not be inverted;
 * zero-area rectangles are permitted because some selections can collapse to a point-like bounds.
 */
data class PdfRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    init {
        require(left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite()) {
            "PdfRect coordinates must be finite"
        }
        require(right >= left) { "PdfRect right must be >= left" }
        require(bottom >= top) { "PdfRect bottom must be >= top" }
    }

    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

/**
 * A fixed-layout page size in points.
 *
 * The platform reports the page dimensions after applying the page's own rotation, so this is the
 * displayed size; [PdfPageText.rotationDegrees] records any additional rotation the extractor knows
 * about (currently always zero because the platform does not expose the raw rotation angle).
 */
data class PdfPageSize(
    val widthPoints: Float,
    val heightPoints: Float,
) {
    init {
        require(widthPoints.isFinite() && widthPoints > 0f) { "widthPoints must be positive and finite" }
        require(heightPoints.isFinite() && heightPoints > 0f) { "heightPoints must be positive and finite" }
    }
}
