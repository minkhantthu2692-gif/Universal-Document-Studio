package com.universaldocumentstudio.app.domain.ir

import kotlinx.serialization.SerialName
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

/**
 * Documented scale of an engine-reported confidence value.
 *
 * The scale is always stored so a number is never interpreted out of context. [LOGIT_UNBOUNDED]
 * values cannot be compared with probability/percent values, so aggregation must treat them as
 * non-comparable rather than inventing a normalized number.
 */
@Serializable
enum class ConfidenceScale {
    /** Reported in the closed interval 0.0..1.0. */
    PROBABILITY_0_1,

    /** Reported in the closed interval 0.0..100.0. */
    PERCENT_0_100,

    /** A raw, unbounded engine score (for example a logit) that cannot be thresholded directly. */
    LOGIT_UNBOUNDED,
}

/**
 * Confidence evidence for extracted content.
 *
 * [Unknown] is an explicit state meaning the engine reported no score. There is deliberately no
 * "zero means unknown" fallback: absence is never confused with a reported low value. [Reported]
 * carries a documented [ConfidenceScale] and validates finite/range constraints in [Reported.init].
 *
 * This is evidence, not a calibrated correctness probability. No production threshold may be
 * presented as calibrated accuracy without benchmark evidence.
 */
@Serializable
sealed class Confidence {
    abstract val isKnown: Boolean

    /** Normalized to 0.0..1.0 when the scale permits comparison, otherwise null. */
    abstract val normalizedProbability: Double?

    @Serializable
    @SerialName("unknown")
    object Unknown : Confidence() {
        override val isKnown: Boolean get() = false
        override val normalizedProbability: Double? get() = null

        override fun toString(): String = "Confidence.Unknown"
    }

    @Serializable
    @SerialName("reported")
    data class Reported(
        val value: Double,
        val scale: ConfidenceScale,
        val source: ConfidenceSource = ConfidenceSource.UNKNOWN,
    ) : Confidence() {
        init {
            require(value.isFinite()) { "Confidence value must be finite" }
            when (scale) {
                ConfidenceScale.PROBABILITY_0_1 ->
                    require(value in 0.0..1.0) { "Probability confidence must be in 0.0..1.0" }

                ConfidenceScale.PERCENT_0_100 ->
                    require(value in 0.0..100.0) { "Percent confidence must be in 0.0..100.0" }

                ConfidenceScale.LOGIT_UNBOUNDED -> Unit
            }
        }

        override val isKnown: Boolean get() = true

        override val normalizedProbability: Double?
            get() = when (scale) {
                ConfidenceScale.PROBABILITY_0_1 -> value
                ConfidenceScale.PERCENT_0_100 -> value / 100.0
                ConfidenceScale.LOGIT_UNBOUNDED -> null
            }
    }
}

/**
 * How a piece of content was obtained. [MISSING] and [UNCERTAIN] are deliberately distinct: missing
 * content has no candidate, while uncertain content has a candidate the user must review.
 * [UNKNOWN] records that provenance was not captured and must not be read as [DETECTED].
 */
@Serializable
enum class ProvenanceState {
    /** Provenance was not recorded (for example a legacy document). */
    UNKNOWN,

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

/**
 * Engine, model, language pack and preprocessing provenance for a value. Every field is optional so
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
    val extractionMethod: ExtractionMethod? = null,
    val extensions: Map<String, JsonElement> = emptyMap(),
)

/**
 * Optional per-field confidence. [isCritical] marks a field whose uncertainty must not be hidden by
 * a stronger sibling; conservative aggregation always considers critical fields first.
 */
@Serializable
data class ConfidenceField(
    val fieldId: String,
    val confidence: Confidence = Confidence.Unknown,
    val isCritical: Boolean = false,
    val provenance: ProvenanceState? = null,
    val engine: EngineProvenance? = null,
) {
    init {
        require(fieldId.isNotBlank()) { "fieldId must not be blank" }
    }
}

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

/**
 * A low-confidence or otherwise uncertain region that review must surface.
 *
 * [sourceMapping] carries the page/bounds and, where available, the package part so the region can
 * be traced back to the immutable original. [elementId] links the region to a content element when
 * the region is not standalone. The model never implies correctness or calibration.
 */
@Serializable
data class UncertaintyRegion(
    val id: String,
    val provenance: ProvenanceState = ProvenanceState.UNCERTAIN,
    val confidence: Confidence = Confidence.Unknown,
    val sourceMapping: SourceMapping? = null,
    val elementId: String? = null,
    val note: String? = null,
    val extensions: Map<String, JsonElement> = emptyMap(),
) {
    init {
        require(id.isNotBlank()) { "Uncertainty region id must not be blank" }
    }
}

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
