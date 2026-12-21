package com.universaldocumentstudio.app.ui.extraction

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.domain.extraction.ExtractionCapability
import com.universaldocumentstudio.app.domain.extraction.ExtractionConfiguration
import com.universaldocumentstudio.app.domain.extraction.ExtractionFailureReason
import com.universaldocumentstudio.app.domain.extraction.ExtractionJobMessages
import com.universaldocumentstudio.app.domain.extraction.ExtractionStages
import com.universaldocumentstudio.app.domain.extraction.ExtractionSummary
import com.universaldocumentstudio.app.domain.extraction.ExtractionUnsupportedReason
import com.universaldocumentstudio.app.domain.extraction.extractionCapabilitiesFor
import com.universaldocumentstudio.app.domain.extraction.extractionFailureReasonFromMessage
import com.universaldocumentstudio.app.domain.extraction.extractionUnsupportedReasonFromMessage
import com.universaldocumentstudio.app.domain.intake.SourceFormat
import com.universaldocumentstudio.app.domain.intake.SourceRegistration
import com.universaldocumentstudio.app.domain.ir.ExtractionMethod
import com.universaldocumentstudio.app.domain.job.JobFailureReason
import com.universaldocumentstudio.app.domain.job.JobState
import com.universaldocumentstudio.app.ui.components.StudioEmptyState
import com.universaldocumentstudio.app.ui.components.StudioErrorState
import com.universaldocumentstudio.app.ui.components.StudioListCard
import com.universaldocumentstudio.app.ui.components.StudioLoadingState
import com.universaldocumentstudio.app.ui.components.StudioSectionHeader
import com.universaldocumentstudio.app.ui.theme.StudioSpacing

object ExtractionTestTags {
    const val SURFACE = "extraction-surface"
    const val SOURCES_LOADING = "extraction-sources-loading"
    const val SOURCES_ERROR = "extraction-sources-error"
    const val SOURCES_RETRY = "extraction-sources-retry"
    const val SOURCES_EMPTY = "extraction-sources-empty"
    const val SOURCE_UNSUPPORTED_NOTE = "extraction-source-unsupported-note"
    const val CONTINUE_TO_CONFIGURE = "extraction-continue-configure"
    const val CONFIGURE_BACK = "extraction-configure-back"
    const val LATEST_RESULT_CARD = "extraction-latest-result"
    const val LATEST_RESULT_RETRY = "extraction-latest-result-retry"
    const val VIEW_LATEST = "extraction-view-latest"
    const val PACKS_LOADING = "extraction-packs-loading"
    const val PACKS_ERROR = "extraction-packs-error"
    const val PACKS_RETRY = "extraction-packs-retry"
    const val OCR_NO_PACKS = "extraction-ocr-no-packs"
    const val CONFIG_ERROR = "extraction-config-error"
    const val ENQUEUE_ERROR = "extraction-enqueue-error"
    const val ENQUEUE_PROGRESS = "extraction-enqueue-progress"
    const val START = "extraction-start"
    const val STATUS_QUEUED = "extraction-status-queued"
    const val STATUS_RUNNING = "extraction-status-running"
    const val STATUS_PROGRESS = "extraction-status-progress"
    const val STATUS_SUCCEEDED = "extraction-status-succeeded"
    const val STATUS_FAILED = "extraction-status-failed"
    const val STATUS_CANCELLED = "extraction-status-cancelled"
    const val STATUS_UNAVAILABLE = "extraction-status-unavailable"
    const val CANCEL = "extraction-cancel"
    const val CANCEL_ERROR = "extraction-cancel-error"
    const val RETRY = "extraction-retry"
    const val CHOOSE_ANOTHER = "extraction-choose-another"
    const val STATUS_BACK_TO_CONFIGURE = "extraction-status-back-configure"
    const val RESULT_SUMMARY = "extraction-result-summary"
    const val RESULT_LOADING = "extraction-result-loading"
    const val RESULT_ERROR = "extraction-result-error"
    const val RESULT_RETRY = "extraction-result-retry"
    const val REVIEW_RESULT = "extraction-review-result"

    fun source(id: String): String = "extraction-source-$id"

    fun primaryPack(packId: String): String = "extraction-primary-pack-$packId"

    fun companionPack(packId: String): String = "extraction-companion-pack-$packId"
}

/** User callbacks of the extraction screen. */
data class ExtractionActions(
    val onSelectSource: (String) -> Unit = {},
    val onRetryLoadSources: () -> Unit = {},
    val onContinueToConfigure: () -> Unit = {},
    val onBackToSource: () -> Unit = {},
    val onSelectPrimaryPack: (String) -> Unit = {},
    val onToggleCompanionPack: (String) -> Unit = {},
    val onRetryLoadPacks: () -> Unit = {},
    val onStartExtraction: () -> Unit = {},
    val onCancelExtraction: () -> Unit = {},
    val onRetryExtraction: () -> Unit = {},
    val onViewLatestResult: () -> Unit = {},
    val onReturnToConfigure: () -> Unit = {},
    val onChooseAnotherSource: () -> Unit = {},
    val onRetryLoadResult: () -> Unit = {},
    val onReviewResult: (String) -> Unit = {},
)

/**
 * Content-only extraction flow: source selection, format-specific options and persisted job status.
 *
 * Only implemented capabilities are offered. Format labels, progress stages and failure messages
 * come from typed domain outcomes and localized resources; no engine text or document content is
 * rendered.
 */
@Composable
fun ExtractionScreen(
    state: ExtractionUiState,
    modifier: Modifier = Modifier,
    actions: ExtractionActions = ExtractionActions(),
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag(ExtractionTestTags.SURFACE),
        contentPadding = PaddingValues(
            horizontal = StudioSpacing.content,
            vertical = StudioSpacing.large,
        ),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        item(key = "step-header") {
            StepHeader(state.step)
        }
        when (state.step) {
            ExtractionStep.SOURCE -> sourceStepContent(state, actions)
            ExtractionStep.CONFIGURE -> item(key = "configure") {
                ConfigurationContent(state = state, actions = actions)
            }

            ExtractionStep.STATUS -> item(key = "status") {
                StatusContent(state = state, actions = actions)
            }
        }
    }
}

@Composable
private fun StepHeader(step: ExtractionStep) {
    val (titleRes, descriptionRes) = when (step) {
        ExtractionStep.SOURCE -> R.string.extraction_step_source_heading to
            R.string.extraction_step_source_description

        ExtractionStep.CONFIGURE -> R.string.extraction_step_configure_heading to
            R.string.extraction_step_configure_description

        ExtractionStep.STATUS -> R.string.extraction_step_status_heading to
            R.string.extraction_step_status_description
    }
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall)) {
        Text(
            text = stringResource(R.string.extraction_step_indicator, step.ordinal + 1, 3),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        StudioSectionHeader(title = stringResource(titleRes))
        Text(
            text = stringResource(descriptionRes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun LazyListScope.sourceStepContent(
    state: ExtractionUiState,
    actions: ExtractionActions,
) {
    when {
        state.isLoadingSources -> item(key = "sources-loading") {
            StudioLoadingState(
                label = stringResource(R.string.extraction_sources_loading),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ExtractionTestTags.SOURCES_LOADING),
            )
        }

        state.loadSourcesFailed -> item(key = "sources-error") {
            StudioErrorState(
                message = stringResource(R.string.extraction_sources_load_error),
                retryLabel = stringResource(R.string.intake_error_retry),
                onRetry = actions.onRetryLoadSources,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ExtractionTestTags.SOURCES_ERROR),
                retryModifier = Modifier.testTag(ExtractionTestTags.SOURCES_RETRY),
            )
        }

        state.sources.isEmpty() -> item(key = "sources-empty") {
            StudioEmptyState(
                message = stringResource(R.string.extraction_sources_empty),
                supportingText = stringResource(R.string.extraction_sources_empty_body),
                messageStyle = MaterialTheme.typography.bodyLarge,
                messageColor = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ExtractionTestTags.SOURCES_EMPTY),
            )
        }

        else -> {
            items(
                items = state.sources,
                key = { source -> "source-${source.id}" },
            ) { source ->
                SourceCard(
                    source = source,
                    selected = source.id == state.selectedSourceId,
                    onClick = { actions.onSelectSource(source.id) },
                    modifier = Modifier
                        .testTag(ExtractionTestTags.source(source.id))
                        .semantics { selected = source.id == state.selectedSourceId },
                )
            }
            val capabilities = state.selectedCapabilities
            if (capabilities != null && !capabilities.isSupported) {
                item(key = "unsupported-note") {
                    Text(
                        text = stringResource(R.string.extraction_source_unsupported_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(ExtractionTestTags.SOURCE_UNSUPPORTED_NOTE),
                    )
                }
            }
            item(key = "continue") {
                Button(
                    onClick = actions.onContinueToConfigure,
                    enabled = state.canContinueToConfigure,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(ExtractionTestTags.CONTINUE_TO_CONFIGURE),
                ) {
                    Text(stringResource(R.string.extraction_continue_to_configure))
                }
            }
        }
    }
}

@Composable
private fun SourceCard(
    source: SourceRegistration,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val formatLabel = if (source.format == SourceFormat.UNKNOWN) {
        stringResource(R.string.intake_format_unknown)
    } else {
        source.format.extension.uppercase()
    }
    val capabilityLabel = when (extractionCapabilitiesFor(source.format).capability) {
        ExtractionCapability.NATIVE_TEXT -> stringResource(R.string.extraction_capability_native)
        ExtractionCapability.OCR -> stringResource(R.string.extraction_source_requires_ocr)
        ExtractionCapability.UNSUPPORTED -> stringResource(R.string.extraction_source_unsupported)
    }
    StudioListCard(
        title = source.displayName,
        supportingText = stringResource(
            R.string.extraction_source_summary,
            formatLabel,
            capabilityLabel,
        ),
        onClick = onClick,
        leadingContent = {
            RadioButton(selected = selected, onClick = null)
        },
        modifier = modifier,
    )
}

@Composable
private fun ConfigurationContent(
    state: ExtractionUiState,
    actions: ExtractionActions,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        TextButton(
            onClick = actions.onBackToSource,
            enabled = !state.isStarting && !state.isJobActive,
            modifier = Modifier.testTag(ExtractionTestTags.CONFIGURE_BACK),
        ) {
            Text(stringResource(R.string.extraction_change_source))
        }
        state.selectedSource?.let { source ->
            Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall)) {
                Text(
                    text = source.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = sourceSummaryText(source),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        state.latestSummary?.let { summary ->
            StudioListCard(
                title = stringResource(R.string.extraction_latest_saved_heading),
                supportingText = summary.displayName,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ExtractionTestTags.LATEST_RESULT_CARD),
                content = {
                    Text(
                        text = resultCountsText(summary),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(
                        onClick = actions.onViewLatestResult,
                        enabled = !state.isStarting && !state.isJobActive,
                        modifier = Modifier.testTag(ExtractionTestTags.VIEW_LATEST),
                    ) {
                        Text(stringResource(R.string.extraction_latest_saved_view))
                    }
                },
            )
        }
        if (state.latestSummary == null && state.resultLoadFailed) {
            Text(
                text = stringResource(R.string.extraction_latest_result_load_error),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ExtractionTestTags.RESULT_ERROR),
            )
            TextButton(
                onClick = actions.onRetryLoadResult,
                modifier = Modifier.testTag(ExtractionTestTags.LATEST_RESULT_RETRY),
            ) {
                Text(stringResource(R.string.intake_error_retry))
            }
        }
        when (state.selectedCapabilities?.capability) {
            ExtractionCapability.NATIVE_TEXT -> {
                Text(
                    text = stringResource(R.string.extraction_native_info),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            ExtractionCapability.OCR -> OcrConfigurationContent(state = state, actions = actions)

            ExtractionCapability.UNSUPPORTED, null -> {
                Text(
                    text = stringResource(R.string.extraction_source_unsupported_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        state.configurationError?.let { error ->
            Text(
                text = stringResource(configurationErrorRes(error)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ExtractionTestTags.CONFIG_ERROR),
            )
        }
        if (state.enqueueFailed) {
            Text(
                text = stringResource(R.string.extraction_enqueue_failed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ExtractionTestTags.ENQUEUE_ERROR),
            )
        }
        if (state.isStarting) {
            StudioLoadingState(
                label = stringResource(R.string.extraction_starting),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ExtractionTestTags.ENQUEUE_PROGRESS),
            )
        }
        Button(
            onClick = actions.onStartExtraction,
            enabled = state.canStartExtraction,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(ExtractionTestTags.START),
        ) {
            Text(stringResource(R.string.extraction_start))
        }
    }
}

@Composable
private fun OcrConfigurationContent(
    state: ExtractionUiState,
    actions: ExtractionActions,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        StudioSectionHeader(
            title = stringResource(R.string.extraction_ocr_heading),
            titleStyle = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = stringResource(R.string.extraction_ocr_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when {
            state.isLoadingPacks -> {
                StudioLoadingState(
                    label = stringResource(R.string.extraction_ocr_loading),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(ExtractionTestTags.PACKS_LOADING),
                )
            }

            state.packsLoadFailed -> {
                StudioErrorState(
                    message = stringResource(R.string.extraction_ocr_load_error),
                    retryLabel = stringResource(R.string.extraction_ocr_retry),
                    onRetry = actions.onRetryLoadPacks,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(ExtractionTestTags.PACKS_ERROR),
                    retryModifier = Modifier.testTag(ExtractionTestTags.PACKS_RETRY),
                )
            }

            state.installedPacks.isEmpty() -> {
                Text(
                    text = stringResource(R.string.extraction_ocr_no_packs),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(ExtractionTestTags.OCR_NO_PACKS),
                )
                Text(
                    text = stringResource(R.string.extraction_ocr_no_packs_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            else -> {
                val enabled = !state.isStarting && !state.isJobActive
                Text(
                    text = stringResource(R.string.extraction_ocr_primary_heading),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.semantics { heading() },
                )
                Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall)) {
                    state.installedPacks.forEach { pack ->
                        val packId = pack.manifest.packId.value
                        val selected = state.primaryPackId == packId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(ExtractionTestTags.primaryPack(packId))
                                .selectable(
                                    selected = selected,
                                    enabled = enabled,
                                    role = Role.RadioButton,
                                    onClick = { actions.onSelectPrimaryPack(packId) },
                                )
                                .padding(vertical = StudioSpacing.extraSmall),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = null,
                                enabled = enabled,
                            )
                            Text(
                                text = stringResource(
                                    R.string.extraction_pack_label,
                                    pack.manifest.language.languageTag,
                                    pack.manifest.versionLabel,
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                }
                if (state.primaryPackId == null) {
                    Text(
                        text = stringResource(R.string.extraction_ocr_primary_required_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.extraction_ocr_companions_heading),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = stringResource(
                            R.string.extraction_ocr_companions_description,
                            ExtractionConfiguration.MAX_COMPANION_PACKS,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val otherPacks = state.installedPacks.filter {
                        it.manifest.packId.value != state.primaryPackId
                    }
                    if (otherPacks.isEmpty()) {
                        Text(
                            text = stringResource(R.string.extraction_ocr_no_companions),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
                        ) {
                            otherPacks.forEach { pack ->
                                val packId = pack.manifest.packId.value
                                val selected = packId in state.companionPackIds
                                FilterChip(
                                    selected = selected,
                                    onClick = { actions.onToggleCompanionPack(packId) },
                                    enabled = enabled && (selected || !state.companionLimitReached),
                                    label = {
                                        Text(
                                            stringResource(
                                                R.string.extraction_pack_label,
                                                pack.manifest.language.languageTag,
                                                pack.manifest.versionLabel,
                                            ),
                                        )
                                    },
                                    modifier = Modifier.testTag(
                                        ExtractionTestTags.companionPack(packId),
                                    ),
                                )
                            }
                        }
                    }
                    if (state.companionLimitReached) {
                        Text(
                            text = stringResource(
                                R.string.extraction_ocr_companion_limit,
                                ExtractionConfiguration.MAX_COMPANION_PACKS,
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
private fun StatusContent(
    state: ExtractionUiState,
    actions: ExtractionActions,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        when {
            state.jobStatusUnavailable -> UnavailableStatus(actions = actions)
            state.activeJobId != null && state.isJobActive -> ActiveStatus(
                state = state,
                actions = actions,
            )

            state.jobState is JobState.Succeeded -> SucceededStatus(
                state = state,
                actions = actions,
            )

            state.jobState is JobState.Failed -> FailedStatus(
                jobState = state.jobState,
                actions = actions,
            )

            state.jobState == JobState.Cancelled -> CancelledStatus(actions = actions)
            state.latestSummary != null -> SavedResultStatus(
                summary = state.latestSummary,
                actions = actions,
            )

            else -> UnavailableStatus(actions = actions)
        }
    }
}

@Composable
private fun ActiveStatus(
    state: ExtractionUiState,
    actions: ExtractionActions,
) {
    val running = state.jobState as? JobState.Running
    if (running == null) {
        Text(
            text = stringResource(R.string.extraction_status_queued),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(ExtractionTestTags.STATUS_QUEUED)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
    } else {
        Text(
            text = stringResource(stageLabelRes(running.progress.stage)),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(ExtractionTestTags.STATUS_RUNNING)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
        Text(
            text = stringResource(R.string.extraction_status_running),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    val progressLabel = stringResource(R.string.extraction_status_running)
    LinearProgressIndicator(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ExtractionTestTags.STATUS_PROGRESS)
            .semantics { contentDescription = progressLabel },
    )
    if (state.cancelFailed) {
        Text(
            text = stringResource(R.string.extraction_cancel_failed),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(ExtractionTestTags.CANCEL_ERROR)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
    OutlinedButton(
        onClick = actions.onCancelExtraction,
        enabled = !state.isCancelling,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ExtractionTestTags.CANCEL),
    ) {
        Text(
            stringResource(
                if (state.isCancelling) {
                    R.string.extraction_cancelling
                } else {
                    R.string.extraction_cancel
                },
            ),
        )
    }
}

@Composable
private fun SucceededStatus(
    state: ExtractionUiState,
    actions: ExtractionActions,
) {
    when {
        state.isLoadingResult -> {
            StudioLoadingState(
                label = stringResource(R.string.extraction_status_saving_result),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ExtractionTestTags.RESULT_LOADING),
            )
        }

        state.resultLoadFailed -> {
            StudioErrorState(
                message = stringResource(R.string.extraction_result_load_failed),
                retryLabel = stringResource(R.string.intake_error_retry),
                onRetry = actions.onRetryLoadResult,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ExtractionTestTags.RESULT_ERROR),
                retryModifier = Modifier.testTag(ExtractionTestTags.RESULT_RETRY),
            )
        }

        state.latestSummary != null -> {
            ResultSummaryCard(
                summary = state.latestSummary,
                heading = stringResource(R.string.extraction_result_heading_complete),
                modifier = Modifier.testTag(ExtractionTestTags.RESULT_SUMMARY),
            )
            Button(
                onClick = { actions.onReviewResult(state.latestSummary.documentId) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ExtractionTestTags.REVIEW_RESULT),
            ) {
                Text(stringResource(R.string.extraction_review_result))
            }
        }

        else -> {
            StudioErrorState(
                message = stringResource(R.string.extraction_result_load_failed),
                retryLabel = stringResource(R.string.intake_error_retry),
                onRetry = actions.onRetryLoadResult,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ExtractionTestTags.RESULT_ERROR),
                retryModifier = Modifier.testTag(ExtractionTestTags.RESULT_RETRY),
            )
        }
    }
    if (!state.isLoadingResult) {
        TextButton(
            onClick = actions.onChooseAnotherSource,
            modifier = Modifier.testTag(ExtractionTestTags.CHOOSE_ANOTHER),
        ) {
            Text(stringResource(R.string.extraction_result_choose_another))
        }
    }
}

@Composable
private fun SavedResultStatus(
    summary: ExtractionSummary,
    actions: ExtractionActions,
) {
    ResultSummaryCard(
        summary = summary,
        heading = stringResource(R.string.extraction_result_heading_saved),
        modifier = Modifier.testTag(ExtractionTestTags.RESULT_SUMMARY),
    )
    Button(
        onClick = { actions.onReviewResult(summary.documentId) },
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ExtractionTestTags.REVIEW_RESULT),
    ) {
        Text(stringResource(R.string.extraction_review_result))
    }
    TextButton(
        onClick = actions.onReturnToConfigure,
        modifier = Modifier.testTag(ExtractionTestTags.STATUS_BACK_TO_CONFIGURE),
    ) {
        Text(stringResource(R.string.extraction_result_change_options))
    }
    TextButton(
        onClick = actions.onChooseAnotherSource,
        modifier = Modifier.testTag(ExtractionTestTags.CHOOSE_ANOTHER),
    ) {
        Text(stringResource(R.string.extraction_result_choose_another))
    }
}

@Composable
private fun FailedStatus(
    jobState: JobState.Failed,
    actions: ExtractionActions,
) {
    Text(
        text = stringResource(R.string.extraction_status_failed_heading),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.error,
    )
    Text(
        text = stringResource(failureMessageRes(jobState)),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ExtractionTestTags.STATUS_FAILED),
    )
    if (canRetryFailure(jobState)) {
        Button(
            onClick = actions.onRetryExtraction,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(ExtractionTestTags.RETRY),
        ) {
            Text(stringResource(R.string.extraction_result_retry_extraction))
        }
    }
    TextButton(
        onClick = actions.onReturnToConfigure,
        modifier = Modifier.testTag(ExtractionTestTags.STATUS_BACK_TO_CONFIGURE),
    ) {
        Text(stringResource(R.string.extraction_result_change_options))
    }
    TextButton(
        onClick = actions.onChooseAnotherSource,
        modifier = Modifier.testTag(ExtractionTestTags.CHOOSE_ANOTHER),
    ) {
        Text(stringResource(R.string.extraction_result_choose_another))
    }
}

@Composable
private fun CancelledStatus(actions: ExtractionActions) {
    Text(
        text = stringResource(R.string.extraction_status_cancelled),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ExtractionTestTags.STATUS_CANCELLED),
    )
    Button(
        onClick = actions.onRetryExtraction,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ExtractionTestTags.RETRY),
    ) {
        Text(stringResource(R.string.extraction_result_retry_extraction))
    }
    TextButton(
        onClick = actions.onReturnToConfigure,
        modifier = Modifier.testTag(ExtractionTestTags.STATUS_BACK_TO_CONFIGURE),
    ) {
        Text(stringResource(R.string.extraction_result_change_options))
    }
    TextButton(
        onClick = actions.onChooseAnotherSource,
        modifier = Modifier.testTag(ExtractionTestTags.CHOOSE_ANOTHER),
    ) {
        Text(stringResource(R.string.extraction_result_choose_another))
    }
}

@Composable
private fun UnavailableStatus(actions: ExtractionActions) {
    Text(
        text = stringResource(R.string.extraction_status_unavailable),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ExtractionTestTags.STATUS_UNAVAILABLE),
    )
    Button(
        onClick = actions.onReturnToConfigure,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ExtractionTestTags.STATUS_BACK_TO_CONFIGURE),
    ) {
        Text(stringResource(R.string.extraction_result_change_options))
    }
    TextButton(
        onClick = actions.onChooseAnotherSource,
        modifier = Modifier.testTag(ExtractionTestTags.CHOOSE_ANOTHER),
    ) {
        Text(stringResource(R.string.extraction_result_choose_another))
    }
}

@Composable
private fun ResultSummaryCard(
    summary: ExtractionSummary,
    heading: String,
    modifier: Modifier = Modifier,
) {
    StudioListCard(
        title = heading,
        supportingText = summary.displayName,
        modifier = modifier.fillMaxWidth(),
        content = {
            Text(
                text = stringResource(
                    R.string.extraction_result_method,
                    methodLabel(summary.extractionMethod),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (summary.pageCount > 0) {
                Text(
                    text = stringResource(R.string.extraction_result_pages, summary.pageCount),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Text(
                text = stringResource(R.string.extraction_result_elements, summary.elementCount),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (summary.noticeCount > 0) {
                Text(
                    text = stringResource(R.string.extraction_result_notices, summary.noticeCount),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (summary.unsupportedFeatureCount > 0) {
                Text(
                    text = stringResource(
                        R.string.extraction_result_unsupported,
                        summary.unsupportedFeatureCount,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Text(
                text = stringResource(R.string.extraction_result_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
}

@Composable
private fun methodLabel(method: String): String = stringResource(
    when (method) {
        ExtractionMethod.NATIVE_TEXT.name -> R.string.extraction_method_native_text
        ExtractionMethod.NATIVE_STRUCTURE.name -> R.string.extraction_method_native_structure
        ExtractionMethod.OCR.name -> R.string.extraction_method_ocr
        else -> R.string.extraction_method_unknown
    },
)

@Composable
private fun resultCountsText(summary: ExtractionSummary): String =
    if (summary.pageCount > 0) {
        stringResource(
            R.string.extraction_result_counts,
            summary.pageCount,
            summary.elementCount,
        )
    } else {
        stringResource(R.string.extraction_result_elements, summary.elementCount)
    }

@Composable
private fun sourceSummaryText(source: SourceRegistration): String {
    val formatLabel = if (source.format == SourceFormat.UNKNOWN) {
        stringResource(R.string.intake_format_unknown)
    } else {
        source.format.extension.uppercase()
    }
    val capabilityLabel = when (extractionCapabilitiesFor(source.format).capability) {
        ExtractionCapability.NATIVE_TEXT -> stringResource(R.string.extraction_capability_native)
        ExtractionCapability.OCR -> stringResource(R.string.extraction_source_requires_ocr)
        ExtractionCapability.UNSUPPORTED -> stringResource(R.string.extraction_source_unsupported)
    }
    return stringResource(R.string.extraction_source_summary, formatLabel, capabilityLabel)
}

@StringRes
private fun stageLabelRes(stage: String?): Int = when (stage) {
    ExtractionStages.VALIDATING_SOURCE -> R.string.extraction_status_stage_validating_source
    ExtractionStages.EXTRACTING -> R.string.extraction_status_stage_extracting
    ExtractionStages.NORMALIZING -> R.string.extraction_status_stage_normalizing
    ExtractionStages.VALIDATING_OUTPUT -> R.string.extraction_status_stage_validating_output
    ExtractionStages.SAVING -> R.string.extraction_status_stage_saving
    ExtractionStages.COMPLETED -> R.string.extraction_status_stage_completed
    else -> R.string.extraction_status_stage_unknown
}

@StringRes
private fun configurationErrorRes(error: ExtractionConfigError): Int = when (error) {
    ExtractionConfigError.OCR_PACK_REQUIRED -> R.string.extraction_config_error_primary_required
    ExtractionConfigError.OCR_PACK_NOT_INSTALLED ->
        R.string.extraction_config_error_pack_not_installed

    ExtractionConfigError.INVALID_CONFIGURATION -> R.string.extraction_config_error_invalid
}

@StringRes
private fun failureMessageRes(jobState: JobState.Failed): Int {
    val message = jobState.message
    if (message == ExtractionJobMessages.INVALID_INPUT) {
        return R.string.extraction_error_invalid_input
    }
    extractionFailureReasonFromMessage(message)?.let { return failureReasonRes(it) }
    extractionUnsupportedReasonFromMessage(message)?.let { return unsupportedReasonRes(it) }
    return when (jobState.reason) {
        JobFailureReason.Timeout -> R.string.extraction_status_failed_timeout
        JobFailureReason.RetryExhausted -> R.string.extraction_status_failed_retry_exhausted
        JobFailureReason.NoHandler -> R.string.extraction_error_no_handler
        else -> R.string.extraction_status_failed_generic
    }
}

private fun canRetryFailure(jobState: JobState.Failed): Boolean {
    val message = jobState.message
    if (message == ExtractionJobMessages.INVALID_INPUT) return false
    if (extractionUnsupportedReasonFromMessage(message) != null) return false
    val failure = extractionFailureReasonFromMessage(message) ?: return true
    return when (failure) {
        ExtractionFailureReason.SOURCE_NOT_FOUND,
        ExtractionFailureReason.SOURCE_UNREADABLE,
        ExtractionFailureReason.SOURCE_TOO_LARGE,
        ExtractionFailureReason.CORRUPT_OR_UNSAFE_SOURCE,
        ExtractionFailureReason.PASSWORD_REQUIRED,
        ExtractionFailureReason.INVALID_OUTPUT,
        ExtractionFailureReason.OUTPUT_TOO_LARGE,
        -> false

        ExtractionFailureReason.IO_ERROR,
        ExtractionFailureReason.UNKNOWN,
        -> true
    }
}

@StringRes
private fun failureReasonRes(reason: ExtractionFailureReason): Int = when (reason) {
    ExtractionFailureReason.SOURCE_NOT_FOUND -> R.string.extraction_error_source_not_found
    ExtractionFailureReason.SOURCE_UNREADABLE -> R.string.extraction_error_source_unreadable
    ExtractionFailureReason.SOURCE_TOO_LARGE -> R.string.extraction_error_source_too_large
    ExtractionFailureReason.CORRUPT_OR_UNSAFE_SOURCE ->
        R.string.extraction_error_corrupt_or_unsafe

    ExtractionFailureReason.PASSWORD_REQUIRED -> R.string.extraction_error_password_required
    ExtractionFailureReason.INVALID_OUTPUT -> R.string.extraction_error_invalid_output
    ExtractionFailureReason.OUTPUT_TOO_LARGE -> R.string.extraction_error_output_too_large
    ExtractionFailureReason.IO_ERROR -> R.string.extraction_error_io
    ExtractionFailureReason.UNKNOWN -> R.string.extraction_error_unknown
}

@StringRes
private fun unsupportedReasonRes(reason: ExtractionUnsupportedReason): Int = when (reason) {
    ExtractionUnsupportedReason.FORMAT_NOT_SUPPORTED ->
        R.string.extraction_error_format_not_supported

    ExtractionUnsupportedReason.PDF_TEXT_UNAVAILABLE ->
        R.string.extraction_error_pdf_text_unavailable

    ExtractionUnsupportedReason.OCR_PACK_REQUIRED -> R.string.extraction_error_ocr_pack_required
    ExtractionUnsupportedReason.OCR_PACK_NOT_INSTALLED ->
        R.string.extraction_error_ocr_pack_not_installed

    ExtractionUnsupportedReason.OCR_PACK_CORRUPTED ->
        R.string.extraction_error_ocr_pack_corrupted

    ExtractionUnsupportedReason.OCR_ENGINE_UNAVAILABLE ->
        R.string.extraction_error_ocr_engine_unavailable

    ExtractionUnsupportedReason.OCR_LANGUAGE_NOT_SUPPORTED ->
        R.string.extraction_error_ocr_language_not_supported
}
