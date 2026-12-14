package com.universaldocumentstudio.app.spike.review

import kotlinx.serialization.Serializable

/**
 * How a piece of content was obtained. The order and meaning follow
 * `docs/specs/CONFIDENCE_UNCERTAINTY.md`. [MISSING] and [UNCERTAIN] are deliberately distinct:
 * missing content has no candidate at all, while uncertain content has a candidate the user must
 * review. Never fill missing content with an invented value.
 */
@Serializable
enum class ProvenanceState {
    /** Directly present in the source structure or geometry. */
    DETECTED,

    /** Produced by an OCR, handwriting, table or math engine. */
    RECOGNIZED,

    /** Layout or structure inferred by analysis without a direct source representation. */
    RECONSTRUCTED,

    /** Derived by a heuristic or model without direct evidence. */
    INFERRED,

    /** A candidate exists but is not trusted yet. */
    UNCERTAIN,

    /** Known to be absent, clipped or unreadable; carries no fabricated value. */
    MISSING,

    /** Changed or confirmed by the user. */
    USER_CORRECTED,

    /** Newly authored by the user. */
    USER_AUTHORED,
}

/** Content kind of a review item. Presentation label comes from the item itself, not this enum. */
@Serializable
enum class ContentKind {
    HEADING,
    PARAGRAPH,
    TABLE_CELL,
    HANDWRITING,
    EQUATION,
    HEADER_FOOTER,
    UNKNOWN,
}

/**
 * Mirrors the IR extraction methods but stays inside the spike so Document IR semantics do not
 * change. It records how the current value was produced.
 */
@Serializable
enum class ExtractionMethod {
    NATIVE_TEXT,
    NATIVE_STRUCTURE,
    PRINTED_OCR,
    HANDWRITING_OCR,
    LAYOUT_ANALYSIS,
    INFERENCE,
    RECONSTRUCTED,
    USER_CORRECTION,
    UNKNOWN,
}

/** Source rectangle in page pixel coordinates. `width`/`height` may be zero for a placeholder. */
@Serializable
data class SourceRegion(
    val pageIndex: Int,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
) {
    init {
        require(pageIndex >= 0) { "pageIndex must be >= 0" }
        require(width >= 0) { "width must be >= 0" }
        require(height >= 0) { "height must be >= 0" }
    }
}

/**
 * Engine, model, language pack and preprocessing provenance for one value. All fields are optional so
 * unknown provenance stays explicit rather than being guessed.
 */
@Serializable
data class EngineProvenance(
    val engineId: String? = null,
    val engineVersion: String? = null,
    val modelId: String? = null,
    val modelVersion: String? = null,
    val packId: String? = null,
    val packVersion: String? = null,
    val preprocessingVariant: String? = null,
    val extractionMethod: ExtractionMethod = ExtractionMethod.UNKNOWN,
)
