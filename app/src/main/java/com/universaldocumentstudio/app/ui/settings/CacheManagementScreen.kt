package com.universaldocumentstudio.app.ui.settings

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.domain.cache.CacheCategory
import com.universaldocumentstudio.app.domain.cache.CacheCategoryUsage
import com.universaldocumentstudio.app.ui.components.StudioErrorState
import com.universaldocumentstudio.app.ui.components.StudioListCard
import com.universaldocumentstudio.app.ui.components.StudioLoadingState
import com.universaldocumentstudio.app.ui.components.StudioSectionHeader
import com.universaldocumentstudio.app.ui.theme.StudioSpacing

object CacheManagementTestTags {
    const val SCREEN = "cache-management-screen"
    const val LOADING = "cache-management-loading"
    const val USAGE_ERROR = "cache-management-usage-error"
    const val USAGE_RETRY = "cache-management-usage-retry"
    const val TOTAL = "cache-management-total"
    const val EMPTY = "cache-management-empty"
    const val SELECTED_SIZE = "cache-management-selected-size"
    const val CLEAR_SELECTED = "cache-management-clear-selected"
    const val CLEARING = "cache-management-clearing"
    const val CLEARED_NOTICE = "cache-management-cleared-notice"
    const val CLEARED_NOTICE_DISMISS = "cache-management-cleared-notice-dismiss"
    const val ERROR_MESSAGE = "cache-management-error-message"
    const val ERROR_MESSAGE_DISMISS = "cache-management-error-message-dismiss"
    const val CONFIRM_DIALOG = "cache-management-confirm-dialog"
    const val CONFIRM_CLEAR = "cache-management-confirm-clear"
    const val CANCEL_CLEAR = "cache-management-cancel-clear"

    fun category(category: CacheCategory): String =
        "cache-management-category-${category.name}"
}

data class CacheManagementActions(
    val onRefreshUsage: () -> Unit = {},
    val onToggleCategory: (CacheCategory, Boolean) -> Unit = { _, _ -> },
    val onRequestClearSelected: () -> Unit = {},
    val onDismissClearConfirmation: () -> Unit = {},
    val onConfirmClearSelected: () -> Unit = {},
    val onDismissMessage: () -> Unit = {},
    val onDismissClearedNotice: () -> Unit = {},
)

@Composable
fun CacheManagementRoute(
    modifier: Modifier = Modifier,
    viewModel: CacheManagementViewModel = viewModel(
        factory = CacheManagementViewModel.factory(LocalContext.current.applicationContext),
    ),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        viewModel.refreshUsage()
    }
    CacheManagementScreen(
        state = state,
        actions = CacheManagementActions(
            onRefreshUsage = viewModel::refreshUsage,
            onToggleCategory = viewModel::onToggleCategory,
            onRequestClearSelected = viewModel::requestClearSelected,
            onDismissClearConfirmation = viewModel::dismissClearConfirmation,
            onConfirmClearSelected = viewModel::confirmClearSelected,
            onDismissMessage = viewModel::dismissMessage,
            onDismissClearedNotice = viewModel::dismissClearedNotice,
        ),
        modifier = modifier,
    )
}

@Composable
fun CacheManagementScreen(
    state: CacheManagementUiState,
    actions: CacheManagementActions,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = StudioSpacing.content, vertical = StudioSpacing.large)
            .testTag(CacheManagementTestTags.SCREEN),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraLarge),
    ) {
        Text(
            text = stringResource(R.string.cache_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        state.clearedNotice?.let { notice ->
            ClearedNoticeCard(
                notice = notice,
                onDismiss = actions.onDismissClearedNotice,
            )
        }
        state.message?.let { message ->
            ClearMessageCard(message = message, onDismiss = actions.onDismissMessage)
        }
        when {
            state.isLoading -> StudioLoadingState(
                label = stringResource(R.string.cache_loading),
                modifier = Modifier.testTag(CacheManagementTestTags.LOADING),
            )

            state.usageFailed -> StudioErrorState(
                message = stringResource(R.string.cache_usage_error),
                messageModifier = Modifier.testTag(CacheManagementTestTags.USAGE_ERROR),
                retryLabel = stringResource(R.string.cache_retry),
                onRetry = actions.onRefreshUsage,
                retryModifier = Modifier.testTag(CacheManagementTestTags.USAGE_RETRY),
            )

            state.usage != null -> CacheContent(state = state, actions = actions)
        }
        StudioListCard(
            title = stringResource(R.string.cache_safety_title),
            supportingText = stringResource(R.string.cache_safety_body),
        )
        if (state.showClearConfirmation) {
            ClearConfirmationDialog(state = state, actions = actions)
        }
    }
}

@Composable
private fun CacheContent(
    state: CacheManagementUiState,
    actions: CacheManagementActions,
) {
    StudioListCard(
        title = stringResource(R.string.cache_total_label),
        modifier = Modifier.testTag(CacheManagementTestTags.TOTAL),
    ) {
        Text(
            text = rememberFormattedCacheSize(state.usage?.totalBytes ?: 0L),
            style = MaterialTheme.typography.headlineSmall,
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium)) {
        StudioSectionHeader(title = stringResource(R.string.cache_categories_heading))
        if (state.categories.all { it.isEmpty }) {
            Text(
                text = stringResource(R.string.cache_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(CacheManagementTestTags.EMPTY),
            )
        }
        if (state.categories.isNotEmpty()) {
            Column {
                state.categories.forEachIndexed { index, item ->
                    CacheCategoryRow(
                        item = item,
                        selected = item.category in state.selectedCategories,
                        enabled = state.canModifySelection && !item.isEmpty,
                        onToggle = { selected ->
                            actions.onToggleCategory(item.category, selected)
                        },
                    )
                    if (index < state.categories.lastIndex) {
                        HorizontalDivider()
                    }
                }
            }
        }
        Text(
            text = stringResource(
                R.string.cache_selected_label,
                rememberFormattedCacheSize(state.selectedBytes),
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(CacheManagementTestTags.SELECTED_SIZE),
        )
        Button(
            onClick = actions.onRequestClearSelected,
            enabled = state.canClear,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(CacheManagementTestTags.CLEAR_SELECTED),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
            ),
        ) {
            Text(stringResource(R.string.cache_clear_action))
        }
        if (state.isClearing) {
            StudioLoadingState(
                label = stringResource(R.string.cache_clearing),
                modifier = Modifier.testTag(CacheManagementTestTags.CLEARING),
            )
        }
        Text(
            text = stringResource(R.string.cache_clear_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CacheCategoryRow(
    item: CacheCategoryUsage,
    selected: Boolean,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .toggleable(
                value = selected,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = onToggle,
            )
            .testTag(CacheManagementTestTags.category(item.category))
            .padding(vertical = StudioSpacing.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        Checkbox(
            checked = selected,
            onCheckedChange = null,
            enabled = enabled,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall),
        ) {
            Text(
                text = stringResource(item.category.labelRes()),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = stringResource(item.category.descriptionRes()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = pluralStringResource(
                    R.plurals.cache_category_files,
                    item.fileCount,
                    item.fileCount,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = rememberFormattedCacheSize(item.bytes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ClearedNoticeCard(
    notice: CacheClearedNotice,
    onDismiss: () -> Unit,
) {
    StatusMessageCard(
        text = stringResource(
            R.string.cache_cleared_notice,
            rememberFormattedCacheSize(notice.freedBytes),
        ),
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        dismissTag = CacheManagementTestTags.CLEARED_NOTICE_DISMISS,
        cardTag = CacheManagementTestTags.CLEARED_NOTICE,
        onDismiss = onDismiss,
    )
}

@Composable
private fun ClearMessageCard(
    message: CacheManagementMessage,
    onDismiss: () -> Unit,
) {
    val textRes = when (message) {
        CacheManagementMessage.CLEAR_PARTIAL -> R.string.cache_partial_error
        CacheManagementMessage.CLEAR_FAILED -> R.string.cache_clear_error
    }
    StatusMessageCard(
        text = stringResource(textRes),
        containerColor = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        dismissTag = CacheManagementTestTags.ERROR_MESSAGE_DISMISS,
        cardTag = CacheManagementTestTags.ERROR_MESSAGE,
        onDismiss = onDismiss,
    )
}

@Composable
private fun StatusMessageCard(
    text: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    cardTag: String,
    dismissTag: String,
    onDismiss: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(cardTag)
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        contentColor = contentColor,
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
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag(dismissTag),
            ) {
                Text(stringResource(R.string.cache_dismiss))
            }
        }
    }
}

@Composable
private fun ClearConfirmationDialog(
    state: CacheManagementUiState,
    actions: CacheManagementActions,
) {
    AlertDialog(
        onDismissRequest = actions.onDismissClearConfirmation,
        modifier = Modifier.testTag(CacheManagementTestTags.CONFIRM_DIALOG),
        title = { Text(stringResource(R.string.cache_clear_confirm_title)) },
        text = {
            Text(
                stringResource(
                    R.string.cache_clear_confirm_body,
                    rememberFormattedCacheSize(state.selectedBytes),
                ),
            )
        },
        confirmButton = {
            TextButton(
                onClick = actions.onConfirmClearSelected,
                enabled = !state.isClearing,
                modifier = Modifier.testTag(CacheManagementTestTags.CONFIRM_CLEAR),
            ) {
                Text(stringResource(R.string.cache_clear_confirm_action))
            }
        },
        dismissButton = {
            TextButton(
                onClick = actions.onDismissClearConfirmation,
                enabled = !state.isClearing,
                modifier = Modifier.testTag(CacheManagementTestTags.CANCEL_CLEAR),
            ) {
                Text(stringResource(R.string.cache_cancel_action))
            }
        },
    )
}

@Composable
private fun rememberFormattedCacheSize(bytes: Long): String {
    val context = LocalContext.current
    val zero = stringResource(R.string.cache_zero_size)
    return remember(context, bytes, zero) {
        if (bytes == 0L) zero else Formatter.formatFileSize(context, bytes)
    }
}

private fun CacheCategory.labelRes(): Int = when (this) {
    CacheCategory.OCR_WORKING_FILES -> R.string.cache_category_ocr
    CacheCategory.OTHER_TEMPORARY_FILES -> R.string.cache_category_other
}

private fun CacheCategory.descriptionRes(): Int = when (this) {
    CacheCategory.OCR_WORKING_FILES -> R.string.cache_category_ocr_description
    CacheCategory.OTHER_TEMPORARY_FILES -> R.string.cache_category_other_description
}
