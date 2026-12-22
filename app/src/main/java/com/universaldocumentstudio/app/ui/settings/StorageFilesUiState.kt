package com.universaldocumentstudio.app.ui.settings

import com.universaldocumentstudio.app.domain.storage.ExportDestinationState
import com.universaldocumentstudio.app.domain.storage.StorageUsageItem
import com.universaldocumentstudio.app.domain.storage.StorageUsageSummary

enum class StorageFilesMessage {
    EXPORT_FOLDER_PERMISSION_DENIED,
    EXPORT_FOLDER_STORAGE_ERROR,
}

/**
 * State for the Storage & Files settings section.
 *
 * SAF URIs and app-private filesystem paths stay in the data layer; only byte counts, categories
 * and a provider-derived folder display name reach this state.
 */
data class StorageFilesUiState(
    val isLoadingUsage: Boolean = false,
    val usage: StorageUsageSummary? = null,
    val usageFailed: Boolean = false,
    val isLoadingDestination: Boolean = false,
    val exportDestination: ExportDestinationState = ExportDestinationState.NotSet,
    val isUpdatingDestination: Boolean = false,
    val message: StorageFilesMessage? = null,
) {
    val visibleUsageItems: List<StorageUsageItem>
        get() = usage?.items.orEmpty().filter { it.bytes > 0L || it.fileCount > 0 }

    val canChangeDestination: Boolean
        get() = !isLoadingDestination && !isUpdatingDestination
}
