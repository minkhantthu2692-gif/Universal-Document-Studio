package com.universaldocumentstudio.app.data.cache

import com.universaldocumentstudio.app.domain.cache.CacheCategory
import com.universaldocumentstudio.app.domain.cache.CacheClearResult
import com.universaldocumentstudio.app.domain.cache.CacheFailureReason
import com.universaldocumentstudio.app.domain.cache.CacheUsageResult
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class FileCacheManagerTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `measure separates OCR working files from other temporary cache`() = runTest {
        val files = temporaryFolder.newFolder("files")
        val cache = temporaryFolder.newFolder("cache")
        write(cache, "ocr-tessdata/pack/tessdata/eng.traineddata", 40)
        write(cache, "ocr-tessdata/staged.tmp", 2)
        write(cache, "rendered/page.bin", 10)
        write(cache, "loose.tmp", 3)
        write(files, "ocr-packs/pack/payload.traineddata", 100)
        write(files, "sources/document.pdf", 200)

        val result = manager(cache).measure()

        assertTrue(result is CacheUsageResult.Success)
        val usage = (result as CacheUsageResult.Success).usage
        assertEquals(42L, usage.item(CacheCategory.OCR_WORKING_FILES)?.bytes)
        assertEquals(2, usage.item(CacheCategory.OCR_WORKING_FILES)?.fileCount)
        assertEquals(13L, usage.item(CacheCategory.OTHER_TEMPORARY_FILES)?.bytes)
        assertEquals(2, usage.item(CacheCategory.OTHER_TEMPORARY_FILES)?.fileCount)
        assertEquals(55L, usage.totalBytes)
    }

    @Test
    fun `clear only removes the selected category and preserves durable data`() = runTest {
        val files = temporaryFolder.newFolder("files")
        val cache = temporaryFolder.newFolder("cache")
        write(cache, "ocr-tessdata/pack/tessdata/eng.traineddata", 40)
        write(cache, "ocr-tessdata/staged.tmp", 2)
        write(cache, "rendered/page.bin", 10)
        write(cache, "loose.tmp", 3)
        write(files, "ocr-packs/pack/payload.traineddata", 100)
        write(files, "sources/document.pdf", 200)
        write(files, "extracted/result.json", 30)
        write(files, "datastore/settings.preferences_pb", 20)
        val manager = manager(cache)

        val ocrResult = manager.clear(setOf(CacheCategory.OCR_WORKING_FILES))

        assertTrue(ocrResult is CacheClearResult.Completed)
        val ocrOutcome = (ocrResult as CacheClearResult.Completed).outcome
        assertEquals(setOf(CacheCategory.OCR_WORKING_FILES), ocrOutcome.clearedCategories)
        assertTrue(ocrOutcome.failedCategories.isEmpty())
        assertEquals(42L, ocrOutcome.freedBytes)
        assertFalse(File(cache, "ocr-tessdata").exists())
        assertTrue(File(cache, "rendered/page.bin").isFile)
        assertTrue(File(cache, "loose.tmp").isFile)
        assertDurableDataIntact(files)

        val otherResult = manager.clear(setOf(CacheCategory.OTHER_TEMPORARY_FILES))

        assertTrue(otherResult is CacheClearResult.Completed)
        val otherOutcome = (otherResult as CacheClearResult.Completed).outcome
        assertEquals(setOf(CacheCategory.OTHER_TEMPORARY_FILES), otherOutcome.clearedCategories)
        assertTrue(otherOutcome.failedCategories.isEmpty())
        assertEquals(13L, otherOutcome.freedBytes)
        assertTrue(cache.isDirectory)
        assertEquals(0L, (manager.measure() as CacheUsageResult.Success).usage.totalBytes)
        assertDurableDataIntact(files)
    }

    @Test
    fun `clearing other cache keeps OCR working files`() = runTest {
        val cache = temporaryFolder.newFolder("cache")
        write(cache, "ocr-tessdata/pack/tessdata/eng.traineddata", 40)
        write(cache, "nested/cache/file.bin", 7)
        val manager = manager(cache)

        val result = manager.clear(setOf(CacheCategory.OTHER_TEMPORARY_FILES))

        val outcome = (result as CacheClearResult.Completed).outcome
        assertEquals(setOf(CacheCategory.OTHER_TEMPORARY_FILES), outcome.clearedCategories)
        assertEquals(7L, outcome.freedBytes)
        assertTrue(File(cache, "ocr-tessdata/pack/tessdata/eng.traineddata").isFile)
        assertFalse(File(cache, "nested").exists())
    }

    @Test
    fun `empty selection is rejected without deleting files`() = runTest {
        val cache = temporaryFolder.newFolder("cache")
        write(cache, "loose.tmp", 3)
        val manager = manager(cache)

        val result = manager.clear(emptySet())

        assertEquals(CacheClearResult.Failure(CacheFailureReason.NO_SELECTION), result)
        assertTrue(File(cache, "loose.tmp").isFile)
    }

    @Test
    fun `missing cache roots measure and clear as empty`() = runTest {
        val cache = File(temporaryFolder.root, "missing-cache")
        val manager = manager(cache)

        val measured = manager.measure()

        assertTrue(measured is CacheUsageResult.Success)
        assertEquals(0L, (measured as CacheUsageResult.Success).usage.totalBytes)
        val cleared = manager.clear(CacheCategory.entries.toSet())
        assertTrue(cleared is CacheClearResult.Completed)
        val outcome = (cleared as CacheClearResult.Completed).outcome
        assertTrue(outcome.failedCategories.isEmpty())
        assertEquals(0L, outcome.freedBytes)
    }

    private fun manager(cache: File): FileCacheManager =
        FileCacheManager(
            cacheRoot = cache,
            ioDispatcher = UnconfinedTestDispatcher(),
        )

    private fun assertDurableDataIntact(files: File) {
        assertTrue(File(files, "ocr-packs/pack/payload.traineddata").isFile)
        assertTrue(File(files, "sources/document.pdf").isFile)
        assertTrue(File(files, "extracted/result.json").isFile)
        assertTrue(File(files, "datastore/settings.preferences_pb").isFile)
    }

    private fun write(root: File, relativePath: String, bytes: Int) {
        val file = File(root, relativePath)
        file.parentFile?.mkdirs()
        file.writeBytes(ByteArray(bytes) { 1 })
    }
}
