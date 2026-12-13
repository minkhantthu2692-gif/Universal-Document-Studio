package com.universaldocumentstudio.app.ui.intake

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.domain.intake.IntakePolicy
import com.universaldocumentstudio.app.domain.intake.IntakeRejection
import com.universaldocumentstudio.app.domain.intake.SourceRegistration
import com.universaldocumentstudio.app.ui.theme.StudioSpacing
import java.text.DateFormat
import java.util.Date

object FileIntakeTestTags {
    const val CHOOSE_FILE = "intake-choose-file"
    const val REFRESH = "intake-refresh"
    const val PROGRESS = "intake-progress"
    const val LIBRARY_PROGRESS = "intake-library-progress"
    const val OUTCOME = "intake-outcome"
    const val EMPTY = "intake-empty"
    const val DETAILS_SHEET = "intake-details-sheet"
    const val DETAILS_NOTE = "intake-details-note"

    fun source(id: String): String = "intake-source-$id"
}

private val IntakeMimeTypes = arrayOf(
    "application/pdf",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "image/*",
    "text/plain",
)

@Composable
fun FileIntakeRoute(
    modifier: Modifier = Modifier,
    viewModel: FileIntakeViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        viewModel.onFileSelected(uri)
    }
    FileIntakeScreen(
        state = state,
        onChooseFile = { picker.launch(IntakeMimeTypes) },
        onRefresh = viewModel::refresh,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileIntakeScreen(
    state: FileIntakeUiState,
    onChooseFile: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var detailsSource by remember { mutableStateOf<SourceRegistration?>(null) }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.intake_title)) })
        },
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .padding(contentPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = StudioSpacing.content, vertical = StudioSpacing.large),
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.large),
        ) {
            Text(
                text = stringResource(R.string.intake_headline),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(R.string.intake_description),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(
                    R.string.intake_limit_note,
                    Formatter.formatFileSize(context, IntakePolicy.DEFAULT_MAX_BYTES),
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onChooseFile,
                enabled = !state.isImporting && !state.isRefreshing,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(FileIntakeTestTags.CHOOSE_FILE),
            ) {
                Text(stringResource(R.string.intake_choose_file))
            }
            if (state.isImporting) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(FileIntakeTestTags.PROGRESS),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(StudioSpacing.extraLarge))
                    Text(
                        text = stringResource(R.string.intake_importing),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            state.outcome?.let { outcome ->
                IntakeOutcomeCard(
                    outcome = outcome,
                    modifier = Modifier.testTag(FileIntakeTestTags.OUTCOME),
                )
            }
            HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.intake_library_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() },
                )
                TextButton(
                    onClick = onRefresh,
                    enabled = !state.isImporting && !state.isRefreshing,
                    modifier = Modifier.testTag(FileIntakeTestTags.REFRESH),
                ) {
                    Text(
                        stringResource(
                            if (state.isRefreshing) R.string.intake_refreshing else R.string.intake_refresh,
                        ),
                    )
                }
            }
            if (state.isRefreshing) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(FileIntakeTestTags.LIBRARY_PROGRESS),
                )
            }
            if (state.showLoadError) {
                Text(
                    text = stringResource(R.string.intake_load_error),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (state.registrations.isEmpty()) {
                if (!state.isRefreshing) {
                    Text(
                        text = stringResource(R.string.intake_library_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag(FileIntakeTestTags.EMPTY),
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium)) {
                    state.registrations.forEach { source ->
                        SourceCard(
                            source = source,
                            onClick = { detailsSource = source },
                            modifier = Modifier.testTag(FileIntakeTestTags.source(source.id)),
                        )
                    }
                }
            }
        }
    }
    detailsSource?.let { source ->
        ModalBottomSheet(
            onDismissRequest = { detailsSource = null },
            sheetState = rememberBottomSheetState(
                SheetValue.Hidden,
                setOf(SheetValue.Hidden, SheetValue.Expanded),
            ),
            modifier = Modifier.testTag(FileIntakeTestTags.DETAILS_SHEET),
        ) {
            SourceDetailsContent(source = source)
        }
    }
}

@Composable
private fun SourceDetailsContent(
    source: SourceRegistration,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val importedAt = remember(source.importedAtEpochMillis) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            .format(Date(source.importedAtEpochMillis))
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = StudioSpacing.content,
                end = StudioSpacing.content,
                bottom = StudioSpacing.extraLarge,
            ),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        Text(
            text = stringResource(R.string.intake_details_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = source.displayName,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        DetailRow(
            label = R.string.intake_details_format,
            value = source.format.name,
        )
        DetailRow(
            label = R.string.intake_details_size,
            value = Formatter.formatFileSize(context, source.sizeBytes),
        )
        DetailRow(
            label = R.string.intake_details_mime,
            value = source.mimeType,
        )
        DetailRow(
            label = R.string.intake_details_imported,
            value = importedAt,
        )
        Text(
            text = stringResource(R.string.intake_document_sha, source.sha256),
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.intake_details_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(FileIntakeTestTags.DETAILS_NOTE),
        )
    }
}

@Composable
private fun DetailRow(
    @StringRes label: Int,
    value: String,
) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(label),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1.5f),
        )
    }
}

@Composable
private fun IntakeOutcomeCard(
    outcome: IntakeOutcome,
    modifier: Modifier = Modifier,
) {
    val registered = outcome is IntakeOutcome.Registered
    val containerColor = if (registered) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.errorContainer
    }
    val contentColor = if (registered) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
    ) {
        Column(
            modifier = Modifier.padding(StudioSpacing.large),
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.small),
        ) {
            when (outcome) {
                is IntakeOutcome.Registered -> {
                    Text(
                        text = stringResource(R.string.intake_outcome_registered_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = outcome.source.displayName,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = sourceMetaText(outcome.source),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = stringResource(R.string.intake_outcome_registered_body),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                is IntakeOutcome.Rejected -> {
                    Text(
                        text = stringResource(R.string.intake_outcome_rejected_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = stringResource(rejectionMessage(outcome.reason)),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }

                IntakeOutcome.Failed -> {
                    Text(
                        text = stringResource(R.string.intake_outcome_failed_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = stringResource(R.string.intake_outcome_failed_body),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun SourceCard(
    source: SourceRegistration,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(StudioSpacing.large),
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall),
        ) {
            Text(
                text = source.displayName,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = sourceMetaText(source),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.intake_document_sha, source.sha256.take(12)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun sourceMetaText(source: SourceRegistration): String {
    val context = LocalContext.current
    return stringResource(
        R.string.intake_document_format_size,
        source.format.name,
        Formatter.formatFileSize(context, source.sizeBytes),
    )
}

@StringRes
private fun rejectionMessage(reason: IntakeRejection): Int = when (reason) {
    IntakeRejection.INVALID_NAME -> R.string.intake_rejected_invalid_name
    IntakeRejection.EMPTY_FILE -> R.string.intake_rejected_empty_file
    IntakeRejection.TOO_LARGE -> R.string.intake_rejected_too_large
    IntakeRejection.UNSUPPORTED_FORMAT -> R.string.intake_rejected_unsupported_format
    IntakeRejection.SIGNATURE_MISMATCH -> R.string.intake_rejected_signature_mismatch
}
