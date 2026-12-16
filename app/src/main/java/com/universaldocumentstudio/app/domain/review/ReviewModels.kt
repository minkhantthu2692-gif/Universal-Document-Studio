package com.universaldocumentstudio.app.domain.review

import com.universaldocumentstudio.app.domain.ir.Bounds
import com.universaldocumentstudio.app.domain.ir.AggregatedConfidence
import com.universaldocumentstudio.app.domain.ir.Confidence
import com.universaldocumentstudio.app.domain.ir.ConfidenceAggregator
import com.universaldocumentstudio.app.domain.ir.ConfidenceField
import com.universaldocumentstudio.app.domain.ir.ConfidencePolicy
import com.universaldocumentstudio.app.domain.ir.EngineProvenance
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.ProvenanceState
import com.universaldocumentstudio.app.domain.ir.SourceMapping
import kotlinx.serialization.Serializable

/** Explicit human decision for one review item. A candidate is never verified without one. */
@Serializable
enum class ReviewStatus {
    UNREVIEWED,
    CONFIRMED,
    CORRECTED,
    INTENTIONALLY_MISSING,
}

/**
 * One addressable value derived from Document IR v2.
 *
 * [originalValue] preserves the engine value so a correction can be audited and reverted;
 * [currentValue] is what review and export use. [provenance] tracks whether the field is still engine
 * output or user-corrected. Missing content must not carry a fabricated current value.
 */
@Serializable
data class ReviewField(
    val fieldId: String,
    val originalValue: String,
    val currentValue: String = originalValue,
    val provenance: ProvenanceState,
    val confidence: Confidence = Confidence.Unknown,
    val isCritical: Boolean = false,
    val sourceMapping: SourceMapping? = null,
) {
    init {
        require(fieldId.isNotBlank()) { "fieldId must not be blank" }
        require(provenance != ProvenanceState.MISSING || currentValue.isEmpty()) {
            "Missing content must not carry a fabricated current value"
        }
    }
}

/**
 * A reviewable piece of Document IR content.
 *
 * [elementType] is mutable only through a payload-compatible reclassification. [order] is the current
 * position within [containerId] and is changed only by explicit reading-order corrections.
 */
@Serializable
data class ReviewItem(
    val id: String,
    val containerId: String,
    val pageIndex: Int,
    val elementType: ElementType,
    val label: String,
    val provenance: ProvenanceState,
    val elementConfidence: Confidence = Confidence.Unknown,
    val engine: EngineProvenance = EngineProvenance(),
    val fields: List<ReviewField> = emptyList(),
    val status: ReviewStatus = ReviewStatus.UNREVIEWED,
    val bounds: Bounds? = null,
    val sourceMapping: SourceMapping? = null,
    val isCritical: Boolean = false,
    val note: String? = null,
    val order: Int = 0,
    val excludedFromExport: Boolean = false,
    val uncertaintyRegionIds: List<String> = emptyList(),
) {
    init {
        require(id.isNotBlank()) { "id must not be blank" }
        require(containerId.isNotBlank()) { "containerId must not be blank" }
        require(pageIndex >= 0) { "pageIndex must be >= 0" }
        require(order >= 0) { "order must be >= 0" }
        require(fields.map { it.fieldId }.toSet().size == fields.size) {
            "Field ids must be unique within an item"
        }
    }

    val primaryField: ReviewField? get() = fields.firstOrNull()

    /** Verified only after an explicit confirm or correction. */
    val isVerified: Boolean
        get() = status == ReviewStatus.CONFIRMED || status == ReviewStatus.CORRECTED

    /** Location reported for the item; the review surface never renders the source itself. */
    val location: Bounds? get() = bounds ?: sourceMapping?.bounds

    /**
     * True when the item still needs a human decision. Excluding content from export is itself an
     * explicit decision, so an excluded item no longer blocks export readiness. Unknown provenance is
     * conservative: provenance was not recorded, so the content is not silently trusted.
     */
    fun needsAttention(policy: ConfidencePolicy = ConfidencePolicy()): Boolean {
        if (status != ReviewStatus.UNREVIEWED) return false
        if (excludedFromExport) return false
        return when (provenance) {
            ProvenanceState.MISSING,
            ProvenanceState.UNCERTAIN,
            ProvenanceState.INFERRED,
            ProvenanceState.RECONSTRUCTED,
            ProvenanceState.UNKNOWN,
            -> true

            ProvenanceState.RECOGNIZED ->
                aggregateConfidence(policy).flaggedLowConfidence

            ProvenanceState.DETECTED,
            ProvenanceState.USER_CORRECTED,
            ProvenanceState.USER_AUTHORED,
            -> false
        }
    }

    /** Riskiest unresolved content first; resolved/excluded items sort last. */
    fun reviewPriority(policy: ConfidencePolicy = ConfidencePolicy()): Int = when {
        excludedFromExport -> 95
        status != ReviewStatus.UNREVIEWED -> 90
        provenance == ProvenanceState.MISSING -> 0
        provenance == ProvenanceState.UNCERTAIN -> 1
        provenance == ProvenanceState.INFERRED -> 2
        provenance == ProvenanceState.RECONSTRUCTED -> 3
        provenance == ProvenanceState.UNKNOWN -> 4
        needsAttention(policy) -> 5
        provenance == ProvenanceState.RECOGNIZED -> 6
        else -> 7
    }

    /**
     * Conservative aggregation over the critical fields when present, otherwise over every field.
     * When the item has no fields, the element-level confidence is the only evidence.
     */
    fun aggregateConfidence(policy: ConfidencePolicy = ConfidencePolicy()): AggregatedConfidence =
        ConfidenceAggregator.aggregate(
            elementConfidence = elementConfidence,
            fields = fields.map { field ->
                ConfidenceField(
                    fieldId = field.fieldId,
                    confidence = field.confidence,
                    isCritical = field.isCritical,
                )
            },
            policy = policy,
        )
}

/** Counts shown above the review list. Never presented as calibrated accuracy. */
data class ReviewSummary(
    val total: Int,
    val needsReview: Int,
    val verified: Int,
    val missing: Int,
    val uncertain: Int,
    val inferred: Int,
    val lowConfidence: Int,
    /** Items where a required engine score is unknown or reported on a non-comparable scale. */
    val unreportedConfidence: Int,
    val criticalUnresolved: Int,
    val excluded: Int,
) {
    /**
     * True only when every item has an explicit decision and no critical item is unresolved.
     * Intentionally missing and excluded content still has to be reported on export.
     */
    val isSafeToExportAsReviewed: Boolean
        get() = needsReview == 0 && criticalUnresolved == 0
}

/** Filters exposed by the review surface. */
enum class ReviewFilter {
    ALL,
    NEEDS_REVIEW,
    MISSING,
    UNCERTAIN,
    INFERRED,
    LOW_CONFIDENCE,
    EXCLUDED,
}

/** Direction of a reading-order correction within one container. */
enum class ReviewMoveDirection(internal val delta: Int) {
    UP(-1),
    DOWN(1),
}

/**
 * Reclassification is limited to types whose payload stays valid. Text roles can be corrected into
 * another text role; a table cannot be turned into a paragraph without inventing a payload.
 */
object ReviewElementTypes {
    val TEXT_ROLES: Set<ElementType> = setOf(
        ElementType.PARAGRAPH,
        ElementType.HEADING,
        ElementType.HEADER,
        ElementType.FOOTER,
        ElementType.FOOTNOTE,
    )

    fun reclassifiableTypes(current: ElementType): List<ElementType> =
        if (current in TEXT_ROLES) TEXT_ROLES.filter { it != current } else emptyList()

    fun canReclassify(from: ElementType, to: ElementType): Boolean =
        from in TEXT_ROLES && to in TEXT_ROLES && from != to
}

/** Provenance states where an unreported score is itself a review concern. */
internal val CONFIDENCE_RELEVANT_PROVENANCE: Set<ProvenanceState> = setOf(
    ProvenanceState.RECOGNIZED,
    ProvenanceState.RECONSTRUCTED,
    ProvenanceState.INFERRED,
    ProvenanceState.UNCERTAIN,
)
