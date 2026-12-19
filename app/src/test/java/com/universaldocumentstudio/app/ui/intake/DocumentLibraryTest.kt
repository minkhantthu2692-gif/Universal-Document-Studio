package com.universaldocumentstudio.app.ui.intake

import com.universaldocumentstudio.app.domain.intake.SourceFormat
import com.universaldocumentstudio.app.domain.intake.SourceRegistration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentLibraryTest {

    @Test
    fun `blank query returns every document newest first with id tie-break`() {
        val documents = listOf(
            document("old", "Old.pdf", SourceFormat.PDF, importedAt = 1_000L),
            document("tie-b", "Tie B.pdf", SourceFormat.PDF, importedAt = 3_000L),
            document("tie-a", "Tie A.pdf", SourceFormat.PDF, importedAt = 3_000L),
            document("new", "New.pdf", SourceFormat.PDF, importedAt = 4_000L),
        )

        assertEquals(
            listOf("new", "tie-a", "tie-b", "old"),
            filterAndSortDocuments(documents, "   ").map { it.id },
        )
    }

    @Test
    fun `search trims and matches display name case-insensitively`() {
        val documents = listOf(
            document("a", "Quarterly Report.pdf", SourceFormat.PDF),
            document("b", "Meeting Notes.docx", SourceFormat.DOCX),
            document("c", "report-summary.txt", SourceFormat.TEXT),
        )

        assertEquals(
            listOf("a", "c"),
            filterAndSortDocuments(documents, "  REPORT ").map { it.id },
        )
    }

    @Test
    fun `search without a match returns empty list`() {
        val documents = listOf(document("a", "Report.pdf", SourceFormat.PDF))

        assertTrue(filterAndSortDocuments(documents, "invoice").isEmpty())
    }

    @Test
    fun `format filters match only their document formats`() {
        val documents = listOf(
            document("pdf", "A.pdf", SourceFormat.PDF),
            document("docx", "B.docx", SourceFormat.DOCX),
            document("pptx", "C.pptx", SourceFormat.PPTX),
            document("png", "D.png", SourceFormat.PNG),
            document("jpg", "E.jpg", SourceFormat.JPEG),
            document("webp", "F.webp", SourceFormat.WEBP),
            document("tiff", "G.tiff", SourceFormat.TIFF),
            document("txt", "H.txt", SourceFormat.TEXT),
            document("unknown", "I.bin", SourceFormat.UNKNOWN),
        )

        fun filteredIds(filter: DocumentFormatFilter) =
            filterAndSortDocuments(documents, "", filter, DocumentSort.NAME).map { it.id }

        assertEquals(listOf("pdf"), filteredIds(DocumentFormatFilter.PDF))
        assertEquals(listOf("docx"), filteredIds(DocumentFormatFilter.DOCX))
        assertEquals(listOf("pptx"), filteredIds(DocumentFormatFilter.PPTX))
        assertEquals(listOf("png", "jpg", "webp", "tiff"), filteredIds(DocumentFormatFilter.IMAGE))
        assertEquals(listOf("txt"), filteredIds(DocumentFormatFilter.TEXT))
        assertEquals(documents.map { it.id }, filteredIds(DocumentFormatFilter.ALL))
    }

    @Test
    fun `name sort is case-insensitive and breaks ties by id`() {
        val documents = listOf(
            document("c", "charlie.pdf", SourceFormat.PDF),
            document("b", "Bravo.pdf", SourceFormat.PDF),
            document("tie-b", "alpha.pdf", SourceFormat.PDF),
            document("tie-a", "Alpha.pdf", SourceFormat.PDF),
        )

        assertEquals(
            listOf("tie-a", "tie-b", "b", "c"),
            filterAndSortDocuments(documents, "", sort = DocumentSort.NAME).map { it.id },
        )
    }

    @Test
    fun `size sort is largest first and breaks ties by id`() {
        val documents = listOf(
            document("small", "Small.pdf", SourceFormat.PDF, sizeBytes = 10L),
            document("tie-b", "Tie B.pdf", SourceFormat.PDF, sizeBytes = 50L),
            document("tie-a", "Tie A.pdf", SourceFormat.PDF, sizeBytes = 50L),
            document("large", "Large.pdf", SourceFormat.PDF, sizeBytes = 100L),
        )

        assertEquals(
            listOf("large", "tie-a", "tie-b", "small"),
            filterAndSortDocuments(documents, "", sort = DocumentSort.SIZE).map { it.id },
        )
    }

    @Test
    fun `query and format filter combine before sorting`() {
        val documents = listOf(
            document("pdf-old", "Report old.pdf", SourceFormat.PDF, importedAt = 1_000L),
            document("pdf-new", "Report new.pdf", SourceFormat.PDF, importedAt = 3_000L),
            document("docx", "Report notes.docx", SourceFormat.DOCX, importedAt = 4_000L),
            document("other", "Budget.pdf", SourceFormat.PDF, importedAt = 5_000L),
        )

        assertEquals(
            listOf("pdf-new", "pdf-old"),
            filterAndSortDocuments(
                documents = documents,
                query = "report",
                formatFilter = DocumentFormatFilter.PDF,
                sort = DocumentSort.NEWEST,
            ).map { it.id },
        )
    }

    @Test
    fun `has active filters is false only for blank query and all formats`() {
        assertTrue(
            !FileIntakeUiState().hasActiveFilters,
        )
        assertTrue(FileIntakeUiState(query = "  ").hasActiveFilters.not())
        assertTrue(FileIntakeUiState(query = "report").hasActiveFilters)
        assertTrue(FileIntakeUiState(formatFilter = DocumentFormatFilter.IMAGE).hasActiveFilters)
    }

    @Test
    fun `visible documents applies the query sort and filter to state`() {
        val state = FileIntakeUiState(
            registrations = listOf(
                document("a", "Zeta.pdf", SourceFormat.PDF, sizeBytes = 20L),
                document("b", "Alpha.pdf", SourceFormat.PDF, sizeBytes = 40L),
                document("c", "Alpha.png", SourceFormat.PNG, sizeBytes = 60L),
            ),
            query = "alpha",
            formatFilter = DocumentFormatFilter.PDF,
            sort = DocumentSort.NAME,
        )

        assertEquals(listOf("b"), state.visibleDocuments.map { it.id })
    }

    private fun document(
        id: String,
        name: String,
        format: SourceFormat,
        importedAt: Long = 1_000L,
        sizeBytes: Long = 20L,
    ): SourceRegistration = SourceRegistration(
        id = id,
        displayName = name,
        mimeType = format.canonicalMimeType,
        declaredMimeType = format.canonicalMimeType,
        declaredMimeMatched = true,
        format = format,
        sizeBytes = sizeBytes,
        sha256 = "6b86b273ff34fce19d6b804eff5a3f5747ada4eaa22f1d49c01e52ddb7875b4b",
        importedAtEpochMillis = importedAt,
        storageRelativePath = "$id/original.${format.extension}",
    )
}
