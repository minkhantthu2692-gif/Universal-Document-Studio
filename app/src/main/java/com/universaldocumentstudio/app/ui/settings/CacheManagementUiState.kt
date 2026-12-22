package com.universaldocumentstudio.app.ui.settings

import com.universaldocumentstudio.app.domain.cache.CacheCategory
import com.universaldocumentstudio.app.domain.cache.CacheCategoryUsage
import com.universaldocumentstudio.app.domain.cache.CacheUsage

enum class CacheManagementMessage {
    CLEAR_PARTIAL,
    CLEAR_FAILED,
}

data class CacheClearedNotice(
    val freedBytes: Long,
) {
    init {
        require(freedBytes >= 0L) { "freedBytes must not be negative" }
    }
}

/**
 * State for cache management. Only category sizes, selection and clear outcomes are exposed; cache
 * filesystem paths never reach the UI.
 */
data class CacheManagementUiState(
    val isLoading: Boolean = false,
    val usage: CacheUsage? = null,
    val usageFailed: Boolean = false,
    val selectedCategories: Set<CacheCategory> = emptySet(),
    val isClearing: Boolean = false,
    val showClearConfirmation: Boolean = false,
    val message: CacheManagementMessage? = null,
    val clearedNotice: CacheClearedNotice? = null,
) {
    val categories: List<CacheCategoryUsage>
        get() = usage?.items.orEmpty()

    val canModifySelection: Boolean
        get() = !isLoading && !isClearing && usage != null

    val selectedBytes: Long
        get() = selectedCategories.sumOf { category -> usage?.item(category)?.bytes ?: 0L }

    val canClear: Boolean
        get() = canModifySelection &&
            selectedCategories.any { category -> isSelectable(category) }

    fun isSelectable(category: CacheCategory): Boolean =
        usage?.item(category)?.isEmpty == false
}
