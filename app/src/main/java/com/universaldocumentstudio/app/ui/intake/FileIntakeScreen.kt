package com.universaldocumentstudio.app.ui.intake

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.domain.intake.IntakePolicy
import com.universaldocumentstudio.app.domain.intake.IntakeRejection
import com.universaldocumentstudio.app.domain.intake.SourceFormat
import com.universaldocumentstudio.app.domain.intake.SourceRegistration
import com.universaldocumentstudio.app.ui.components.StudioEmptyState
import com.universaldocumentstudio.app.ui.components.StudioErrorState
import com.universaldocumentstudio.app.ui.components.StudioListCard
import com.universaldocumentstudio.app.ui.components.StudioLoadingState
import com.universaldocumentstudio.app.ui.components.StudioSectionHeader
import com.universaldocumentstudio.app.ui.documents.SampleEditorsSection
import com.universaldocumentstudio.app.ui.theme.StudioSpacing
import java.text.DateFormat
import java.util.Date

object FileIntakeTestTags {
    const val CHOOSE_FILE = "intake-choose-file"
    const val EXTRACT = "intake-extract"
    const val REFRESH = "intake-refresh"
    const val PROGRESS = "intake-progress"
    const val LIBRARY_PROGRESS = "intake-library-progress"
    const val OUTCOME = "intake-outcome"
    const val EMPTY = "intake-empty"
    const val DETAILS_SHEET = "intake-details-sheet"
    const val DETAILS_NOTE = "intake-details-note"
    const val LIST = "intake-list"
    const val SEARCH = "intake-search"
    const val SEARCH_CLEAR = "intake-search-clear"
    const val SORT = "intake-sort"
    const val RESULT_COUNT = "intake-result-count"
    const val FILTER_EMPTY = "intake-filter-empty"
    const val CLEAR_FILTERS = "intake-clear-filters"
    const val LOAD_ERROR = "intake-load-error"
    const val LOAD_ERROR_RETRY = "intake-load-error-retry"

    fun source(id: String): String = "intake-source-$id"

    fun filter(filter: DocumentFormatFilter): String =
        "intake-filter-${filter.name.lowercase()}"

    fun sortOption(sort: DocumentSort): String =
        "intake-sort-${sort.name.lowercase()}"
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
    onOpenSampleWorkspace: () -> Unit = {},
    onOpenExtraction: () -> Unit = {},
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
        onOpenSampleWorkspace = onOpenSampleWorkspace,
        onOpenExtraction = onOpenExtraction,
        onQueryChange = viewModel::onQueryChange,
        onSortChange = viewModel::onSortChange,
        onFormatFilterChange = viewModel::onFormatFilterChange,
        onClearFilters = viewModel::onClearFilters,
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
    onOpenSampleWorkspace: () -> Unit = {},
    onOpenExtraction: () -> Unit = {},
    onQueryChange: (String) -> Unit = {},
    onSortChange: (DocumentSort) -> Unit = {},
    onFormatFilterChange: (DocumentFormatFilter) -> Unit = {},
    onClearFilters: () -> Unit = {},
) {
    val context = LocalContext.current
    var detailsSourceId by remember { mutableStateOf<String?>(null) }
    val detailsSource = detailsSourceId?.let { id ->
        state.registrations.firstOrNull { it.id == id }
    }
    LaunchedEffect(detailsSourceId, state.registrations, state.isRefreshing) {
        if (detailsSourceId != null && detailsSource == null && !state.isRefreshing) {
            detailsSourceId = null
        }
    }
    val listState = rememberLazyListState()
    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag(FileIntakeTestTags.LIST),
            contentPadding = PaddingValues(
                horizontal = StudioSpacing.content,
                vertical = StudioSpacing.large,
            ),
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
        ) {
            item(key = "header") {
                LibraryHeader(
                    isRefreshing = state.isRefreshing,
                    importEnabled = !state.isImporting && !state.isRefreshing,
                    onRefresh = onRefresh,
                    onOpenExtraction = onOpenExtraction.takeIf { state.registrations.isNotEmpty() },
                )
            }
            item(key = "import") {
                ImportAction(
                    isImporting = state.isImporting,
                    enabled = !state.isImporting && !state.isRefreshing,
                    onChooseFile = onChooseFile,
                )
            }
            state.outcome?.let { outcome ->
                item(key = "outcome") {
                    IntakeOutcomeCard(
                        outcome = outcome,
                        modifier = Modifier.testTag(FileIntakeTestTags.OUTCOME),
                    )
                }
            }
            if (state.registrations.isNotEmpty()) {
                item(key = "search") {
                    LibrarySearchField(
                        query = state.query,
                        onQueryChange = onQueryChange,
                    )
                }
                item(key = "controls") {
                    LibraryControls(
                        state = state,
                        onSortChange = onSortChange,
                    )
                }
                item(key = "filters") {
                    FormatFilterRow(
                        selected = state.formatFilter,
                        onFormatFilterChange = onFormatFilterChange,
                    )
                }
            }
            if (state.isRefreshing && state.registrations.isEmpty()) {
                item(key = "loading") {
                    StudioLoadingState(
                        label = stringResource(R.string.intake_loading),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(FileIntakeTestTags.LIBRARY_PROGRESS),
                    )
                }
            }
            if (state.showLoadError) {
                item(key = "error") {
                    StudioErrorState(
                        message = stringResource(R.string.intake_load_error),
                        retryLabel = stringResource(R.string.intake_error_retry),
                        onRetry = onRefresh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(FileIntakeTestTags.LOAD_ERROR),
                        retryModifier = Modifier.testTag(FileIntakeTestTags.LOAD_ERROR_RETRY),
                    )
                }
            }
            if (state.isRefreshing && state.registrations.isNotEmpty()) {
                item(key = "refresh-progress") {
                    val refreshingLabel = stringResource(R.string.intake_refreshing)
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(FileIntakeTestTags.LIBRARY_PROGRESS)
                            .semantics { contentDescription = refreshingLabel },
                    )
                }
            }
            if (state.registrations.isEmpty() && !state.isRefreshing && !state.showLoadError) {
                item(key = "empty") {
                    StudioEmptyState(
                        message = stringResource(R.string.intake_library_empty),
                        supportingText = stringResource(R.string.intake_library_empty_body),
                        messageStyle = MaterialTheme.typography.bodyMedium,
                        messageColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(FileIntakeTestTags.EMPTY),
                    )
                }
            }
            if (state.registrations.isNotEmpty()) {
                val visibleDocuments = state.visibleDocuments
                if (visibleDocuments.isEmpty()) {
                    item(key = "filtered-empty") {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(StudioSpacing.small),
                        ) {
                            StudioEmptyState(
                                message = stringResource(R.string.intake_filter_empty_title),
                                supportingText = stringResource(R.string.intake_filter_empty_body),
                                messageStyle = MaterialTheme.typography.bodyMedium,
                                messageColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag(FileIntakeTestTags.FILTER_EMPTY),
                            )
                            TextButton(
                                onClick = onClearFilters,
                                modifier = Modifier.testTag(FileIntakeTestTags.CLEAR_FILTERS),
                            ) {
                                Text(stringResource(R.string.intake_clear_filters))
                            }
                        }
                    }
                } else {
                    items(items = visibleDocuments, key = { it.id }) { source ->
                        SourceCard(
                            source = source,
                            onClick = { detailsSourceId = source.id },
                            modifier = Modifier.testTag(FileIntakeTestTags.source(source.id)),
                        )
                    }
                }
            }
            item(key = "samples-divider") { HorizontalDivider() }
            item(key = "samples") {
                SampleEditorsSection(onOpenSampleWorkspace = onOpenSampleWorkspace)
            }
        }
    }
    detailsSource?.let { source ->
        ModalBottomSheet(
            onDismissRequest = { detailsSourceId = null },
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
private fun LibraryHeader(
    isRefreshing: Boolean,
    importEnabled: Boolean,
    onRefresh: () -> Unit,
    onOpenExtraction: (() -> Unit)?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
        StudioSectionHeader(
            title = stringResource(R.string.intake_library_headline),
            action = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
                ) {
                    if (onOpenExtraction != null) {
                        TextButton(
                            onClick = onOpenExtraction,
                            enabled = importEnabled,
                            modifier = Modifier.testTag(FileIntakeTestTags.EXTRACT),
                        ) {
                            Text(stringResource(R.string.intake_extract_action))
                        }
                    }
                    TextButton(
                        onClick = onRefresh,
                        enabled = importEnabled && !isRefreshing,
                        modifier = Modifier.testTag(FileIntakeTestTags.REFRESH),
                    ) {
                        Text(
                            stringResource(
                                if (isRefreshing) {
                                    R.string.intake_refreshing
                                } else {
                                    R.string.intake_refresh
                                },
                            ),
                        )
                    }
                }
            },
        )
        Text(
            text = stringResource(R.string.intake_library_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ImportAction(
    isImporting: Boolean,
    enabled: Boolean,
    onChooseFile: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
        Button(
            onClick = onChooseFile,
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(FileIntakeTestTags.CHOOSE_FILE),
        ) {
            Text(stringResource(R.string.intake_choose_file))
        }
        if (isImporting) {
            StudioLoadingState(
                label = stringResource(R.string.intake_importing),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(FileIntakeTestTags.PROGRESS),
            )
        }
        Text(
            text = stringResource(
                R.string.intake_limit_note,
                Formatter.formatFileSize(LocalContext.current, IntakePolicy.DEFAULT_MAX_BYTES),
            ),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LibrarySearchField(
    query: String,
    onQueryChange: (String) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val clearAction: (@Composable () -> Unit)? = if (query.isNotEmpty()) {
        {
            IconButton(
                onClick = { onQueryChange("") },
                modifier = Modifier.testTag(FileIntakeTestTags.SEARCH_CLEAR),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.intake_search_clear),
                )
            }
        }
    } else {
        null
    }
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(FileIntakeTestTags.SEARCH),
        singleLine = true,
        label = { Text(stringResource(R.string.intake_search_label)) },
        leadingIcon = {
            Icon(
                painter = painterResource(R.drawable.ic_search),
                contentDescription = null,
            )
        },
        trailingIcon = clearAction,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
    )
}

@Composable
private fun LibraryControls(
    state: FileIntakeUiState,
    onSortChange: (DocumentSort) -> Unit,
) {
    val totalCount = state.registrations.size
    val visibleCount = state.visibleDocuments.size
    val resultCount = if (state.hasActiveFilters) {
        pluralStringResource(
            R.plurals.intake_result_count_filtered,
            totalCount,
            visibleCount,
            totalCount,
        )
    } else {
        pluralStringResource(
            R.plurals.intake_result_count,
            visibleCount,
            visibleCount,
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
    ) {
        Text(
            text = resultCount,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .weight(1f)
                .testTag(FileIntakeTestTags.RESULT_COUNT),
        )
        SortControl(sort = state.sort, onSortChange = onSortChange)
    }
}

@Composable
private fun SortControl(
    sort: DocumentSort,
    onSortChange: (DocumentSort) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(
            onClick = { expanded = true },
            modifier = Modifier.testTag(FileIntakeTestTags.SORT),
        ) {
            Text(stringResource(R.string.intake_sort_button, stringResource(sort.labelRes())))
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DocumentSort.entries.forEach { option ->
                val selectedModifier = if (option == sort) {
                    Modifier.semantics { selected = true }
                } else {
                    Modifier
                }
                DropdownMenuItem(
                    text = { Text(stringResource(option.labelRes())) },
                    onClick = {
                        expanded = false
                        onSortChange(option)
                    },
                    trailingIcon = if (option == sort) {
                        {
                            Icon(
                                painter = painterResource(R.drawable.ic_check),
                                contentDescription = null,
                            )
                        }
                    } else {
                        null
                    },
                    modifier = Modifier
                        .testTag(FileIntakeTestTags.sortOption(option))
                        .then(selectedModifier),
                )
            }
        }
    }
}

@Composable
private fun FormatFilterRow(
    selected: DocumentFormatFilter,
    onFormatFilterChange: (DocumentFormatFilter) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
    ) {
        DocumentFormatFilter.entries.forEach { option ->
            FilterChip(
                selected = option == selected,
                onClick = { onFormatFilterChange(option) },
                label = { Text(stringResource(option.labelRes())) },
                modifier = Modifier.testTag(FileIntakeTestTags.filter(option)),
            )
        }
    }
}

@Composable
internal fun SourceDetailsContent(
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
            .verticalScroll(rememberScrollState())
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
            value = formatLabel(source.format),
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
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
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
    val context = LocalContext.current
    val size = Formatter.formatFileSize(context, source.sizeBytes)
    val importedAt = remember(source.importedAtEpochMillis) {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(source.importedAtEpochMillis))
    }
    val meta = stringResource(R.string.intake_document_row_meta, size, importedAt)
    val openDescription = stringResource(
        R.string.intake_open_details_description,
        source.displayName,
    )
    StudioListCard(
        title = source.displayName,
        supportingText = meta,
        onClick = onClick,
        modifier = modifier.semantics { contentDescription = openDescription },
        leadingContent = { FormatBadge(format = source.format) },
    )
}

@Composable
private fun FormatBadge(format: SourceFormat) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.sizeIn(
            minWidth = StudioSpacing.extraLarge * 2,
            minHeight = StudioSpacing.extraLarge * 2,
        ),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(
                horizontal = StudioSpacing.small,
                vertical = StudioSpacing.extraSmall,
            ),
        ) {
            Text(
                text = formatLabel(format),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun formatLabel(format: SourceFormat): String =
    if (format == SourceFormat.UNKNOWN) {
        stringResource(R.string.intake_format_unknown)
    } else {
        format.extension.uppercase()
    }

@Composable
private fun sourceMetaText(source: SourceRegistration): String {
    val context = LocalContext.current
    return stringResource(
        R.string.intake_document_format_size,
        formatLabel(source.format),
        Formatter.formatFileSize(context, source.sizeBytes),
    )
}

@StringRes
private fun sortLabelRes(sort: DocumentSort): Int = when (sort) {
    DocumentSort.NEWEST -> R.string.intake_sort_newest
    DocumentSort.NAME -> R.string.intake_sort_name
    DocumentSort.SIZE -> R.string.intake_sort_size
}

@StringRes
private fun DocumentSort.labelRes(): Int = sortLabelRes(this)

@StringRes
private fun DocumentFormatFilter.labelRes(): Int = when (this) {
    DocumentFormatFilter.ALL -> R.string.intake_filter_all
    DocumentFormatFilter.PDF -> R.string.intake_filter_pdf
    DocumentFormatFilter.DOCX -> R.string.intake_filter_docx
    DocumentFormatFilter.PPTX -> R.string.intake_filter_pptx
    DocumentFormatFilter.IMAGE -> R.string.intake_filter_image
    DocumentFormatFilter.TEXT -> R.string.intake_filter_text
}

@StringRes
private fun rejectionMessage(reason: IntakeRejection): Int = when (reason) {
    IntakeRejection.INVALID_NAME -> R.string.intake_rejected_invalid_name
    IntakeRejection.EMPTY_FILE -> R.string.intake_rejected_empty_file
    IntakeRejection.TOO_LARGE -> R.string.intake_rejected_too_large
    IntakeRejection.UNSUPPORTED_FORMAT -> R.string.intake_rejected_unsupported_format
    IntakeRejection.SIGNATURE_MISMATCH -> R.string.intake_rejected_signature_mismatch
}
