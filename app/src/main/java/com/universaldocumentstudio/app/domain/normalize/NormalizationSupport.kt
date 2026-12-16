package com.universaldocumentstudio.app.domain.normalize

import com.universaldocumentstudio.app.domain.ir.Bounds
import com.universaldocumentstudio.app.domain.ir.Confidence
import com.universaldocumentstudio.app.domain.ir.ConfidenceScale
import com.universaldocumentstudio.app.domain.ir.ConfidenceSource
import com.universaldocumentstudio.app.domain.ir.LengthUnit
import com.universaldocumentstudio.app.domain.ir.PageOrientation
import com.universaldocumentstudio.app.domain.ir.PageSize
import com.universaldocumentstudio.app.domain.layout.LayoutConfidence
import com.universaldocumentstudio.app.domain.layout.LayoutConfidenceScale
import com.universaldocumentstudio.app.domain.layout.LayoutRect
import com.universaldocumentstudio.app.domain.ocr.OcrConfidence
import com.universaldocumentstudio.app.domain.ocr.OcrConfidenceScale
import com.universaldocumentstudio.app.domain.ocr.OcrPixelRect
import com.universaldocumentstudio.app.domain.pdf.PdfRect
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal fun orientationOf(width: Double, height: Double): PageOrientation = when {
    width > height -> PageOrientation.LANDSCAPE
    width < height -> PageOrientation.PORTRAIT
    else -> PageOrientation.SQUARE
}

internal fun PdfRect.toIrBounds(): Bounds = Bounds(
    x = left.toDouble(),
    y = top.toDouble(),
    width = width.toDouble(),
    height = height.toDouble(),
    unit = LengthUnit.POINT,
)

internal fun OcrPixelRect.toIrBounds(): Bounds = Bounds(
    x = left.toDouble(),
    y = top.toDouble(),
    width = width.toDouble(),
    height = height.toDouble(),
    unit = LengthUnit.PIXEL,
)

internal fun LayoutRect.toIrBounds(): Bounds = Bounds(
    x = left.toDouble(),
    y = top.toDouble(),
    width = width.toDouble(),
    height = height.toDouble(),
    unit = LengthUnit.PIXEL,
)

internal fun OcrConfidence.toIrConfidence(): Confidence = when (this) {
    OcrConfidence.Unknown -> Confidence.Unknown
    is OcrConfidence.Reported -> Confidence.Reported(
        value = value.toDouble(),
        scale = when (scale) {
            OcrConfidenceScale.PROBABILITY_0_1 -> ConfidenceScale.PROBABILITY_0_1
            OcrConfidenceScale.PERCENT_0_100 -> ConfidenceScale.PERCENT_0_100
        },
        source = ConfidenceSource.OCR,
    )
}

internal fun LayoutConfidence.toIrConfidence(): Confidence = when (this) {
    LayoutConfidence.Unknown -> Confidence.Unknown
    is LayoutConfidence.Reported -> Confidence.Reported(
        value = value.toDouble(),
        scale = when (scale) {
            LayoutConfidenceScale.PROBABILITY_0_1 -> ConfidenceScale.PROBABILITY_0_1
            LayoutConfidenceScale.PERCENT_0_100 -> ConfidenceScale.PERCENT_0_100
        },
        source = ConfidenceSource.LAYOUT,
    )
}

internal fun OcrConfidence.toJson(): JsonElement = when (this) {
    OcrConfidence.Unknown -> buildJsonObject { put("state", "unknown") }
    is OcrConfidence.Reported -> buildJsonObject {
        put("state", "reported")
        put("value", value.toDouble())
        put("scale", scale.name)
    }
}

internal fun pageSizeOf(width: Double, height: Double, unit: LengthUnit): PageSize =
    PageSize(width = width, height = height, unit = unit, orientation = orientationOf(width, height))

internal fun boundsArray(bounds: LayoutRect): JsonElement = buildJsonArray {
    add(JsonPrimitive(bounds.left))
    add(JsonPrimitive(bounds.top))
    add(JsonPrimitive(bounds.right))
    add(JsonPrimitive(bounds.bottom))
}

internal fun boundsArray(bounds: OcrPixelRect): JsonElement = buildJsonArray {
    add(JsonPrimitive(bounds.left))
    add(JsonPrimitive(bounds.top))
    add(JsonPrimitive(bounds.right))
    add(JsonPrimitive(bounds.bottom))
}
