package com.universaldocumentstudio.app.data.storage

import com.universaldocumentstudio.app.domain.storage.StorageCategory
import com.universaldocumentstudio.app.domain.storage.StorageUsageResult
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class FileStorageUsageProviderTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `measure groups known app-private areas and keeps cache separate`() = runTest {
        val files = temporaryFolder.newFolder("files")
        val cache = temporaryFolder.newFolder("cache")
        val databases = temporaryFolder.newFolder("databases")
        write(files, "sources/a.txt", 10)
        write(files, "sources/nested/b.txt", 5)
        write(files, "extracted/result.json", 7)
        write(files, "review_sessions/session.json", 3)
        write(files, "ocr-packs/pack.traineddata", 4)
        write(files, "ai-key-vault/index.json", 6)
        write(files, "ai-model-catalog/catalog.json", 2)
        write(files, "ai-routing/routing.json", 1)
        write(files, "ai-usage-guardrails/guardrails.json", 8)
        write(databases, "studio.db", 20)
        write(databases, "studio.db-wal", 4)
        write(files, "datastore/settings.preferences_pb", 9)
        write(files, "datastore/export_destination.json", 2)
        write(files, "custom/note.txt", 12)
        write(files, "loose.tmp", 1)
        write(cache, "cached.bin", 30)
        write(cache, "image/sub/cached.png", 5)

        val result = provider(files, cache, databases).measure()

        assertTrue(result is StorageUsageResult.Success)
        val summary = (result as StorageUsageResult.Success).summary
        assertEquals(15L, summary.item(StorageCategory.SOURCES)?.bytes)
        assertEquals(2, summary.item(StorageCategory.SOURCES)?.fileCount)
        assertEquals(7L, summary.item(StorageCategory.EXTRACTED_CONTENT)?.bytes)
        assertEquals(3L, summary.item(StorageCategory.REVIEW_SESSIONS)?.bytes)
        assertEquals(4L, summary.item(StorageCategory.OCR_PACKS)?.bytes)
        assertEquals(17L, summary.item(StorageCategory.AI_DATA)?.bytes)
        assertEquals(4, summary.item(StorageCategory.AI_DATA)?.fileCount)
        assertEquals(24L, summary.item(StorageCategory.PROJECT_DATABASE)?.bytes)
        assertEquals(2, summary.item(StorageCategory.PROJECT_DATABASE)?.fileCount)
        assertEquals(11L, summary.item(StorageCategory.APP_SETTINGS)?.bytes)
        assertEquals(13L, summary.item(StorageCategory.OTHER_APP_FILES)?.bytes)
        assertEquals(2, summary.item(StorageCategory.OTHER_APP_FILES)?.fileCount)
        assertEquals(35L, summary.item(StorageCategory.REGENERABLE_CACHE)?.bytes)
        assertEquals(2, summary.item(StorageCategory.REGENERABLE_CACHE)?.fileCount)
        assertEquals(129L, summary.totalBytes)
        assertEquals(94L, summary.appPrivateBytes)
        assertEquals(35L, summary.cacheBytes)
    }

    @Test
    fun `missing roots report all categories with zero usage`() = runTest {
        val files = temporaryFolder.newFolder("empty-files")

        val result = provider(
            files = files,
            cache = File(temporaryFolder.root, "missing-cache"),
            databases = File(temporaryFolder.root, "missing-databases"),
        ).measure()

        assertTrue(result is StorageUsageResult.Success)
        val summary = (result as StorageUsageResult.Success).summary
        assertEquals(StorageCategory.entries.size, summary.items.size)
        assertEquals(0L, summary.totalBytes)
        assertEquals(0L, summary.appPrivateBytes)
        assertEquals(0L, summary.cacheBytes)
        assertTrue(summary.items.all { it.bytes == 0L && it.fileCount == 0 })
    }

    private fun provider(
        files: File,
        cache: File,
        databases: File,
    ): FileStorageUsageProvider {
        val dispatcher = UnconfinedTestDispatcher()
        return FileStorageUsageProvider(
            filesRoot = files,
            cacheRoot = cache,
            databaseRoot = databases,
            ioDispatcher = dispatcher,
        )
    }

    private fun write(root: File, relativePath: String, bytes: Int) {
        val file = File(root, relativePath)
        file.parentFile?.mkdirs()
        file.writeBytes(ByteArray(bytes) { 1 })
    }
}
