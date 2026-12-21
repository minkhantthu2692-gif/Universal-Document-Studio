package com.universaldocumentstudio.app.ui.review

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.domain.ir.Confidence
import com.universaldocumentstudio.app.domain.ir.ConfidencePolicy
import com.universaldocumentstudio.app.domain.ir.ConfidenceScale
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.ProvenanceState
import com.universaldocumentstudio.app.domain.ir.SourceType
import com.universaldocumentstudio.app.domain.review.CorrectionEvent
import com.universaldocumentstudio.app.domain.review.CorrectionType
import com.universaldocumentstudio.app.domain.review.ReviewElementTypes
import com.universaldocumentstudio.app.domain.review.ReviewField
import com.universaldocumentstudio.app.domain.review.ReviewFilter
import com.universaldocumentstudio.app.domain.review.ReviewItem
import com.universaldocumentstudio.app.domain.review.ReviewSession
import com.universaldocumentstudio.app.domain.review.ReviewSourcePreview
import com.universaldocumentstudio.app.domain.review.ReviewStatus
import com.universaldocumentstudio.app.domain.review.ReviewSummary
import com.universaldocumentstudio.app.ui.components.StudioContentState
import com.universaldocumentstudio.app.ui.components.StudioEmptyState
import com.universaldocumentstudio.app.ui.components.StudioErrorState
import com.universaldocumentstudio.app.ui.components.StudioLoadingState
import com.universaldocumentstudio.app.ui.components.StudioSectionHeader
import com.universaldocumentstudio.app.ui.components.resolveStudioContentState
import com.universaldocumentstudio.app.ui.render.VirtualizedPageViewer
import com.universaldocumentstudio.app.ui.theme.StudioSpacing
import java.text.DateFormat
import java.util.Date

object ReviewTestTags {
    const val SCREEN = "review-screen"
    const val SUMMARY = "review-summary"
    const val SAVE_STATUS = "review-save-status"
    const val UNDO = "review-undo"
    const val REDO = "review-redo"
    const val EMPTY = "review-empty"
    const val LOAD_ERROR = "review-load-error"
    const val HISTORY = "review-history"
    const val ORDER_NOTE = "review-order-note"
    const val PREVIEW_SECTION = "review-preview-section"
    const val PREVIEW_ORIGINAL = "review-preview-original"
    const val PREVIEW_PROCESSED = "review-preview-processed"
    const val PREVIEW_VIEWER = "review-preview-viewer"
    const val PREVIEW_MESSAGE = "review-preview-message"

    fun item(id: String): String = "review-item-$id"
    fun field(itemId: String, fieldId: String): String = "review-field-$itemId-$fieldId"
    fun confirm(itemId: String): String = "review-confirm-$itemId"
    fun save(itemId: String): String = "review-save-$itemId"
    fun missing(itemId: String): String = "review-missing-$itemId"
    fun exclude(itemId: String): String = "review-exclude-$itemId"
}

@Composable
fun ReviewRoute(
    sessionId: String,
    modifier: Modifier = Modifier,
    viewModel: ReviewViewModel = viewModel(
        factory = ReviewViewModel.factory(LocalContext.current.applicationContext, sessionId),
    ),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ReviewScreen(
        state = state,
        actions = ReviewActions(
            onConfirm = viewModel::confirm,
            onCorrect = viewModel::correctText,
            onMarkMissing = viewModel::markIntentionallyMissing,
            onReclassify = viewModel::reclassify,
            onMoveUp = viewModel::moveUp,
            onMoveDown = viewModel::moveDown,
            onToggleExcluded = viewModel::setExcludedFromExport,
            onUndo = viewModel::undo,
            onRedo = viewModel::redo,
            onFilter = viewModel::setFilter,
            onRetryLoad = viewModel::retryLoad,
            onRetrySave = viewModel::retrySave,
        ),
        modifier = modifier,
    )
}

@Composable
fun ReviewScreen(
    state: ReviewUiState,
    actions: ReviewActions,
    modifier: Modifier = Modifier,
    policy: ConfidencePolicy = ConfidencePolicy(),
) {
    when (
        resolveStudioContentState(
            isLoading = state.isLoading,
            loadFailed = state.loadFailed,
            isEmpty = state.session == null,
        )
    ) {
        StudioContentState.LOADING -> LoadingState(modifier)
        StudioContentState.ERROR -> LoadErrorState(actions.onRetryLoad, modifier)
        StudioContentState.EMPTY -> EmptyState(modifier)
        StudioContentState.CONTENT -> ReviewContent(
            state = state,
            actions = actions,
            policy = policy,
            modifier = modifier,
        )
    }
}

@Composable
private fun LoadingState(modifier: Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        StudioLoadingState(label = stringResource(R.string.review_loading))
    }
}

@Composable
private fun LoadErrorState(onRetry: () -> Unit, modifier: Modifier) {
    StudioErrorState(
        message = stringResource(R.string.review_load_failed),
        retryLabel = stringResource(R.string.review_load_retry),
        onRetry = onRetry,
        modifier = modifier
            .fillMaxSize()
            .padding(StudioSpacing.content),
        messageModifier = Modifier.testTag(ReviewTestTags.LOAD_ERROR),
    )
}

@Composable
private fun EmptyState(modifier: Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(StudioSpacing.content),
        contentAlignment = Alignment.Center,
    ) {
        StudioEmptyState(
            message = stringResource(R.string.review_empty),
            messageStyle = MaterialTheme.typography.bodyLarge,
            messageColor = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(ReviewTestTags.EMPTY),
        )
    }
}

@Composable
private fun ReviewContent(
    state: ReviewUiState,
    actions: ReviewActions,
    policy: ConfidencePolicy,
    modifier: Modifier,
) {
    val session = state.session ?: return
    val summary = remember(session, policy) { session.summary(policy) }
    val visible = remember(session, state.filter, policy) {
        session.filtered(state.filter, policy)
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag(ReviewTestTags.SCREEN),
        contentPadding = PaddingValues(
            start = StudioSpacing.content,
            end = StudioSpacing.content,
            top = StudioSpacing.large,
            bottom = StudioSpacing.extraLarge,
        ),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        item(key = "header") {
            ReviewHeader(
                session = session,
                saveStatus = state.saveStatus,
                onRetrySave = actions.onRetrySave,
            )
        }
        item(key = "summary") {
            SummaryCard(summary)
        }
        item(key = "preview") {
            ReviewPreviewSection(sourcePreview = state.sourcePreview)
        }
        item(key = "undo") {
            UndoRow(session = session, actions = actions)
        }
        item(key = "filters") {
            FilterRow(selected = state.filter, onSelect = actions.onFilter)
        }
        if (visible.isEmpty()) {
            item(key = "empty") {
                StudioEmptyState(
                    message = stringResource(R.string.review_no_items),
                    messageStyle = MaterialTheme.typography.bodyMedium,
                    messageColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag(ReviewTestTags.EMPTY),
                )
            }
        } else {
            items(visible, key = { it.id }) { item ->
                ReviewItemCard(
                    item = item,
                    session = session,
                    policy = policy,
                    actions = actions,
                )
            }
        }
        item(key = "history") {
            HistorySection(history = session.history)
        }
    }
}

@Composable
private fun ReviewHeader(
    session: ReviewSession,
    saveStatus: ReviewSaveStatus,
    onRetrySave: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall)) {
        Text(
            text = session.documentTitle.ifBlank { stringResource(R.string.review_title) },
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(R.string.review_document_id, session.documentId),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
        ) {
            Text(
                text = stringResource(
                    when (saveStatus) {
                        ReviewSaveStatus.IDLE -> R.string.review_save_idle
                        ReviewSaveStatus.SAVING -> R.string.review_save_saving
                        ReviewSaveStatus.SAVED -> R.string.review_save_saved
                        ReviewSaveStatus.FAILED -> R.string.review_save_failed
                    },
                ),
                style = MaterialTheme.typography.labelMedium,
                color = if (saveStatus == ReviewSaveStatus.FAILED) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier
                    .testTag(ReviewTestTags.SAVE_STATUS)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
            if (saveStatus == ReviewSaveStatus.FAILED) {
                TextButton(onClick = onRetrySave) {
                    Text(stringResource(R.string.review_save_retry))
                }
            }
        }
        Text(
            text = stringResource(R.string.review_uncalibrated_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SummaryCard(summary: ReviewSummary) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ReviewTestTags.SUMMARY),
    ) {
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
            SummaryStat(R.string.review_summary_excluded, summary.excluded)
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
private fun UndoRow(session: ReviewSession, actions: ReviewActions) {
    Row(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
        OutlinedButton(
            onClick = actions.onUndo,
            enabled = session.canUndo,
            modifier = Modifier.testTag(ReviewTestTags.UNDO),
        ) {
            Text(stringResource(R.string.review_undo))
        }
        OutlinedButton(
            onClick = actions.onRedo,
            enabled = session.canRedo,
            modifier = Modifier.testTag(ReviewTestTags.REDO),
        ) {
            Text(stringResource(R.string.review_redo))
        }
    }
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
        Text(
            text = stringResource(R.string.review_order_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(ReviewTestTags.ORDER_NOTE),
        )
    }
}

private enum class ReviewPreviewMode {
    ORIGINAL,
    PROCESSED,
}

@Composable
private fun ReviewPreviewSection(sourcePreview: ReviewSourcePreview?) {
    var mode by remember { mutableStateOf(ReviewPreviewMode.ORIGINAL) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ReviewTestTags.PREVIEW_SECTION),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.small),
    ) {
        StudioSectionHeader(
            title = stringResource(R.string.review_preview_title),
            titleStyle = MaterialTheme.typography.titleMedium,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
        ) {
            FilterChip(
                selected = mode == ReviewPreviewMode.ORIGINAL,
                onClick = { mode = ReviewPreviewMode.ORIGINAL },
                label = { Text(stringResource(R.string.review_preview_original)) },
                modifier = Modifier.testTag(ReviewTestTags.PREVIEW_ORIGINAL),
            )
            FilterChip(
                selected = mode == ReviewPreviewMode.PROCESSED,
                onClick = { mode = ReviewPreviewMode.PROCESSED },
                label = { Text(stringResource(R.string.review_preview_processed)) },
                modifier = Modifier.testTag(ReviewTestTags.PREVIEW_PROCESSED),
            )
        }
        when (mode) {
            ReviewPreviewMode.ORIGINAL -> OriginalSourcePreview(sourcePreview)
            ReviewPreviewMode.PROCESSED -> ProcessedPreview(sourcePreview)
        }
    }
}

@Composable
private fun OriginalSourcePreview(sourcePreview: ReviewSourcePreview?) {
    val sourceFile = sourcePreview?.sourceFile
    when {
        sourcePreview == null -> PreviewMessage(stringResource(R.string.review_preview_unavailable))
        sourceFile == null -> PreviewMessage(stringResource(R.string.review_preview_source_missing))
        sourcePreview.sourceType != SourceType.PDF || sourcePreview.pageSizes.isEmpty() ->
            PreviewMessage(stringResource(R.string.review_preview_only_pdf))

        else -> {
            VirtualizedPageViewer(
                sourceFile = sourceFile,
                sourceType = sourcePreview.sourceType,
                pageSizes = sourcePreview.pageSizes,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(REVIEW_PREVIEW_HEIGHT)
                    .testTag(ReviewTestTags.PREVIEW_VIEWER),
            )
            Text(
                text = stringResource(R.string.review_preview_original_caption),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ProcessedPreview(sourcePreview: ReviewSourcePreview?) {
    if (sourcePreview != null &&
        !sourcePreview.processedVariantAvailable &&
        sourcePreview.pageSizes.isNotEmpty()
    ) {
        VirtualizedPageViewer(
            sourceFile = null,
            sourceType = sourcePreview.sourceType,
            pageSizes = sourcePreview.pageSizes,
            modifier = Modifier
                .fillMaxWidth()
                .height(REVIEW_PROCESSED_PREVIEW_HEIGHT)
                .testTag(ReviewTestTags.PREVIEW_VIEWER),
        )
    }
    PreviewMessage(stringResource(R.string.review_preview_processed_note))
}

@Composable
private fun PreviewMessage(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ReviewTestTags.PREVIEW_MESSAGE),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReviewItemCard(
    item: ReviewItem,
    session: ReviewSession,
    policy: ConfidencePolicy,
    actions: ReviewActions,
) {
    val needsAttention = remember(item, policy) { item.needsAttention(policy) }
    val isMissing = item.provenance == ProvenanceState.MISSING
    val siblings = remember(session.items, item.containerId) {
        session.items
            .filter { it.containerId == item.containerId }
            .sortedWith(compareBy({ it.order }, { it.id }))
    }
    val index = siblings.indexOfFirst { it.id == item.id }
    val canMoveUp = index > 0
    val canMoveDown = index >= 0 && index < siblings.lastIndex

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ReviewTestTags.item(item.id)),
    ) {
        Column(
            modifier = Modifier.padding(StudioSpacing.large),
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.small),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
                Badge(text = statusLabel(item.status))
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
                verticalArrangement = Arrangement.spacedBy(StudioSpacing.small),
            ) {
                Badge(text = typeLabel(item.elementType))
                Badge(
                    text = stringResource(
                        R.string.review_item_provenance,
                        provenanceLabel(item.provenance),
                    ),
                )
                if (needsAttention) {
                    Badge(text = stringResource(R.string.review_filter_needs_review), alert = true)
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
            item.location?.let { bounds ->
                Text(
                    text = stringResource(
                        R.string.review_source_region,
                        item.pageIndex + 1,
                        bounds.width,
                        bounds.height,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item.uncertaintyRegionIds.takeIf { it.isNotEmpty() }?.let { regions ->
                Text(
                    text = stringResource(R.string.review_regions_linked, regions.size),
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
            item.fields.forEach { field ->
                key(field.fieldId) {
                    FieldBlock(
                        itemId = item.id,
                        field = field,
                        onCorrect = actions.onCorrect,
                    )
                }
            }
            HorizontalDivider()
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
                verticalArrangement = Arrangement.spacedBy(StudioSpacing.small),
            ) {
                Button(
                    onClick = { actions.onConfirm(item.id) },
                    enabled = item.status == ReviewStatus.UNREVIEWED &&
                        !isMissing &&
                        !item.excludedFromExport,
                    modifier = Modifier.testTag(ReviewTestTags.confirm(item.id)),
                ) {
                    Text(stringResource(R.string.review_action_confirm))
                }
                OutlinedButton(
                    onClick = { actions.onMarkMissing(item.id) },
                    enabled = item.status != ReviewStatus.INTENTIONALLY_MISSING,
                    modifier = Modifier.testTag(ReviewTestTags.missing(item.id)),
                ) {
                    Text(stringResource(R.string.review_action_mark_missing))
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
                modifier = Modifier.semantics(mergeDescendants = true) {},
            ) {
                Text(
                    text = stringResource(R.string.review_exclude_label),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = item.excludedFromExport,
                    onCheckedChange = { actions.onToggleExcluded(item.id, it) },
                    modifier = Modifier.testTag(ReviewTestTags.exclude(item.id)),
                )
            }
            ReclassifyRow(item = item, onReclassify = actions.onReclassify)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
                TextButton(
                    onClick = { actions.onMoveUp(item.id) },
                    enabled = canMoveUp,
                ) {
                    Text(stringResource(R.string.review_move_up))
                }
                TextButton(
                    onClick = { actions.onMoveDown(item.id) },
                    enabled = canMoveDown,
                ) {
                    Text(stringResource(R.string.review_move_down))
                }
            }
        }
    }
}

@Composable
private fun FieldBlock(
    itemId: String,
    field: ReviewField,
    onCorrect: (String, String, String) -> Unit,
) {
    var draft by remember(itemId, field.fieldId, field.currentValue) {
        mutableStateOf(field.currentValue)
    }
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
            text = stringResource(
                R.string.review_original_value,
                field.originalValue.ifEmpty { stringResource(R.string.review_field_empty) },
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(
                R.string.review_current_value,
                field.currentValue.ifEmpty { stringResource(R.string.review_field_empty) },
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            text = stringResource(R.string.review_item_provenance, provenanceLabel(field.provenance)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.review_field_confidence, confidenceShort(field.confidence)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            modifier = Modifier
                .fillMaxWidth()
                .testTag(ReviewTestTags.field(itemId, field.fieldId)),
            label = {
                Text(stringResource(R.string.review_edit_field_label, fieldLabel(field.fieldId)))
            },
            textStyle = MaterialTheme.typography.bodyLarge,
            minLines = 1,
            maxLines = 6,
        )
        TextButton(
            onClick = { onCorrect(itemId, field.fieldId, draft) },
            enabled = draft != field.currentValue,
            modifier = Modifier.testTag(ReviewTestTags.save(itemId)),
        ) {
            Text(stringResource(R.string.review_action_save_correction))
        }
    }
}

@Composable
private fun ReclassifyRow(item: ReviewItem, onReclassify: (String, ElementType) -> Unit) {
    val options = ReviewElementTypes.reclassifiableTypes(item.elementType)
    if (options.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall)) {
        Text(
            text = stringResource(R.string.review_reclassify_title),
            style = MaterialTheme.typography.labelLarge,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
        ) {
            options.forEach { type ->
                FilterChip(
                    selected = false,
                    onClick = { onReclassify(item.id, type) },
                    label = { Text(typeLabel(type)) },
                )
            }
        }
    }
}

@Composable
private fun HistorySection(history: List<CorrectionEvent>) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ReviewTestTags.HISTORY),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.small),
    ) {
        StudioSectionHeader(
            title = stringResource(R.string.review_history_title),
            titleStyle = MaterialTheme.typography.titleMedium,
        )
        if (history.isEmpty()) {
            Text(
                text = stringResource(R.string.review_history_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            history.takeLast(MAX_HISTORY_ROWS).reversed().forEach { event ->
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
                        Text(
                            text = DateFormat.getDateTimeInstance(
                                DateFormat.SHORT,
                                DateFormat.SHORT,
                            ).format(Date(event.timestampEpochMillis)),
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
            modifier = Modifier.padding(
                horizontal = StudioSpacing.small,
                vertical = StudioSpacing.extraSmall,
            ),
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
    }
}

@Composable
private fun confidenceShort(confidence: Confidence): String = when (confidence) {
    Confidence.Unknown -> stringResource(R.string.review_confidence_short_unknown)
    is Confidence.Reported -> when (confidence.scale) {
        ConfidenceScale.PROBABILITY_0_1 -> stringResource(
            R.string.review_confidence_short_probability,
            stringResource(confidenceLevelLabel(confidence.value)),
            confidence.value * 100.0,
        )

        ConfidenceScale.PERCENT_0_100 -> stringResource(
            R.string.review_confidence_short_percent,
            stringResource(confidenceLevelLabel(confidence.value / 100.0)),
            confidence.value,
        )

        ConfidenceScale.LOGIT_UNBOUNDED -> stringResource(R.string.review_confidence_short_logit)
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
        ProvenanceState.UNKNOWN -> R.string.review_provenance_unknown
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
        ReviewFilter.MISSING -> R.string.review_filter_missing
        ReviewFilter.UNCERTAIN -> R.string.review_filter_uncertain
        ReviewFilter.INFERRED -> R.string.review_filter_inferred
        ReviewFilter.LOW_CONFIDENCE -> R.string.review_filter_low_confidence
        ReviewFilter.EXCLUDED -> R.string.review_filter_excluded
    },
)

@Composable
private fun correctionLabel(type: CorrectionType): String = stringResource(
    when (type) {
        CorrectionType.CONFIRM -> R.string.review_correction_confirm
        CorrectionType.CORRECT_TEXT -> R.string.review_correction_correct_text
        CorrectionType.MARK_INTENTIONALLY_MISSING -> R.string.review_correction_mark_missing
        CorrectionType.RECLASSIFY -> R.string.review_correction_reclassify
        CorrectionType.MOVE -> R.string.review_correction_move
        CorrectionType.EXCLUDE_FROM_EXPORT -> R.string.review_correction_exclude
        CorrectionType.UNDO -> R.string.review_correction_undo
        CorrectionType.REDO -> R.string.review_correction_redo
    },
)

@Composable
private fun typeLabel(type: ElementType): String = stringResource(
    when (type) {
        ElementType.PARAGRAPH,
        ElementType.HEADING,
        ElementType.HEADER,
        ElementType.FOOTER,
        ElementType.FOOTNOTE,
        -> R.string.review_type_text

        ElementType.LIST -> R.string.review_type_list
        ElementType.IMAGE -> R.string.review_type_image
        ElementType.FIGURE -> R.string.review_type_figure
        ElementType.TABLE -> R.string.review_type_table
        ElementType.CHART -> R.string.review_type_chart
        ElementType.EQUATION -> R.string.review_type_equation
        ElementType.SHAPE,
        ElementType.CONNECTOR,
        ElementType.GROUP,
        -> R.string.review_type_shape

        ElementType.COMMENT,
        ElementType.HIGHLIGHT,
        ElementType.NOTE,
        -> R.string.review_type_annotation

        ElementType.UNKNOWN -> R.string.review_type_unknown
    },
)

@Composable
private fun fieldLabel(fieldId: String): String {
    val cell = CELL_FIELD.matchEntire(fieldId)
    if (cell != null) {
        val row = cell.groupValues[1].toIntOrNull()
        val column = cell.groupValues[2].toIntOrNull()
        if (row != null && column != null) {
            return stringResource(R.string.review_field_cell, row + 1, column + 1)
        }
    }
    return when (fieldId) {
        "text" -> stringResource(R.string.review_field_text)
        "latex" -> stringResource(R.string.review_field_latex)
        "plain-text" -> stringResource(R.string.review_field_plain_text)
        "alt-text" -> stringResource(R.string.review_field_alt_text)
        "title" -> stringResource(R.string.review_field_title)
        "annotation-text" -> stringResource(R.string.review_field_note)
        else -> fieldId
    }
}

private val CELL_FIELD = Regex("^cell-(\\d+)-(\\d+)$")

private const val MAX_HISTORY_ROWS = 50
private val REVIEW_PREVIEW_HEIGHT = 280.dp
private val REVIEW_PROCESSED_PREVIEW_HEIGHT = 160.dp
