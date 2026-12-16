package com.universaldocumentstudio.app.domain.render

/** Cache identity of one rendered page at a fixed render scale. */
data class PageCacheKey(
    val pageIndex: Int,
    val scaleBucket: Int,
) {
    init {
        require(pageIndex >= 0) { "pageIndex must be non-negative" }
        require(scaleBucket >= 0) { "scaleBucket must be non-negative" }
    }
}

/**
 * Memory-aware LRU cache for rendered page rasters.
 *
 * Retention is bounded by both a byte budget and an entry count. Eviction is least-recently-used
 * (access order) and closes the evicted raster so native memory is released promptly. Thread safety
 * is provided because rendering finishes on an IO thread while the UI may read from another.
 *
 * A single raster larger than [maxBytes] is still retained as the only entry so callers do not
 * repeatedly re-render a page that cannot fit the budget; the renderer's pixel limits bound that
 * case. Passing a no-op [onEvicted] defers release to a caller-owned lifecycle.
 */
class BoundedPageCache(
    private val maxBytes: Long,
    private val maxEntries: Int = Int.MAX_VALUE,
    private val onEvicted: (RenderedImage) -> Unit = { it.close() },
) {
    init {
        require(maxBytes > 0) { "maxBytes must be positive" }
        require(maxEntries >= 1) { "maxEntries must be at least 1" }
    }

    private val lock = Any()
    private val entries = LinkedHashMap<PageCacheKey, RenderedImage>(16, 0.75f, true)
    private var retainedBytes = 0L

    fun get(key: PageCacheKey): RenderedImage? = synchronized(lock) { entries[key] }

    fun contains(key: PageCacheKey): Boolean = synchronized(lock) { entries.containsKey(key) }

    /** Inserts or replaces [image], then evicts least-recently-used entries to honour the budget. */
    fun put(key: PageCacheKey, image: RenderedImage) {
        synchronized(lock) {
            entries.remove(key)?.let { replaced ->
                retainedBytes -= replaced.byteSize.toLong()
                release(replaced)
            }
            entries[key] = image
            retainedBytes += image.byteSize.toLong()
            evictToBudget()
        }
    }

    fun remove(key: PageCacheKey): RenderedImage? {
        val removed = synchronized(lock) {
            val value = entries.remove(key) ?: return null
            retainedBytes -= value.byteSize.toLong()
            value
        }
        release(removed)
        return removed
    }

    fun clear() {
        val drained = synchronized(lock) {
            val values = entries.values.toList()
            entries.clear()
            retainedBytes = 0L
            values
        }
        drained.forEach(::release)
    }

    fun keys(): Set<PageCacheKey> = synchronized(lock) { entries.keys.toSet() }

    val size: Int get() = synchronized(lock) { entries.size }

    val totalBytes: Long get() = synchronized(lock) { retainedBytes }

    private fun evictToBudget() {
        val iterator = entries.entries.iterator()
        while ((retainedBytes > maxBytes || entries.size > maxEntries) &&
            entries.size > 1 &&
            iterator.hasNext()
        ) {
            val eldest = iterator.next()
            iterator.remove()
            retainedBytes -= eldest.value.byteSize.toLong()
            release(eldest.value)
        }
    }

    private fun release(image: RenderedImage) {
        try {
            onEvicted(image)
        } catch (_: Exception) {
            // Eviction must stay robust; a faulty release never breaks caching.
        }
    }
}

/** Derives a conservative cache budget from the process heap. */
object PageCacheBudget {
    const val MIN_BUDGET_BYTES: Long = 8L * 1024L * 1024L

    fun fromRuntimeMemory(
        maxMemoryBytes: Long = Runtime.getRuntime().maxMemory(),
        fraction: Double = 1.0 / 8.0,
    ): Long {
        require(maxMemoryBytes > 0) { "maxMemoryBytes must be positive" }
        require(fraction > 0.0 && fraction <= 1.0) { "fraction must be in (0, 1]" }
        val budget = (maxMemoryBytes * fraction).toLong()
        return budget.coerceAtLeast(MIN_BUDGET_BYTES)
    }
}
