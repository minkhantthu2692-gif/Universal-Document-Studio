package com.universaldocumentstudio.app.domain.review

import com.universaldocumentstudio.app.domain.ir.ConfidencePolicy
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.ProvenanceState
import kotlinx.serialization.Serializable

/** Kind of auditable review decision. Commands use every value except [UNDO] and [REDO]. */
@Serializable
enum class CorrectionType {
    CONFIRM,
    CORRECT_TEXT,
    MARK_INTENTIONALLY_MISSING,
    RECLASSIFY,
    MOVE,
    EXCLUDE_FROM_EXPORT,
    UNDO,
    REDO,
}

/**
 * Auditable before/after record. [timestampEpochMillis] is supplied by the caller so tests stay
 * deterministic, while production writes a real wall-clock time.
 */
@Serializable
data class CorrectionEvent(
    val sequence: Int,
    val timestampEpochMillis: Long,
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
        require(timestampEpochMillis >= 0L) { "timestampEpochMillis must not be negative" }
    }
}

/**
 * A reversible correction. Only the affected items are stored before and after, so undo/redo is
 * exact without keeping a full document snapshot per action.
 */
@Serializable
data class ReviewCommand(
    val type: CorrectionType,
    val itemId: String,
    val fieldId: String? = null,
    val before: List<ReviewItem>,
    val after: List<ReviewItem>,
) {
    init {
        require(itemId.isNotBlank()) { "itemId must not be blank" }
        require(before.isNotEmpty() && after.isNotEmpty()) {
            "A correction must record before and after state"
        }
        require(type != CorrectionType.UNDO && type != CorrectionType.REDO) {
            "Undo/redo are audit entries, not commands"
        }
    }
}

/**
 * Immutable review state with pure correction actions and an append-only audit history.
 *
 * [undoStack] and [redoStack] hold completed/inverted commands, which makes undo and redo survive a
 * JSON round trip. Content, original values and source mappings stay independent of this state.
 */
@Serializable
data class ReviewSession(
    val sessionId: String,
    val documentId: String,
    val documentTitle: String = "",
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long = createdAtEpochMillis,
    val items: List<ReviewItem>,
    val history: List<CorrectionEvent> = emptyList(),
    val undoStack: List<ReviewCommand> = emptyList(),
    val redoStack: List<ReviewCommand> = emptyList(),
) {
    init {
        require(sessionId.isNotBlank()) { "sessionId must not be blank" }
        require(documentId.isNotBlank()) { "documentId must not be blank" }
        require(createdAtEpochMillis >= 0L) { "createdAtEpochMillis must not be negative" }
        require(updatedAtEpochMillis >= 0L) { "updatedAtEpochMillis must not be negative" }
        require(items.map { it.id }.toSet().size == items.size) {
            "Review item ids must be unique"
        }
        val ordersByContainer = items.groupBy { it.containerId }
        require(
            ordersByContainer.values.all { group ->
                group.map { it.order }.toSet().size == group.size
            },
        ) {
            "Item orders must be unique within a container"
        }
    }

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun find(itemId: String): ReviewItem? = items.firstOrNull { it.id == itemId }

    /** Explicitly accepts the current candidate without changing its value or provenance. */
    fun confirm(itemId: String, timestampEpochMillis: Long): ReviewSession {
        val item = find(itemId) ?: return this
        if (item.status != ReviewStatus.UNREVIEWED) return this
        if (item.provenance == ProvenanceState.MISSING || item.excludedFromExport) return this
        val updated = item.copy(status = ReviewStatus.CONFIRMED)
        return commit(
            ReviewCommand(
                type = CorrectionType.CONFIRM,
                itemId = itemId,
                before = listOf(item),
                after = listOf(updated),
            ),
            timestampEpochMillis,
        )
    }

    /** Replaces one field value and records it as user-corrected. */
    fun correctText(
        itemId: String,
        fieldId: String,
        newValue: String,
        timestampEpochMillis: Long,
    ): ReviewSession {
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
        return commit(
            ReviewCommand(
                type = CorrectionType.CORRECT_TEXT,
                itemId = itemId,
                fieldId = fieldId,
                before = listOf(item),
                after = listOf(correctedItem),
            ),
            timestampEpochMillis,
        )
    }

    /**
     * Marks content as intentionally missing. Every field is cleared, provenance becomes
     * [ProvenanceState.MISSING] and the original candidate remains only in the audit trail.
     */
    fun markIntentionallyMissing(itemId: String, timestampEpochMillis: Long): ReviewSession {
        val item = find(itemId) ?: return this
        if (item.status == ReviewStatus.INTENTIONALLY_MISSING) return this
        val missingItem = item.copy(
            fields = item.fields.map {
                it.copy(currentValue = "", provenance = ProvenanceState.MISSING)
            },
            provenance = ProvenanceState.MISSING,
            status = ReviewStatus.INTENTIONALLY_MISSING,
        )
        return commit(
            ReviewCommand(
                type = CorrectionType.MARK_INTENTIONALLY_MISSING,
                itemId = itemId,
                before = listOf(item),
                after = listOf(missingItem),
            ),
            timestampEpochMillis,
        )
    }

    /** Reclassifies a text-role region only when the existing payload remains valid. */
    fun reclassify(
        itemId: String,
        newType: ElementType,
        timestampEpochMillis: Long,
    ): ReviewSession {
        val item = find(itemId) ?: return this
        if (newType == item.elementType) return this
        if (!ReviewElementTypes.canReclassify(item.elementType, newType)) return this
        val updated = item.copy(elementType = newType)
        return commit(
            ReviewCommand(
                type = CorrectionType.RECLASSIFY,
                itemId = itemId,
                before = listOf(item),
                after = listOf(updated),
            ),
            timestampEpochMillis,
        )
    }

    /** Swaps reading order with the adjacent sibling in the same container. */
    fun move(
        itemId: String,
        direction: ReviewMoveDirection,
        timestampEpochMillis: Long,
    ): ReviewSession {
        val item = find(itemId) ?: return this
        val siblings = items
            .filter { it.containerId == item.containerId }
            .sortedWith(compareBy({ it.order }, { it.id }))
        val index = siblings.indexOfFirst { it.id == item.id }
        if (index < 0) return this
        val target = siblings.getOrNull(index + direction.delta) ?: return this
        val moved = item.copy(order = target.order)
        val displaced = target.copy(order = item.order)
        return commit(
            ReviewCommand(
                type = CorrectionType.MOVE,
                itemId = itemId,
                before = listOf(item, target),
                after = listOf(moved, displaced),
            ),
            timestampEpochMillis,
        )
    }

    /** Explicitly excludes or re-includes content from export without changing its content. */
    fun setExcludedFromExport(
        itemId: String,
        excluded: Boolean,
        timestampEpochMillis: Long,
    ): ReviewSession {
        val item = find(itemId) ?: return this
        if (item.excludedFromExport == excluded) return this
        val updated = item.copy(excludedFromExport = excluded)
        return commit(
            ReviewCommand(
                type = CorrectionType.EXCLUDE_FROM_EXPORT,
                itemId = itemId,
                before = listOf(item),
                after = listOf(updated),
            ),
            timestampEpochMillis,
        )
    }

    fun undo(timestampEpochMillis: Long): ReviewSession {
        val command = undoStack.lastOrNull() ?: return this
        return copy(
            items = applyItems(command.before),
            history = history + event(command, CorrectionType.UNDO, timestampEpochMillis, reverse = true),
            undoStack = undoStack.dropLast(1),
            redoStack = redoStack + command,
            updatedAtEpochMillis = timestampEpochMillis,
        )
    }

    fun redo(timestampEpochMillis: Long): ReviewSession {
        val command = redoStack.lastOrNull() ?: return this
        return copy(
            items = applyItems(command.after),
            history = history + event(command, CorrectionType.REDO, timestampEpochMillis, reverse = false),
            undoStack = undoStack + command,
            redoStack = redoStack.dropLast(1),
            updatedAtEpochMillis = timestampEpochMillis,
        )
    }

    fun summary(policy: ConfidencePolicy = ConfidencePolicy()): ReviewSummary {
        val aggregates = items.associateWith { it.aggregateConfidence(policy) }
        return ReviewSummary(
            total = items.size,
            needsReview = items.count { it.needsAttention(policy) },
            verified = items.count { it.isVerified },
            missing = items.count { it.provenance == ProvenanceState.MISSING },
            uncertain = items.count { it.provenance == ProvenanceState.UNCERTAIN },
            inferred = items.count { it.provenance == ProvenanceState.INFERRED },
            lowConfidence = aggregates.values.count { it.hasReportedLowConfidence },
            unreportedConfidence = aggregates.entries.count { (item, aggregate) ->
                item.provenance in CONFIDENCE_RELEVANT_PROVENANCE &&
                    aggregate.unknownOrNonComparableCount > 0
            },
            criticalUnresolved = items.count { it.isCritical && it.needsAttention(policy) },
            excluded = items.count { it.excludedFromExport },
        )
    }

    /** Items in review order after applying [filter]. */
    fun filtered(
        filter: ReviewFilter,
        policy: ConfidencePolicy = ConfidencePolicy(),
    ): List<ReviewItem> {
        val ordered = items.sortedWith(
            compareBy({ it.reviewPriority(policy) }, { it.pageIndex }, { it.order }, { it.id }),
        )
        return when (filter) {
            ReviewFilter.ALL -> ordered
            ReviewFilter.NEEDS_REVIEW -> ordered.filter { it.needsAttention(policy) }
            ReviewFilter.MISSING -> ordered.filter { it.provenance == ProvenanceState.MISSING }
            ReviewFilter.UNCERTAIN -> ordered.filter { it.provenance == ProvenanceState.UNCERTAIN }
            ReviewFilter.INFERRED -> ordered.filter { it.provenance == ProvenanceState.INFERRED }
            ReviewFilter.LOW_CONFIDENCE -> ordered.filter {
                it.aggregateConfidence(policy).hasReportedLowConfidence
            }

            ReviewFilter.EXCLUDED -> ordered.filter { it.excludedFromExport }
        }
    }

    private fun commit(command: ReviewCommand, timestampEpochMillis: Long): ReviewSession = copy(
        items = applyItems(command.after),
        history = history + event(command, command.type, timestampEpochMillis, reverse = false),
        undoStack = undoStack + command,
        redoStack = emptyList(),
        updatedAtEpochMillis = timestampEpochMillis,
    )

    private fun applyItems(updated: List<ReviewItem>): List<ReviewItem> {
        val byId = updated.associateBy { it.id }
        return items.map { byId[it.id] ?: it }
    }

    private fun event(
        command: ReviewCommand,
        type: CorrectionType,
        timestampEpochMillis: Long,
        reverse: Boolean,
    ): CorrectionEvent {
        val beforeItem = command.before.firstOrNull { it.id == command.itemId }
        val afterItem = command.after.firstOrNull { it.id == command.itemId }
        val from = if (reverse) afterItem else beforeItem
        val to = if (reverse) beforeItem else afterItem
        val fromField = command.fieldId?.let { id -> from?.fields?.firstOrNull { it.fieldId == id } }
        val toField = command.fieldId?.let { id -> to?.fields?.firstOrNull { it.fieldId == id } }
        val fromValue = when (type) {
            CorrectionType.MOVE -> from?.order?.toString()
            CorrectionType.EXCLUDE_FROM_EXPORT -> from?.excludedFromExport?.toString()
            else -> fromField?.currentValue ?: from?.primaryField?.currentValue
        }
        val toValue = when (type) {
            CorrectionType.MOVE -> to?.order?.toString()
            CorrectionType.EXCLUDE_FROM_EXPORT -> to?.excludedFromExport?.toString()
            else -> toField?.currentValue ?: to?.primaryField?.currentValue
        }
        return CorrectionEvent(
            sequence = (history.maxOfOrNull { it.sequence } ?: 0) + 1,
            timestampEpochMillis = timestampEpochMillis,
            itemId = command.itemId,
            fieldId = command.fieldId,
            type = type,
            beforeProvenance = from?.provenance ?: ProvenanceState.UNKNOWN,
            afterProvenance = to?.provenance ?: ProvenanceState.UNKNOWN,
            beforeValue = fromValue,
            afterValue = toValue,
        )
    }
}
