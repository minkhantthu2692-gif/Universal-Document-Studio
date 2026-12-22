package com.universaldocumentstudio.app.data.storage

import android.content.Context
import com.universaldocumentstudio.app.data.project.StudioDatabase
import com.universaldocumentstudio.app.domain.storage.StorageCategory
import com.universaldocumentstudio.app.domain.storage.StorageUsageItem
import com.universaldocumentstudio.app.domain.storage.StorageUsageProvider
import com.universaldocumentstudio.app.domain.storage.StorageUsageResult
import com.universaldocumentstudio.app.domain.storage.StorageUsageSummary
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Measures known app-private directories and files on a background dispatcher.
 *
 * Only app-private roots supplied by the caller are inspected; shared storage, other apps and raw
 * paths are never read or exposed. Regenerable cache is reported as its own category so the UI can
 * keep it separate from durable app data.
 */
class FileStorageUsageProvider(
    private val filesRoot: File,
    private val cacheRoot: File,
    private val databaseRoot: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : StorageUsageProvider {

    override suspend fun measure(): StorageUsageResult = withContext(ioDispatcher) {
        try {
            val items = StorageCategory.entries.map { category ->
                val usage = MutableUsage()
                rootsFor(category).forEach { root -> measureRoot(root, usage) }
                StorageUsageItem(
                    category = category,
                    bytes = usage.bytes,
                    fileCount = usage.fileCount,
                )
            }
            StorageUsageResult.Success(StorageUsageSummary(items))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            StorageUsageResult.Failure()
        }
    }

    private fun rootsFor(category: StorageCategory): List<File> = when (category) {
        StorageCategory.SOURCES -> listOf(File(filesRoot, "sources"))
        StorageCategory.EXTRACTED_CONTENT -> listOf(File(filesRoot, "extracted"))
        StorageCategory.REVIEW_SESSIONS -> listOf(File(filesRoot, "review_sessions"))
        StorageCategory.OCR_PACKS -> listOf(File(filesRoot, "ocr-packs"))
        StorageCategory.AI_DATA -> AI_DIRECTORIES.map { File(filesRoot, it) }
        StorageCategory.PROJECT_DATABASE -> DATABASE_FILES.map { File(databaseRoot, it) }
        StorageCategory.APP_SETTINGS -> listOf(File(filesRoot, SETTINGS_DIRECTORY))
        StorageCategory.OTHER_APP_FILES -> otherFilesRoots()
        StorageCategory.REGENERABLE_CACHE -> listOf(cacheRoot)
    }

    private fun otherFilesRoots(): List<File> {
        val children = filesRoot.listFiles() ?: return emptyList()
        return children.filterNot { it.name in KNOWN_FILES_ROOT_NAMES }
    }

    private suspend fun measureRoot(root: File, usage: MutableUsage) {
        if (!root.exists()) return
        if (root.isFile) {
            currentCoroutineContext().ensureActive()
            usage.add(root.length())
            return
        }
        if (!root.isDirectory) return
        val pending = ArrayDeque<File>()
        pending.add(root)
        while (pending.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val directory = pending.removeLast()
            val children = directory.listFiles() ?: throw IOException("Unreadable app directory")
            for (child in children) {
                if (Files.isSymbolicLink(child.toPath())) continue
                when {
                    child.isDirectory -> pending.add(child)
                    child.isFile -> usage.add(child.length())
                }
            }
        }
    }

    private class MutableUsage {
        var bytes: Long = 0L
        var fileCount: Int = 0

        fun add(fileBytes: Long) {
            val safeBytes = fileBytes.coerceAtLeast(0L)
            bytes = if (Long.MAX_VALUE - bytes < safeBytes) Long.MAX_VALUE else bytes + safeBytes
            if (fileCount < Int.MAX_VALUE) fileCount++
        }
    }

    companion object {
        const val SETTINGS_DIRECTORY: String = "datastore"
        private val AI_DIRECTORIES = listOf(
            "ai-key-vault",
            "ai-model-catalog",
            "ai-routing",
            "ai-usage-guardrails",
        )
        private val DATABASE_FILES = listOf(
            StudioDatabase.FILE_NAME,
            "${StudioDatabase.FILE_NAME}-wal",
            "${StudioDatabase.FILE_NAME}-shm",
            "${StudioDatabase.FILE_NAME}-journal",
        )
        private val KNOWN_FILES_ROOT_NAMES = setOf(
            "sources",
            "extracted",
            "review_sessions",
            "ocr-packs",
            SETTINGS_DIRECTORY,
        ) + AI_DIRECTORIES

        fun create(context: Context): FileStorageUsageProvider {
            val appContext = context.applicationContext
            val databaseDirectory = appContext.getDatabasePath(StudioDatabase.FILE_NAME)
                .parentFile
                ?: appContext.filesDir
            return FileStorageUsageProvider(
                filesRoot = appContext.filesDir,
                cacheRoot = appContext.cacheDir,
                databaseRoot = databaseDirectory,
            )
        }
    }
}
