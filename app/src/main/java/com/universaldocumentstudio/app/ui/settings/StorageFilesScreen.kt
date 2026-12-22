package com.universaldocumentstudio.app.ui.settings

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.domain.storage.ExportDestinationState
import com.universaldocumentstudio.app.domain.storage.StorageCategory
import com.universaldocumentstudio.app.domain.storage.StorageUsageItem
import com.universaldocumentstudio.app.ui.components.StudioErrorState
import com.universaldocumentstudio.app.ui.components.StudioListCard
import com.universaldocumentstudio.app.ui.components.StudioLoadingState
import com.universaldocumentstudio.app.ui.components.StudioSectionHeader
import com.universaldocumentstudio.app.ui.theme.StudioSpacing

object StorageFilesTestTags {
    const val SCREEN = "storage-files-screen"
    const val USAGE_LOADING = "storage-files-usage-loading"
    const val USAGE_TOTAL = "storage-files-usage-total"
    const val USAGE_ERROR = "storage-files-usage-error"
    const val USAGE_RETRY = "storage-files-usage-retry"
    const val DESTINATION_LOADING = "storage-files-destination-loading"
    const val DESTINATION_UPDATING = "storage-files-destination-updating"
    const val EXPORT_FOLDER = "storage-files-export-folder"
    const val CHOOSE_EXPORT_FOLDER = "storage-files-choose-export-folder"
    const val REMOVE_EXPORT_FOLDER = "storage-files-remove-export-folder"
    const val EXPORT_ERROR = "storage-files-export-error"
    const val EXPORT_ERROR_DISMISS = "storage-files-export-error-dismiss"

    fun usageCategory(category: StorageCategory): String =
        "storage-files-usage-${category.name}"
}

data class StorageFilesActions(
    val onRefreshUsage: () -> Unit = {},
    val onChooseExportFolder: () -> Unit = {},
    val onRemoveExportFolder: () -> Unit = {},
    val onDismissMessage: () -> Unit = {},
)

@Composable
fun StorageFilesRoute(
    modifier: Modifier = Modifier,
    viewModel: StorageFilesViewModel = viewModel(
        factory = StorageFilesViewModel.factory(LocalContext.current.applicationContext),
    ),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        viewModel.refreshUsage()
        viewModel.refreshDestination()
    }
    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        viewModel.onFolderSelected(uri?.toString())
    }
    StorageFilesScreen(
        state = state,
        actions = StorageFilesActions(
            onRefreshUsage = viewModel::refreshUsage,
            onChooseExportFolder = { folderPicker.launch(null) },
            onRemoveExportFolder = viewModel::removeExportFolder,
            onDismissMessage = viewModel::dismissMessage,
        ),
        modifier = modifier,
    )
}

@Composable
fun StorageFilesScreen(
    state: StorageFilesUiState,
    actions: StorageFilesActions,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = StudioSpacing.content, vertical = StudioSpacing.large)
            .testTag(StorageFilesTestTags.SCREEN),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraLarge),
    ) {
        Text(
            text = stringResource(R.string.storage_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        UsageSection(state = state, actions = actions)
        ExportDestinationSection(state = state, actions = actions)
        StudioListCard(
            title = stringResource(R.string.storage_limits_title),
            supportingText = stringResource(R.string.storage_limits_body),
        )
    }
}

@Composable
private fun UsageSection(
    state: StorageFilesUiState,
    actions: StorageFilesActions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium)) {
        StudioSectionHeader(title = stringResource(R.string.storage_usage_heading))
        when {
            state.isLoadingUsage -> StudioLoadingState(
                label = stringResource(R.string.storage_usage_loading),
                modifier = Modifier.testTag(StorageFilesTestTags.USAGE_LOADING),
            )

            state.usageFailed -> StudioErrorState(
                message = stringResource(R.string.storage_usage_error),
                messageModifier = Modifier.testTag(StorageFilesTestTags.USAGE_ERROR),
                retryLabel = stringResource(R.string.storage_usage_retry),
                onRetry = actions.onRefreshUsage,
                retryModifier = Modifier.testTag(StorageFilesTestTags.USAGE_RETRY),
            )

            state.usage != null -> UsageSummaryContent(state = state)
        }
    }
}

@Composable
private fun UsageSummaryContent(state: StorageFilesUiState) {
    val summary = state.usage ?: return
    StudioListCard(
        title = stringResource(R.string.storage_usage_total_label),
        modifier = Modifier.testTag(StorageFilesTestTags.USAGE_TOTAL),
    ) {
        Text(
            text = rememberFormattedSize(summary.totalBytes),
            style = MaterialTheme.typography.headlineSmall,
        )
    }
    val items = state.visibleUsageItems
    if (items.isEmpty()) {
        Text(
            text = stringResource(R.string.storage_usage_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        Column {
            items.forEachIndexed { index, item ->
                UsageRow(item = item)
                if (index < items.lastIndex) {
                    HorizontalDivider()
                }
            }
        }
    }
    Text(
        text = stringResource(R.string.storage_usage_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun UsageRow(item: StorageUsageItem) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag(StorageFilesTestTags.usageCategory(item.category)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        Text(
            text = stringResource(item.category.labelRes()),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = rememberFormattedSize(item.bytes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ExportDestinationSection(
    state: StorageFilesUiState,
    actions: StorageFilesActions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium)) {
        StudioSectionHeader(title = stringResource(R.string.storage_export_heading))
        when {
            state.isLoadingDestination -> StudioLoadingState(
                label = stringResource(R.string.storage_export_updating),
                modifier = Modifier.testTag(StorageFilesTestTags.DESTINATION_LOADING),
            )

            else -> ExportDestinationContent(
                destination = state.exportDestination,
                actions = actions,
                enabled = state.canChangeDestination,
            )
        }
        if (state.isUpdatingDestination) {
            StudioLoadingState(
                label = stringResource(R.string.storage_export_updating),
                modifier = Modifier.testTag(StorageFilesTestTags.DESTINATION_UPDATING),
            )
        }
        val message = state.message
        if (message != null) {
            DestinationMessageCard(
                message = message,
                onDismiss = actions.onDismissMessage,
            )
        }
    }
}

@Composable
private fun ExportDestinationContent(
    destination: ExportDestinationState,
    actions: StorageFilesActions,
    enabled: Boolean,
) {
    when (destination) {
        ExportDestinationState.NotSet -> {
            Text(
                text = stringResource(R.string.storage_export_not_set),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = actions.onChooseExportFolder,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(StorageFilesTestTags.CHOOSE_EXPORT_FOLDER),
            ) {
                Text(stringResource(R.string.storage_export_choose_action))
            }
        }

        is ExportDestinationState.Available -> {
            StudioListCard(
                title = destination.folderName
                    ?: stringResource(R.string.storage_export_selected_folder),
                supportingText = stringResource(R.string.storage_export_available_supporting),
                modifier = Modifier.testTag(StorageFilesTestTags.EXPORT_FOLDER),
            )
            Button(
                onClick = actions.onChooseExportFolder,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(StorageFilesTestTags.CHOOSE_EXPORT_FOLDER),
            ) {
                Text(stringResource(R.string.storage_export_change_action))
            }
            TextButton(
                onClick = actions.onRemoveExportFolder,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(StorageFilesTestTags.REMOVE_EXPORT_FOLDER),
            ) {
                Text(stringResource(R.string.storage_export_remove_action))
            }
        }

        is ExportDestinationState.PermissionRevoked -> {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(StorageFilesTestTags.EXPORT_FOLDER),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ) {
                Column(
                    modifier = Modifier.padding(StudioSpacing.large),
                    verticalArrangement = Arrangement.spacedBy(StudioSpacing.small),
                ) {
                    Text(
                        text = destination.folderName
                            ?: stringResource(R.string.storage_export_selected_folder),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = stringResource(R.string.storage_export_revoked_supporting),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Button(
                onClick = actions.onChooseExportFolder,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(StorageFilesTestTags.CHOOSE_EXPORT_FOLDER),
            ) {
                Text(stringResource(R.string.storage_export_choose_again_action))
            }
            TextButton(
                onClick = actions.onRemoveExportFolder,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(StorageFilesTestTags.REMOVE_EXPORT_FOLDER),
            ) {
                Text(stringResource(R.string.storage_export_remove_action))
            }
        }
    }
}

@Composable
private fun DestinationMessageCard(
    message: StorageFilesMessage,
    onDismiss: () -> Unit,
) {
    val messageText = when (message) {
        StorageFilesMessage.EXPORT_FOLDER_PERMISSION_DENIED ->
            stringResource(R.string.storage_export_error_permission)

        StorageFilesMessage.EXPORT_FOLDER_STORAGE_ERROR ->
            stringResource(R.string.storage_export_error_storage)
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(StorageFilesTestTags.EXPORT_ERROR)
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Row(
            modifier = Modifier.padding(
                start = StudioSpacing.large,
                top = StudioSpacing.small,
                bottom = StudioSpacing.small,
                end = StudioSpacing.small,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
        ) {
            Text(
                text = messageText,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag(StorageFilesTestTags.EXPORT_ERROR_DISMISS),
            ) {
                Text(stringResource(R.string.storage_dismiss))
            }
        }
    }
}

@Composable
private fun rememberFormattedSize(bytes: Long): String {
    val context = LocalContext.current
    return remember(context, bytes) {
        Formatter.formatFileSize(context, bytes)
    }
}

private fun StorageCategory.labelRes(): Int = when (this) {
    StorageCategory.SOURCES -> R.string.storage_category_sources
    StorageCategory.EXTRACTED_CONTENT -> R.string.storage_category_extracted
    StorageCategory.REVIEW_SESSIONS -> R.string.storage_category_review
    StorageCategory.OCR_PACKS -> R.string.storage_category_ocr
    StorageCategory.AI_DATA -> R.string.storage_category_ai
    StorageCategory.PROJECT_DATABASE -> R.string.storage_category_database
    StorageCategory.APP_SETTINGS -> R.string.storage_category_settings
    StorageCategory.OTHER_APP_FILES -> R.string.storage_category_other
    StorageCategory.REGENERABLE_CACHE -> R.string.storage_category_cache
}
