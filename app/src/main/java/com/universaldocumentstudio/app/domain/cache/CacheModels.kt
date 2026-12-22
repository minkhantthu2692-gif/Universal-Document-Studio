package com.universaldocumentstudio.app.domain.cache

/** Regenerable app-cache areas that can be cleared without touching durable app data. */
enum class CacheCategory {
    OCR_WORKING_FILES,
    OTHER_TEMPORARY_FILES,
}

data class CacheCategoryUsage(
    val category: CacheCategory,
    val bytes: Long,
    val fileCount: Int,
) {
    init {
        require(bytes >= 0L) { "bytes must not be negative" }
        require(fileCount >= 0) { "fileCount must not be negative" }
    }

    val isEmpty: Boolean get() = bytes == 0L && fileCount == 0
}

data class CacheUsage(
    val items: List<CacheCategoryUsage>,
) {
    val totalBytes: Long
        get() = items.sumOf { it.bytes }

    fun item(category: CacheCategory): CacheCategoryUsage? =
        items.firstOrNull { it.category == category }
}

sealed interface CacheUsageResult {
    data class Success(val usage: CacheUsage) : CacheUsageResult

    data class Failure(val reason: CacheFailureReason = CacheFailureReason.UNAVAILABLE) :
        CacheUsageResult
}

enum class CacheFailureReason {
    UNAVAILABLE,
    NO_SELECTION,
}

data class CacheClearCompleted(
    val clearedCategories: Set<CacheCategory>,
    val failedCategories: Set<CacheCategory>,
    val freedBytes: Long,
) {
    init {
        require(freedBytes >= 0L) { "freedBytes must not be negative" }
        require(clearedCategories.intersect(failedCategories).isEmpty()) {
            "cleared and failed categories must be disjoint"
        }
    }

    val isPartialFailure: Boolean get() = failedCategories.isNotEmpty()
}

sealed interface CacheClearResult {
    data class Completed(val outcome: CacheClearCompleted) : CacheClearResult

    data class Failure(val reason: CacheFailureReason) : CacheClearResult
}

/**
 * Measures and clears regenerable app-private cache without exposing filesystem paths.
 *
 * Implementations must only affect cache storage, support cancellation and report partial
 * failures instead of claiming success when files remain.
 */
interface CacheManager {
    suspend fun measure(): CacheUsageResult

    suspend fun clear(categories: Set<CacheCategory>): CacheClearResult
}
