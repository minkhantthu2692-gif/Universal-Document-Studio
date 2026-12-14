package com.universaldocumentstudio.app.spike.review

import kotlinx.serialization.Serializable

/** Explicit human decision for an item. A candidate is never verified without one of these. */
@Serializable
enum class ReviewStatus {
    UNREVIEWED,
    CONFIRMED,
    CORRECTED,
    INTENTIONALLY_MISSING,
}

/**
 * One addressable value. [originalValue] keeps engine output untouched so a correction or a
 * mark-as-missing can be audited against it; [currentValue] is what review/export would use.
 *
 * [confidence] is optional per-field confidence. When null, the element-level confidence is used.
 */
@Serializable
data class ReviewField(
    val fieldId: String,
    val originalValue: String,
    val currentValue: String = originalValue,
    val provenance: ProvenanceState,
    val confidence: Confidence? = null,
    val isCritical: Boolean = false,
) {
    init {
        require(fieldId.isNotBlank()) { "fieldId must not be blank" }
        require(provenance != ProvenanceState.MISSING || currentValue.isEmpty()) {
            "Missing content must not carry a fabricated current value"
        }
    }
}

/**
 * A single reviewable piece of content with element-level provenance and confidence, optional
 * per-field confidence, and an explicit decision status.
 */
@Serializable
data class ReviewItem(
    val id: String,
    val pageIndex: Int,
    val kind: ContentKind,
    val label: String,
    val provenance: ProvenanceState,
    val elementConfidence: Confidence = Confidence.Unknown,
    val engine: EngineProvenance = EngineProvenance(),
    val fields: List<ReviewField>,
    val status: ReviewStatus = ReviewStatus.UNREVIEWED,
    val bounds: SourceRegion? = null,
    val isCritical: Boolean = false,
    val note: String? = null,
) {
    init {
        require(id.isNotBlank()) { "id must not be blank" }
        require(pageIndex >= 0) { "pageIndex must be >= 0" }
        require(fields.isNotEmpty()) { "A review item must expose at least one field" }
    }

    val primaryField: ReviewField get() = fields.first()

    /**
     * Verified only after an explicit confirm or correction. An unreviewed uncertain/inferred/missing
     * item is never considered verified, so uncertain content cannot be silently treated as factual.
     */
    val isVerified: Boolean
        get() = status == ReviewStatus.CONFIRMED || status == ReviewStatus.CORRECTED

    /** Confidence values used for review aggregation: critical fields, else all fields. */
    fun effectiveConfidences(): List<Confidence> {
        val critical = fields.filter { it.isCritical }
        val selected = if (critical.isNotEmpty()) critical else fields
        return selected.map { it.confidence ?: elementConfidence }
    }

    /**
     * True when the item still requires a human decision. Missing/inferred/reconstructed/uncertain
     * content always needs review; recognized content needs review when its confidence is low,
     * unknown or not comparable. Detected content carries no such requirement.
     */
    fun needsAttention(policy: ConfidencePolicy = ConfidencePolicy()): Boolean {
        if (status != ReviewStatus.UNREVIEWED) return false
        return when (provenance) {
            ProvenanceState.MISSING,
            ProvenanceState.UNCERTAIN,
            ProvenanceState.INFERRED,
            ProvenanceState.RECONSTRUCTED,
            -> true

            ProvenanceState.RECOGNIZED ->
                ConfidenceAggregator.summarize(this, policy).flaggedLowConfidence

            ProvenanceState.DETECTED,
            ProvenanceState.USER_CORRECTED,
            ProvenanceState.USER_AUTHORED,
            -> false
        }
    }

    /** Sort key for the review list: the riskiest unresolved content appears first. */
    fun reviewPriority(policy: ConfidencePolicy = ConfidencePolicy()): Int = when {
        status != ReviewStatus.UNREVIEWED -> 90
        provenance == ProvenanceState.MISSING -> 0
        provenance == ProvenanceState.UNCERTAIN -> 1
        provenance == ProvenanceState.INFERRED -> 2
        provenance == ProvenanceState.RECONSTRUCTED -> 3
        needsAttention(policy) -> 4
        provenance == ProvenanceState.RECOGNIZED -> 5
        else -> 6
    }
}

/** Kind of audit entry. */
@Serializable
enum class CorrectionType {
    CONFIRM,
    CORRECT_TEXT,
    MARK_INTENTIONALLY_MISSING,
}

/**
 * Auditable before/after record. The spike stores a logical sequence instead of a wall-clock time so
 * screenshot output stays deterministic; production audit (P2.15) must add a real timestamp.
 */
@Serializable
data class CorrectionEvent(
    val sequence: Int,
    val itemId: String,
    val fieldId: String? = null,
    val type: CorrectionType,
    val beforeProvenance: ProvenanceState,
    val afterProvenance: ProvenanceState,
    val beforeValue: String? = null,
    val afterValue: String? = null,
) {
    init {
        require(sequence > 0) { "sequence must be positive" }
    }
}

/** Filters exposed by the review surface. Kept model-side so list logic can be unit tested. */
enum class ReviewFilter {
    ALL,
    NEEDS_REVIEW,
    UNCERTAIN,
    INFERRED,
    MISSING,
    LOW_CONFIDENCE,
}

/** Provenance states where a missing engine score is itself a review concern. */
private val CONFIDENCE_RELEVANT_PROVENANCE = setOf(
    ProvenanceState.RECOGNIZED,
    ProvenanceState.RECONSTRUCTED,
    ProvenanceState.INFERRED,
    ProvenanceState.UNCERTAIN,
)

/** Immutable review state with pure correction actions and an append-only audit history. */
@Serializable
data class ReviewSession(
    val items: List<ReviewItem>,
    val history: List<CorrectionEvent> = emptyList(),
) {
    fun find(itemId: String): ReviewItem? = items.firstOrNull { it.id == itemId }

    /** Explicitly accepts the current candidate without changing its value or provenance. */
    fun confirm(itemId: String): ReviewSession {
        val item = find(itemId) ?: return this
        if (item.status != ReviewStatus.UNREVIEWED) return this
        if (item.provenance == ProvenanceState.MISSING) return this
        val current = item.primaryField.currentValue
        val event = event(
            item = item,
            fieldId = null,
            type = CorrectionType.CONFIRM,
            afterProvenance = item.provenance,
            beforeValue = current,
            afterValue = current,
        )
        return copy(
            items = replace(item.copy(status = ReviewStatus.CONFIRMED)),
            history = history + event,
        )
    }

    /** Replaces a field's value and records it as user-corrected. */
    fun correctText(itemId: String, fieldId: String, newValue: String): ReviewSession {
        val item = find(itemId) ?: return this
        val field = item.fields.firstOrNull { it.fieldId == fieldId } ?: return this
        if (field.currentValue == newValue) return this
        val correctedField = field.copy(
            currentValue = newValue,
            provenance = ProvenanceState.USER_CORRECTED,
        )
        val correctedItem = item.copy(
            fields = item.fields.map { if (it.fieldId == fieldId) correctedField else it },
            provenance = ProvenanceState.USER_CORRECTED,
            status = ReviewStatus.CORRECTED,
        )
        val event = event(
            item = item,
            fieldId = fieldId,
            type = CorrectionType.CORRECT_TEXT,
            afterProvenance = ProvenanceState.USER_CORRECTED,
            beforeValue = field.currentValue,
            afterValue = newValue,
        )
        return copy(items = replace(correctedItem), history = history + event)
    }

    /**
     * Marks content as intentionally missing. The current value is cleared, provenance becomes
     * [ProvenanceState.MISSING] and the original candidate stays only in the audit trail.
     */
    fun markIntentionallyMissing(itemId: String): ReviewSession {
        val item = find(itemId) ?: return this
        if (item.status == ReviewStatus.INTENTIONALLY_MISSING) return this
        val before = item.primaryField.currentValue
        val missingFields = item.fields.map {
            it.copy(currentValue = "", provenance = ProvenanceState.MISSING)
        }
        val missingItem = item.copy(
            fields = missingFields,
            provenance = ProvenanceState.MISSING,
            status = ReviewStatus.INTENTIONALLY_MISSING,
        )
        val event = event(
            item = item,
            fieldId = item.primaryField.fieldId,
            type = CorrectionType.MARK_INTENTIONALLY_MISSING,
            afterProvenance = ProvenanceState.MISSING,
            beforeValue = before,
            afterValue = "",
        )
        return copy(items = replace(missingItem), history = history + event)
    }

    fun summary(policy: ConfidencePolicy = ConfidencePolicy()): ReviewSessionSummary {
        val flagged = items.associateWith { ConfidenceAggregator.summarize(it, policy) }
        return ReviewSessionSummary(
            total = items.size,
            needsReview = items.count { it.needsAttention(policy) },
            verified = items.count { it.isVerified },
            missing = items.count { it.provenance == ProvenanceState.MISSING },
            uncertain = items.count { it.provenance == ProvenanceState.UNCERTAIN },
            inferred = items.count { it.provenance == ProvenanceState.INFERRED },
            lowConfidence = flagged.values.count { it.hasReportedLowConfidence },
            unreportedConfidence = flagged.entries.count { (item, summary) ->
                item.provenance in CONFIDENCE_RELEVANT_PROVENANCE &&
                    summary.unknownOrNonComparableCount > 0
            },
            criticalUnresolved = items.count { it.isCritical && it.needsAttention(policy) },
        )
    }

    /** Items in review order after applying [filter]. */
    fun filtered(
        filter: ReviewFilter,
        policy: ConfidencePolicy = ConfidencePolicy(),
    ): List<ReviewItem> {
        val ordered = items.sortedWith(
            compareBy({ it.reviewPriority(policy) }, { it.pageIndex }, { it.id }),
        )
        return when (filter) {
            ReviewFilter.ALL -> ordered
            ReviewFilter.NEEDS_REVIEW -> ordered.filter { it.needsAttention(policy) }
            ReviewFilter.UNCERTAIN -> ordered.filter { it.provenance == ProvenanceState.UNCERTAIN }
            ReviewFilter.INFERRED -> ordered.filter { it.provenance == ProvenanceState.INFERRED }
            ReviewFilter.MISSING -> ordered.filter { it.provenance == ProvenanceState.MISSING }
            ReviewFilter.LOW_CONFIDENCE -> ordered.filter {
                ConfidenceAggregator.summarize(it, policy).hasReportedLowConfidence
            }
        }
    }

    private fun replace(updated: ReviewItem): List<ReviewItem> =
        items.map { if (it.id == updated.id) updated else it }

    private fun event(
        item: ReviewItem,
        fieldId: String?,
        type: CorrectionType,
        afterProvenance: ProvenanceState,
        beforeValue: String?,
        afterValue: String?,
    ): CorrectionEvent = CorrectionEvent(
        sequence = (history.maxOfOrNull { it.sequence } ?: 0) + 1,
        itemId = item.id,
        fieldId = fieldId,
        type = type,
        beforeProvenance = item.provenance,
        afterProvenance = afterProvenance,
        beforeValue = beforeValue,
        afterValue = afterValue,
    )
}

/** Aggregate review counts. Never presented as a calibrated accuracy figure. */
data class ReviewSessionSummary(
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
) {
    /**
     * True only when every item has an explicit decision and no critical item is unresolved. Missing
     * items count as resolved once the user marks them intentionally missing; export must still
     * report them.
     */
    val isSafeToExportAsReviewed: Boolean
        get() = needsReview == 0 && criticalUnresolved == 0
}
