package com.universaldocumentstudio.app.ui.spike.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.spike.review.Confidence
import com.universaldocumentstudio.app.spike.review.ConfidencePolicy
import com.universaldocumentstudio.app.spike.review.ConfidenceScale
import com.universaldocumentstudio.app.spike.review.CorrectionType
import com.universaldocumentstudio.app.spike.review.ProvenanceState
import com.universaldocumentstudio.app.spike.review.ReviewField
import com.universaldocumentstudio.app.spike.review.ReviewFilter
import com.universaldocumentstudio.app.spike.review.ReviewItem
import com.universaldocumentstudio.app.spike.review.ReviewSampleData
import com.universaldocumentstudio.app.spike.review.ReviewSession
import com.universaldocumentstudio.app.spike.review.ReviewSessionSummary
import com.universaldocumentstudio.app.spike.review.ReviewStatus
import com.universaldocumentstudio.app.ui.theme.StudioSpacing

object ConfidenceReviewTestTags {
    const val SUMMARY = "confidence-review-summary"
    const val HISTORY = "confidence-review-history"

    fun item(id: String): String = "confidence-review-item-$id"
}

/**
 * Spike-only state holder. It mutates an immutable [ReviewSession] and is not a production
 * ViewModel, repository or command model.
 */
private class ConfidenceReviewSpikeState(initial: ReviewSession) {
    var session by mutableStateOf(initial)
        private set

    fun confirm(itemId: String) {
        session = session.confirm(itemId)
    }

    fun correct(itemId: String, fieldId: String, value: String) {
        session = session.correctText(itemId, fieldId, value)
    }

    fun markMissing(itemId: String) {
        session = session.markIntentionallyMissing(itemId)
    }
}

@Composable
fun ConfidenceReviewSpikeRoute(modifier: Modifier = Modifier) {
    val state = remember { ConfidenceReviewSpikeState(ReviewSampleData.session()) }
    ConfidenceReviewSpikeScreen(
        session = state.session,
        onConfirm = state::confirm,
        onCorrect = state::correct,
        onMarkMissing = state::markMissing,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfidenceReviewSpikeScreen(
    session: ReviewSession,
    onConfirm: (String) -> Unit,
    onCorrect: (String, String, String) -> Unit,
    onMarkMissing: (String) -> Unit,
    modifier: Modifier = Modifier,
    initialFilter: ReviewFilter = ReviewFilter.ALL,
    policy: ConfidencePolicy = ConfidencePolicy(),
) {
    var filter by remember { mutableStateOf(initialFilter) }
    val summary = remember(session, policy) { session.summary(policy) }
    val visible = remember(session, filter, policy) { session.filtered(filter, policy) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = { TopAppBar(title = { Text(stringResource(R.string.review_spike_title)) }) },
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .padding(contentPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = StudioSpacing.content, vertical = StudioSpacing.large),
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
        ) {
            Text(
                text = stringResource(R.string.review_spike_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SummaryCard(summary)
            FilterRow(selected = filter, onSelect = { filter = it })
            if (visible.isEmpty()) {
                Text(
                    text = stringResource(R.string.review_no_items),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                visible.forEach { item ->
                    key(item.id) {
                        ReviewItemCard(
                            item = item,
                            policy = policy,
                            onConfirm = onConfirm,
                            onCorrect = onCorrect,
                            onMarkMissing = onMarkMissing,
                        )
                    }
                }
            }
            HistorySection(history = session.history)
        }
    }
}

@Composable
private fun SummaryCard(summary: ReviewSessionSummary) {
    Card(modifier = Modifier.fillMaxWidth().testTag(ConfidenceReviewTestTags.SUMMARY)) {
        Column(
            modifier = Modifier.padding(StudioSpacing.large),
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall),
        ) {
            Text(
                text = stringResource(R.string.review_summary_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            SummaryStat(R.string.review_summary_total, summary.total)
            SummaryStat(R.string.review_summary_needs_review, summary.needsReview)
            SummaryStat(R.string.review_summary_verified, summary.verified)
            SummaryStat(R.string.review_summary_missing, summary.missing)
            SummaryStat(R.string.review_summary_uncertain, summary.uncertain)
            SummaryStat(R.string.review_summary_inferred, summary.inferred)
            SummaryStat(R.string.review_summary_low_confidence, summary.lowConfidence)
            SummaryStat(R.string.review_summary_unreported_confidence, summary.unreportedConfidence)
            SummaryStat(R.string.review_summary_critical_unresolved, summary.criticalUnresolved)
            Text(
                text = stringResource(
                    if (summary.isSafeToExportAsReviewed) {
                        R.string.review_summary_ready
                    } else {
                        R.string.review_summary_not_ready
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SummaryStat(labelRes: Int, value: Int) {
    Text(
        text = stringResource(labelRes, value),
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun FilterRow(selected: ReviewFilter, onSelect: (ReviewFilter) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall)) {
        Text(
            text = stringResource(R.string.review_filter_section),
            style = MaterialTheme.typography.labelLarge,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
        ) {
            ReviewFilter.entries.forEach { entry ->
                FilterChip(
                    selected = selected == entry,
                    onClick = { onSelect(entry) },
                    label = { Text(filterLabel(entry)) },
                )
            }
        }
    }
}

@Composable
private fun ReviewItemCard(
    item: ReviewItem,
    policy: ConfidencePolicy,
    onConfirm: (String) -> Unit,
    onCorrect: (String, String, String) -> Unit,
    onMarkMissing: (String) -> Unit,
) {
    val field = item.primaryField
    var draft by remember(item.id, field.currentValue) { mutableStateOf(field.currentValue) }
    val needsAttention = remember(item, policy) { item.needsAttention(policy) }
    val isMissing = item.provenance == ProvenanceState.MISSING

    Card(modifier = Modifier.fillMaxWidth().testTag(ConfidenceReviewTestTags.item(item.id))) {
        Column(
            modifier = Modifier.padding(StudioSpacing.large),
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.small),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                Badge(text = statusLabel(item.status))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
                Badge(
                    text = stringResource(
                        R.string.review_item_provenance,
                        provenanceLabel(item.provenance),
                    ),
                )
                if (needsAttention) {
                    Badge(
                        text = stringResource(R.string.review_filter_needs_review),
                        alert = true,
                    )
                }
            }
            Text(
                text = stringResource(
                    if (item.isCritical) R.string.review_item_critical else R.string.review_item_optional,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = confidenceText(item.elementConfidence),
                style = MaterialTheme.typography.bodyMedium,
            )
            item.engine.engineId?.let { engineId ->
                Text(
                    text = stringResource(R.string.review_engine_label, engineId),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item.note?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ComparisonPlaceholder(item)
            item.fields.forEach { reviewField ->
                key(reviewField.fieldId) {
                    FieldBlock(field = reviewField)
                }
            }
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.review_edit_label)) },
                textStyle = MaterialTheme.typography.bodyLarge,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
                Button(
                    onClick = { onConfirm(item.id) },
                    enabled = item.status == ReviewStatus.UNREVIEWED && !isMissing,
                ) {
                    Text(stringResource(R.string.review_action_confirm))
                }
                TextButton(
                    onClick = { onCorrect(item.id, field.fieldId, draft) },
                    enabled = draft != field.currentValue,
                ) {
                    Text(stringResource(R.string.review_action_save_correction))
                }
            }
            OutlinedButton(
                onClick = { onMarkMissing(item.id) },
                enabled = item.status != ReviewStatus.INTENTIONALLY_MISSING,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.review_action_mark_missing))
            }
        }
    }
}

@Composable
private fun FieldBlock(field: ReviewField) {
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall)) {
        Row(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
            Text(text = fieldLabel(field.fieldId), style = MaterialTheme.typography.labelLarge)
            Text(
                text = stringResource(
                    if (field.isCritical) R.string.review_item_critical else R.string.review_item_optional,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = field.currentValue.ifEmpty { stringResource(R.string.review_field_empty) },
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            text = stringResource(
                R.string.review_item_provenance,
                provenanceLabel(field.provenance),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        field.confidence?.let { confidence ->
            Text(
                text = stringResource(R.string.review_field_confidence, confidenceText(confidence)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ComparisonPlaceholder(item: ReviewItem) {
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall)) {
        Row(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
            ComparisonPanel(
                title = stringResource(R.string.review_comparison_original_title),
                detail = item.bounds?.let {
                    stringResource(
                        R.string.review_comparison_original_region,
                        it.pageIndex + 1,
                        it.width,
                        it.height,
                    )
                } ?: stringResource(R.string.review_field_empty),
                modifier = Modifier.weight(1f),
            )
            ComparisonPanel(
                title = stringResource(R.string.review_comparison_processed_title),
                detail = stringResource(
                    R.string.review_comparison_processed_variant,
                    item.engine.preprocessingVariant ?: stringResource(R.string.review_field_empty),
                ),
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = stringResource(R.string.review_comparison_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ComparisonPanel(title: String, detail: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Column(
            modifier = Modifier.padding(StudioSpacing.small),
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall),
        ) {
            Text(text = title, style = MaterialTheme.typography.labelMedium)
            Text(text = detail, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun HistorySection(history: List<com.universaldocumentstudio.app.spike.review.CorrectionEvent>) {
    Column(
        modifier = Modifier.fillMaxWidth().testTag(ConfidenceReviewTestTags.HISTORY),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.small),
    ) {
        Text(
            text = stringResource(R.string.review_history_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        if (history.isEmpty()) {
            Text(
                text = stringResource(R.string.review_history_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            history.forEach { event ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(StudioSpacing.medium),
                        verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall),
                    ) {
                        Text(
                            text = stringResource(
                                R.string.review_history_entry,
                                event.sequence,
                                correctionLabel(event.type),
                                provenanceLabel(event.beforeProvenance),
                                provenanceLabel(event.afterProvenance),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = stringResource(
                                R.string.review_history_values,
                                event.beforeValue.orEmpty(),
                                event.afterValue.orEmpty(),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Badge(text: String, alert: Boolean = false) {
    val container = if (alert) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val content = if (alert) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(shape = MaterialTheme.shapes.small, color = container, contentColor = content) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = StudioSpacing.small, vertical = StudioSpacing.extraSmall),
        )
    }
}

@Composable
private fun confidenceText(confidence: Confidence): String = when (confidence) {
    Confidence.Unknown -> stringResource(R.string.review_confidence_unknown)
    is Confidence.Reported -> when (confidence.scale) {
        ConfidenceScale.PROBABILITY_0_1 -> stringResource(
            R.string.review_confidence_probability,
            stringResource(confidenceLevelLabel(confidence.value)),
            confidence.value * 100.0,
        )

        ConfidenceScale.PERCENT_0_100 -> stringResource(
            R.string.review_confidence_percent,
            stringResource(confidenceLevelLabel(confidence.value / 100.0)),
            confidence.value,
        )

        ConfidenceScale.LOGIT_UNBOUNDED -> stringResource(R.string.review_confidence_logit)
        ConfidenceScale.UNKNOWN -> stringResource(R.string.review_confidence_unknown)
    }
}

private fun confidenceLevelLabel(normalized: Double): Int = when {
    normalized < 0.60 -> R.string.review_confidence_level_low
    normalized < 0.85 -> R.string.review_confidence_level_medium
    else -> R.string.review_confidence_level_high
}

@Composable
private fun provenanceLabel(state: ProvenanceState): String = stringResource(
    when (state) {
        ProvenanceState.DETECTED -> R.string.review_provenance_detected
        ProvenanceState.RECOGNIZED -> R.string.review_provenance_recognized
        ProvenanceState.RECONSTRUCTED -> R.string.review_provenance_reconstructed
        ProvenanceState.INFERRED -> R.string.review_provenance_inferred
        ProvenanceState.UNCERTAIN -> R.string.review_provenance_uncertain
        ProvenanceState.MISSING -> R.string.review_provenance_missing
        ProvenanceState.USER_CORRECTED -> R.string.review_provenance_user_corrected
        ProvenanceState.USER_AUTHORED -> R.string.review_provenance_user_authored
    },
)

@Composable
private fun statusLabel(status: ReviewStatus): String = stringResource(
    when (status) {
        ReviewStatus.UNREVIEWED -> R.string.review_status_unreviewed
        ReviewStatus.CONFIRMED -> R.string.review_status_confirmed
        ReviewStatus.CORRECTED -> R.string.review_status_corrected
        ReviewStatus.INTENTIONALLY_MISSING -> R.string.review_status_missing
    },
)

@Composable
private fun filterLabel(filter: ReviewFilter): String = stringResource(
    when (filter) {
        ReviewFilter.ALL -> R.string.review_filter_all
        ReviewFilter.NEEDS_REVIEW -> R.string.review_filter_needs_review
        ReviewFilter.UNCERTAIN -> R.string.review_filter_uncertain
        ReviewFilter.INFERRED -> R.string.review_filter_inferred
        ReviewFilter.MISSING -> R.string.review_filter_missing
        ReviewFilter.LOW_CONFIDENCE -> R.string.review_filter_low_confidence
    },
)

@Composable
private fun correctionLabel(type: CorrectionType): String = stringResource(
    when (type) {
        CorrectionType.CONFIRM -> R.string.review_correction_confirm
        CorrectionType.CORRECT_TEXT -> R.string.review_correction_correct_text
        CorrectionType.MARK_INTENTIONALLY_MISSING -> R.string.review_correction_mark_missing
    },
)

private fun fieldLabelRes(fieldId: String): Int? = when (fieldId) {
    "text" -> R.string.review_field_text
    "value" -> R.string.review_field_value
    "structure" -> R.string.review_field_structure
    "latex" -> R.string.review_field_latex
    else -> null
}

@Composable
private fun fieldLabel(fieldId: String): String =
    fieldLabelRes(fieldId)?.let { stringResource(it) } ?: fieldId
