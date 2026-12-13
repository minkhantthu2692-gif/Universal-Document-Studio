package com.universaldocumentstudio.app.domain.ir

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
enum class LayoutMode {
    FLOW,
    FIXED,
}

@Serializable
enum class Editability {
    NATIVE,
    RECONSTRUCTED,
    PRESERVED,
    RASTER_FALLBACK,
}

@Serializable
enum class LengthUnit {
    POINT,
    PIXEL,
    EMU,
    PERCENT,
    UNKNOWN,
}

@Serializable
data class Bounds(
    val x: Double,
    val y: Double,
    val width: Double,
    val height: Double,
    val unit: LengthUnit = LengthUnit.POINT,
)

@Serializable
enum class ConfidenceSource {
    NATIVE,
    OCR,
    LAYOUT,
    INFERENCE,
    USER,
    UNKNOWN,
}

@Serializable
data class Confidence(
    val score: Double,
    val source: ConfidenceSource = ConfidenceSource.UNKNOWN,
)

@Serializable
enum class SourceKind {
    PDF,
    DOCX,
    PPTX,
    IMAGE,
    OCR,
    RECONSTRUCTED,
    UNKNOWN,
}

@Serializable
enum class ExtractionMethod {
    NATIVE_TEXT,
    NATIVE_STRUCTURE,
    OCR,
    LAYOUT_ANALYSIS,
    INFERENCE,
    RECONSTRUCTED,
    USER_EDIT,
}

/**
 * Traces an element back to its origin so lossless review and re-extraction remain possible.
 *
 * [rawText] keeps unmodified engine output (for example raw OCR) separately from normalized text.
 * [packagePart] identifies the source OOXML part or embedded package entry when applicable.
 */
@Serializable
data class SourceMapping(
    val sourceKind: SourceKind = SourceKind.UNKNOWN,
    val pageIndex: Int? = null,
    val bounds: Bounds? = null,
    val packagePart: String? = null,
    val elementRef: String? = null,
    val extractionMethod: ExtractionMethod? = null,
    val rawText: String? = null,
    val extensions: Map<String, JsonElement> = emptyMap(),
)

@Serializable
enum class TextAlignment {
    START,
    CENTER,
    END,
    JUSTIFY,
    UNKNOWN,
}

/**
 * A named style reference plus any inline overrides and unrecognized source style properties.
 */
@Serializable
data class ElementStyle(
    val reference: String? = null,
    val inline: InlineStyle? = null,
    val extensions: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class InlineStyle(
    val fontFamily: String? = null,
    val fontSizePt: Double? = null,
    val bold: Boolean? = null,
    val italic: Boolean? = null,
    val underline: Boolean? = null,
    val strikeThrough: Boolean? = null,
    val colorArgb: Long? = null,
    val alignment: TextAlignment? = null,
    val extensions: Map<String, JsonElement> = emptyMap(),
)
