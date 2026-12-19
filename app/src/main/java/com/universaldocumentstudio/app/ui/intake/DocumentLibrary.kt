package com.universaldocumentstudio.app.ui.intake

import com.universaldocumentstudio.app.domain.intake.SourceFormat
import com.universaldocumentstudio.app.domain.intake.SourceRegistration

enum class DocumentSort {
    NEWEST,
    NAME,
    SIZE,
}

enum class DocumentFormatFilter {
    ALL,
    PDF,
    DOCX,
    PPTX,
    IMAGE,
    TEXT,
    ;

    fun matches(format: SourceFormat): Boolean = when (this) {
        ALL -> true
        PDF -> format == SourceFormat.PDF
        DOCX -> format == SourceFormat.DOCX
        PPTX -> format == SourceFormat.PPTX
        IMAGE -> format == SourceFormat.PNG ||
            format == SourceFormat.JPEG ||
            format == SourceFormat.WEBP ||
            format == SourceFormat.TIFF
        TEXT -> format == SourceFormat.TEXT
    }
}

/**
 * Pure search, format-filter and sort over imported source registrations.
 *
 * Only metadata already recorded by the intake repository is used: display name, format,
 * import time and byte size. The user query is trimmed and matched case-insensitively against
 * the display name. Ties fall back to the stable registration id.
 */
fun filterAndSortDocuments(
    documents: List<SourceRegistration>,
    query: String,
    formatFilter: DocumentFormatFilter = DocumentFormatFilter.ALL,
    sort: DocumentSort = DocumentSort.NEWEST,
): List<SourceRegistration> {
    val normalizedQuery = query.trim()
    val filtered = documents.filter { document ->
        formatFilter.matches(document.format) &&
            (normalizedQuery.isEmpty() || document.displayName.contains(normalizedQuery, ignoreCase = true))
    }
    return when (sort) {
        DocumentSort.NEWEST -> filtered.sortedWith(
            compareByDescending<SourceRegistration> { it.importedAtEpochMillis }
                .thenBy { it.id },
        )

        DocumentSort.NAME -> filtered.sortedWith(
            compareBy<SourceRegistration, String>(String.CASE_INSENSITIVE_ORDER) { it.displayName }
                .thenBy { it.id },
        )

        DocumentSort.SIZE -> filtered.sortedWith(
            compareByDescending<SourceRegistration> { it.sizeBytes }
                .thenBy { it.id },
        )
    }
}
