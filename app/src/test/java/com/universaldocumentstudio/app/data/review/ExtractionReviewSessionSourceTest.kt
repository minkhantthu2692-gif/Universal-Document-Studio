package com.universaldocumentstudio.app.data.review

import com.universaldocumentstudio.app.domain.extraction.ExtractionStorageLayout
import com.universaldocumentstudio.app.domain.extraction.ExtractionSummary
import com.universaldocumentstudio.app.domain.extraction.ExtractionSummaryJson
import com.universaldocumentstudio.app.domain.intake.SourceFormat
import com.universaldocumentstudio.app.domain.intake.SourceRegistration
import com.universaldocumentstudio.app.domain.intake.SourceStore
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.DocumentIrCodec
import com.universaldocumentstudio.app.domain.ir.DocumentIrTestFixtures
import com.universaldocumentstudio.app.domain.ir.Page
import com.universaldocumentstudio.app.domain.ir.PageSize
import com.universaldocumentstudio.app.domain.ir.SourceType
import com.universaldocumentstudio.app.domain.review.ReviewPersistenceException
import com.universaldocumentstudio.app.domain.review.ReviewPersistenceReason
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ExtractionReviewSessionSourceTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val sourcesRoot: File get() = File(temporaryFolder.root, "sources")
    private val extractedRoot: File get() = File(temporaryFolder.root, "extracted")

    @Test
    fun `loads stored document ir and resolves the original source for preview`() = runTest {
        val sourceFile = writeSourceFile("sources/source-1.pdf")
        writeResult(
            documentId = "doc-1",
            document = document("doc-1"),
            sourceId = "source-1",
        )
        val source = source(
            SourceStoreStub(listOf(registration("source-1", "source-1.pdf"))),
        )

        val seed = source.loadSeed("doc-1")

        requireNotNull(seed)
        assertEquals("doc-1", seed.session.sessionId)
        assertEquals("doc-1", seed.session.documentId)
        assertEquals("Report", seed.session.documentTitle)
        assertTrue(seed.session.items.isNotEmpty())
        assertEquals(sourceFile.canonicalFile, seed.sourcePreview.sourceFile)
        assertEquals(SourceType.PDF, seed.sourcePreview.sourceType)
        assertEquals(listOf(PageSize(612.0, 792.0)), seed.sourcePreview.pageSizes)
        assertEquals(false, seed.sourcePreview.processedVariantAvailable)
    }

    @Test
    fun `missing or invalid stored results return null`() = runTest {
        val source = source(
            SourceStoreStub(emptyList()),
        )

        assertNull(source.loadSeed("doc-missing"))
        assertNull(source.loadSeed("../invalid"))
        assertNull(source.loadSeed("bad/id"))
        assertNull(source.loadSeed(""))
    }

    @Test
    fun `corrupt stored document ir fails with a typed corrupt error`() = runTest {
        val directory = File(extractedRoot, "doc-1").apply { mkdirs() }
        File(directory, ExtractionStorageLayout.DOCUMENT_FILE).writeText("not json")
        val source = source(SourceStoreStub(emptyList()))

        val failure = runCatching { source.loadSeed("doc-1") }.exceptionOrNull()

        assertTrue(failure is ReviewPersistenceException)
        assertEquals(ReviewPersistenceReason.CORRUPT, (failure as ReviewPersistenceException).reason)
    }

    @Test
    fun `source path traversal never resolves outside the sources root`() = runTest {
        temporaryFolder.newFile("outside.pdf")
        writeResult(documentId = "doc-1", document = document("doc-1"), sourceId = "source-1")
        val source = source(
            SourceStoreStub(listOf(registration("source-1", "../outside.pdf"))),
        )

        val seed = source.loadSeed("doc-1")

        requireNotNull(seed)
        assertNull(seed.sourcePreview.sourceFile)
        assertEquals(SourceType.PDF, seed.sourcePreview.sourceType)
    }

    @Test
    fun `missing summary or source registration still yields a review session without a source file`() = runTest {
        writeResult(documentId = "doc-1", document = document("doc-1"), sourceId = null)
        val source = source(SourceStoreStub(emptyList()))

        val seed = source.loadSeed("doc-1")

        requireNotNull(seed)
        assertTrue(seed.session.items.isNotEmpty())
        assertNull(seed.sourcePreview.sourceFile)
    }

    private fun source(store: SourceStore) = ExtractionReviewSessionSource(
        extractedRoot = extractedRoot,
        sourcesRoot = sourcesRoot,
        sourceStore = store,
        clock = { 500L },
        ioDispatcher = Dispatchers.Unconfined,
    )

    private fun writeSourceFile(relativePath: String): File {
        val file = File(temporaryFolder.root, relativePath)
        file.parentFile?.mkdirs()
        file.writeBytes(byteArrayOf(1, 2, 3))
        return file
    }

    private fun writeResult(documentId: String, document: DocumentIr, sourceId: String?) {
        val directory = File(extractedRoot, documentId).apply { mkdirs() }
        File(directory, ExtractionStorageLayout.DOCUMENT_FILE)
            .writeText(DocumentIrCodec.encode(document))
        if (sourceId != null) {
            val summary = ExtractionSummary(
                documentId = documentId,
                sourceId = sourceId,
                displayName = "report.pdf",
                sourceFormat = "PDF",
                pageCount = 1,
                elementCount = 1,
                extractionMethod = "NATIVE_TEXT",
                outputRelativePath = ExtractionStorageLayout.documentRelativePath(documentId),
                completedAtEpochMillis = 100L,
            )
            File(directory, ExtractionStorageLayout.SUMMARY_FILE)
                .writeText(ExtractionSummaryJson.encodeToString(ExtractionSummary.serializer(), summary))
        }
    }

    private fun document(documentId: String): DocumentIr =
        DocumentIrTestFixtures.sampleDocument().copy(
            documentId = documentId,
            title = "Report",
            sourceInfo = DocumentIrTestFixtures.sampleDocument().sourceInfo.copy(
                sourceType = SourceType.PDF,
            ),
            pages = listOf(
                Page(
                    id = "page-1",
                    index = 0,
                    size = PageSize(612.0, 792.0),
                ),
            ),
        )

    private fun registration(sourceId: String, relativePath: String) = SourceRegistration(
        id = sourceId,
        displayName = "report.pdf",
        mimeType = "application/pdf",
        format = SourceFormat.PDF,
        sizeBytes = 3L,
        sha256 = "0".repeat(64),
        importedAtEpochMillis = 10L,
        storageRelativePath = relativePath,
    )

    private class SourceStoreStub(
        private val values: List<SourceRegistration>,
    ) : SourceStore {
        override suspend fun list(): List<SourceRegistration> = values

        override suspend fun find(id: String): SourceRegistration? =
            values.firstOrNull { it.id == id }

        override suspend fun add(registration: SourceRegistration) = Unit
    }
}
