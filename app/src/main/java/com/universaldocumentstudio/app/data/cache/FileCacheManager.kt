package com.universaldocumentstudio.app.data.cache

import android.content.Context
import com.universaldocumentstudio.app.domain.cache.CacheCategory
import com.universaldocumentstudio.app.domain.cache.CacheCategoryUsage
import com.universaldocumentstudio.app.domain.cache.CacheClearCompleted
import com.universaldocumentstudio.app.domain.cache.CacheClearResult
import com.universaldocumentstudio.app.domain.cache.CacheFailureReason
import com.universaldocumentstudio.app.domain.cache.CacheManager
import com.universaldocumentstudio.app.domain.cache.CacheUsage
import com.universaldocumentstudio.app.domain.cache.CacheUsageResult
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * App-private cache manager over `cacheDir` only.
 *
 * OCR staged traineddata is kept as its own category, separate from other temporary app cache.
 * Durable directories under `filesDir`, the project database and installed OCR packs are never
 * referenced by this class. Symbolic links are skipped for measurement and deleted without
 * following when clearing.
 */
class FileCacheManager(
    private val cacheRoot: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : CacheManager {

    override suspend fun measure(): CacheUsageResult = withContext(ioDispatcher) {
        val context = currentCoroutineContext()
        val checkCancellation: () -> Unit = { context.ensureActive() }
        try {
            CacheUsageResult.Success(measureAll(checkCancellation))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            CacheUsageResult.Failure(CacheFailureReason.UNAVAILABLE)
        }
    }

    override suspend fun clear(categories: Set<CacheCategory>): CacheClearResult =
        withContext(ioDispatcher) {
            if (categories.isEmpty()) {
                return@withContext CacheClearResult.Failure(CacheFailureReason.NO_SELECTION)
            }
            val context = currentCoroutineContext()
            val checkCancellation: () -> Unit = { context.ensureActive() }
            try {
                val cleared = linkedSetOf<CacheCategory>()
                val failed = linkedSetOf<CacheCategory>()
                var freedBytes = 0L
                for (category in CacheCategory.entries) {
                    if (category !in categories) continue
                    checkCancellation()
                    val outcome = try {
                        if (category == CacheCategory.OCR_WORKING_FILES) {
                            OcrWorkingCacheGate.withWrite {
                                clearCategory(category, checkCancellation)
                            }
                        } else {
                            clearCategory(category, checkCancellation)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        null
                    }
                    if (outcome == null) {
                        failed += category
                    } else {
                        freedBytes = saturatingAdd(freedBytes, outcome.freedBytes)
                        if (outcome.cleared) cleared += category else failed += category
                    }
                }
                CacheClearResult.Completed(
                    CacheClearCompleted(
                        clearedCategories = cleared,
                        failedCategories = failed,
                        freedBytes = freedBytes,
                    ),
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                CacheClearResult.Failure(CacheFailureReason.UNAVAILABLE)
            }
        }

    private fun measureAll(checkCancellation: () -> Unit): CacheUsage =
        CacheUsage(CacheCategory.entries.map { measureCategory(it, checkCancellation) })

    private fun measureCategory(
        category: CacheCategory,
        checkCancellation: () -> Unit,
    ): CacheCategoryUsage {
        checkCancellation()
        val usage = MutableUsage()
        for (root in measureRoots(category)) {
            measureRoot(root, usage, checkCancellation)
        }
        return CacheCategoryUsage(
            category = category,
            bytes = usage.bytes,
            fileCount = usage.fileCount,
        )
    }

    private fun measureRoots(category: CacheCategory): List<File> = when (category) {
        CacheCategory.OCR_WORKING_FILES -> listOf(ocrWorkingRoot())
        CacheCategory.OTHER_TEMPORARY_FILES -> otherCacheChildren()
    }

    private fun ocrWorkingRoot(): File = File(cacheRoot, OCR_WORKING_DIRECTORY)

    private fun otherCacheChildren(): List<File> {
        if (!cacheRoot.exists() || Files.isSymbolicLink(cacheRoot.toPath())) return emptyList()
        if (!cacheRoot.isDirectory) return emptyList()
        val children = cacheRoot.listFiles() ?: throw IOException("Unreadable cache directory")
        return children.filterNot { it.name == OCR_WORKING_DIRECTORY }
    }

    private fun measureRoot(
        root: File,
        usage: MutableUsage,
        checkCancellation: () -> Unit,
    ) {
        checkCancellation()
        if (!root.exists()) return
        if (Files.isSymbolicLink(root.toPath())) return
        if (root.isFile) {
            usage.add(root.length())
            return
        }
        if (!root.isDirectory) return
        val pending = ArrayDeque<File>()
        pending.add(root)
        while (pending.isNotEmpty()) {
            checkCancellation()
            val directory = pending.removeLast()
            val children = directory.listFiles() ?: throw IOException("Unreadable cache directory")
            for (child in children) {
                if (Files.isSymbolicLink(child.toPath())) continue
                when {
                    child.isDirectory -> pending.add(child)
                    child.isFile -> usage.add(child.length())
                }
            }
        }
    }

    private fun clearCategory(
        category: CacheCategory,
        checkCancellation: () -> Unit,
    ): CategoryClearOutcome {
        val before = measureCategory(category, checkCancellation)
        when (category) {
            CacheCategory.OCR_WORKING_FILES -> deleteEntry(ocrWorkingRoot(), checkCancellation)
            CacheCategory.OTHER_TEMPORARY_FILES -> otherCacheChildren().forEach { child ->
                deleteEntry(child, checkCancellation)
            }
        }
        val after = measureCategory(category, checkCancellation)
        val freed = (before.bytes - after.bytes).coerceAtLeast(0L)
        return CategoryClearOutcome(
            freedBytes = freed,
            cleared = after.isEmpty,
        )
    }

    private fun deleteEntry(entry: File, checkCancellation: () -> Unit) {
        checkCancellation()
        if (!Files.exists(entry.toPath(), LinkOption.NOFOLLOW_LINKS)) return
        val pending = ArrayDeque<Pair<File, Boolean>>()
        pending.add(entry to false)
        while (pending.isNotEmpty()) {
            checkCancellation()
            val (file, expanded) = pending.removeLast()
            val path = file.toPath()
            val isSymlink = Files.isSymbolicLink(path)
            if (expanded || isSymlink || !file.isDirectory) {
                if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
                    Files.deleteIfExists(path)
                }
                continue
            }
            val children = file.listFiles() ?: throw IOException("Unreadable cache directory")
            pending.add(file to true)
            for (child in children) {
                pending.add(child to false)
            }
        }
    }

    private data class CategoryClearOutcome(
        val freedBytes: Long,
        val cleared: Boolean,
    )

    private class MutableUsage {
        var bytes: Long = 0L
        var fileCount: Int = 0

        fun add(fileBytes: Long) {
            val safeBytes = fileBytes.coerceAtLeast(0L)
            bytes = saturatingAdd(bytes, safeBytes)
            if (fileCount < Int.MAX_VALUE) fileCount++
        }
    }

    companion object {
        const val OCR_WORKING_DIRECTORY: String = "ocr-tessdata"

        fun create(context: Context): FileCacheManager =
            FileCacheManager(cacheRoot = context.applicationContext.cacheDir)

        private fun saturatingAdd(left: Long, right: Long): Long =
            if (Long.MAX_VALUE - left < right) Long.MAX_VALUE else left + right
    }
}
