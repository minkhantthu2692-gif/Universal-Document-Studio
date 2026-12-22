package com.universaldocumentstudio.app.data.extraction

import com.universaldocumentstudio.app.domain.extraction.ExtractionStorageLayout
import com.universaldocumentstudio.app.domain.extraction.ExtractionStoreException
import com.universaldocumentstudio.app.domain.extraction.ExtractionSummary
import com.universaldocumentstudio.app.domain.extraction.ExtractionSummaryJson
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalExtractionResultStoreTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val root: File get() = File(temporaryFolder.root, "extracted")

    private fun store() = LocalExtractionResultStore(root, ioDispatcher = Dispatchers.Unconfined)

    private fun summary(
        documentId: String,
        sourceId: String = "source-1",
        completedAt: Long = 100L,
        displayName: String = "report.pdf",
    ) = ExtractionSummary(
        documentId = documentId,
        sourceId = sourceId,
        displayName = displayName,
        sourceFormat = "PDF",
        pageCount = 2,
        elementCount = 3,
        extractionMethod = "NATIVE_TEXT",
        outputRelativePath = ExtractionStorageLayout.documentRelativePath(documentId),
        completedAtEpochMillis = completedAt,
    )

    @Test
    fun `save writes result files without leaving temp files and returns the newest per source`() = runTest {
        val store = store()
        val first = summary("doc-1", completedAt = 100L)
        val second = summary("doc-2", completedAt = 200L)
        val otherSource = summary("doc-3", sourceId = "source-2", completedAt = 500L)

        assertEquals(first, store.save(first, """{"documentId":"doc-1"}"""))
        assertEquals(second, store.save(second, """{"documentId":"doc-2"}"""))
        store.save(otherSource, """{"documentId":"doc-3"}""")

        assertEquals(second, store.latestForSource("source-1"))
        assertEquals(otherSource, store.latestForSource("source-2"))
        assertNull(store.latestForSource("missing"))

        val resultDirectory = File(root, "doc-2")
        assertEquals("""{"documentId":"doc-2"}""", File(resultDirectory, "document.ir.json").readText())
        assertTrue(File(resultDirectory, "summary.json").isFile)
        assertFalse(File(resultDirectory, "document.ir.json.tmp").exists())
        assertFalse(File(resultDirectory, "summary.json.tmp").exists())
    }

    @Test
    fun `latest lookup skips an oversized summary file`() = runTest {
        val store = store()
        val valid = summary("doc-valid", completedAt = 100L)
        store.save(valid, """{"valid":true}""")

        val oversized = File(root, "doc-oversized").apply { mkdirs() }
        val summaryText = ExtractionSummaryJson.encodeToString(
            ExtractionSummary.serializer(),
            summary("doc-oversized", completedAt = 999L),
        ).padEnd(1024 * 1024 + 1, ' ')
        File(oversized, ExtractionStorageLayout.SUMMARY_FILE).writeText(summaryText)
        File(oversized, ExtractionStorageLayout.DOCUMENT_FILE).writeText("{}")

        assertEquals(valid, store.latestForSource("source-1"))
    }

    @Test
    fun `overwrites an existing result and keeps the newest timestamp`() = runTest {
        val store = store()
        val original = summary("doc-1", completedAt = 100L, displayName = "old.pdf")
        val replacement = summary("doc-1", completedAt = 300L, displayName = "new.pdf")

        store.save(original, """{"version":1}""")
        store.save(replacement, """{"version":2}""")

        assertEquals(replacement, store.latestForSource("source-1"))
        assertEquals(
            """{"version":2}""",
            File(File(root, "doc-1"), ExtractionStorageLayout.DOCUMENT_FILE).readText(),
        )
        assertEquals(
            setOf(ExtractionStorageLayout.DOCUMENT_FILE, ExtractionStorageLayout.SUMMARY_FILE),
            File(root, "doc-1").list()?.toSet(),
        )
    }

    @Test
    fun `latest lookup skips corrupt mismatched and incomplete directories`() = runTest {
        val store = store()
        val valid = summary("doc-valid", completedAt = 100L)
        store.save(valid, """{"valid":true}""")

        val corrupt = File(root, "doc-corrupt").apply { mkdirs() }
        File(corrupt, ExtractionStorageLayout.SUMMARY_FILE).writeText("not json")
        File(corrupt, ExtractionStorageLayout.DOCUMENT_FILE).writeText("{}")

        val mismatched = File(root, "doc-mismatch").apply { mkdirs() }
        File(mismatched, ExtractionStorageLayout.SUMMARY_FILE).writeText(
            ExtractionSummaryJson.encodeToString(
                ExtractionSummary.serializer(),
                summary("doc-other", completedAt = 900L),
            ),
        )
        File(mismatched, ExtractionStorageLayout.DOCUMENT_FILE).writeText("{}")

        val incomplete = File(root, "doc-incomplete").apply { mkdirs() }
        File(incomplete, ExtractionStorageLayout.SUMMARY_FILE).writeText(
            ExtractionSummaryJson.encodeToString(
                ExtractionSummary.serializer(),
                summary("doc-incomplete", completedAt = 950L),
            ),
        )

        val wrongPath = File(root, "doc-wrong-path").apply { mkdirs() }
        File(wrongPath, ExtractionStorageLayout.SUMMARY_FILE).writeText(
            """{"documentId":"doc-wrong-path","sourceId":"source-1","displayName":"x.pdf",""" +
                """"sourceFormat":"PDF","pageCount":1,"elementCount":1,"extractionMethod":"NATIVE_TEXT",""" +
                """"outputRelativePath":"elsewhere/document.ir.json","completedAtEpochMillis":999}""",
        )
        File(wrongPath, ExtractionStorageLayout.DOCUMENT_FILE).writeText("{}")

        File(root, "not a directory.txt").writeText("ignored")
        File(root, "invalid id").mkdirs()

        assertEquals(valid, store.latestForSource("source-1"))
    }

    @Test
    fun `returns null when the result root is absent or the source id is blank`() = runTest {
        val store = store()
        assertNull(store.latestForSource("source-1"))
        assertNull(store.latestForSource(" "))
        assertNull(store.latestForSource(""))
    }

    @Test(expected = ExtractionStoreException::class)
    fun `fails with a typed error when the result root cannot be created`() = runTest {
        root.parentFile?.mkdirs()
        root.writeText("a file blocks the extraction root")

        store().save(summary("doc-1"), "{}")
    }

    @Test
    fun `keeps existing files and removes temp artifacts when writing fails`() = runTest {
        val store = store()
        val directory = File(root, "doc-fail").apply { mkdirs() }
        val oldDocument = File(directory, ExtractionStorageLayout.DOCUMENT_FILE)
        oldDocument.writeText("old")
        File(directory, ExtractionStorageLayout.DOCUMENT_FILE + ExtractionStorageLayout.TEMP_SUFFIX).mkdirs()

        val error = runCatching { store.save(summary("doc-fail"), "new") }.exceptionOrNull()

        assertTrue(error is ExtractionStoreException)
        assertEquals("old", oldDocument.readText())
        assertFalse(File(directory, ExtractionStorageLayout.SUMMARY_FILE).exists())
        assertFalse(File(directory, ExtractionStorageLayout.SUMMARY_FILE + ExtractionStorageLayout.TEMP_SUFFIX).exists())
        assertFalse(File(directory, ExtractionStorageLayout.DOCUMENT_FILE + ExtractionStorageLayout.TEMP_SUFFIX).exists())
        assertNull(store.latestForSource("source-1"))
    }
}
