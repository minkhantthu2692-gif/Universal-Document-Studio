package com.universaldocumentstudio.app.domain.storage

/** App-private storage areas reported by size. No shared storage or raw paths are exposed. */
enum class StorageCategory {
    SOURCES,
    EXTRACTED_CONTENT,
    REVIEW_SESSIONS,
    OCR_PACKS,
    AI_DATA,
    PROJECT_DATABASE,
    APP_SETTINGS,
    OTHER_APP_FILES,
    REGENERABLE_CACHE,
}

data class StorageUsageItem(
    val category: StorageCategory,
    val bytes: Long,
    val fileCount: Int,
) {
    init {
        require(bytes >= 0L) { "bytes must not be negative" }
        require(fileCount >= 0) { "fileCount must not be negative" }
    }
}

data class StorageUsageSummary(
    val items: List<StorageUsageItem>,
) {
    val totalBytes: Long
        get() = items.sumOf { it.bytes }

    val appPrivateBytes: Long
        get() = items
            .filterNot { it.category == StorageCategory.REGENERABLE_CACHE }
            .sumOf { it.bytes }

    val cacheBytes: Long
        get() = items
            .firstOrNull { it.category == StorageCategory.REGENERABLE_CACHE }
            ?.bytes
            ?: 0L

    fun item(category: StorageCategory): StorageUsageItem? =
        items.firstOrNull { it.category == category }
}

sealed interface StorageUsageResult {
    data class Success(val summary: StorageUsageSummary) : StorageUsageResult

    data class Failure(val reason: StorageUsageFailure = StorageUsageFailure.UNAVAILABLE) :
        StorageUsageResult
}

enum class StorageUsageFailure {
    UNAVAILABLE,
}

/** Measures app-private storage categories without requiring Android types in callers. */
interface StorageUsageProvider {
    suspend fun measure(): StorageUsageResult
}
