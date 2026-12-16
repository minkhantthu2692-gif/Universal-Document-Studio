package com.universaldocumentstudio.app.domain.normalize

import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.ExtractionMethod
import com.universaldocumentstudio.app.domain.ir.IrValidationIssue
import com.universaldocumentstudio.app.domain.ir.RevisionInfo
import com.universaldocumentstudio.app.domain.ir.SourceInfo
import com.universaldocumentstudio.app.domain.ir.SourceKind
import com.universaldocumentstudio.app.domain.ir.SourceMapping

/** Caller-supplied identity for a normalized document. Source content is never invented here. */
data class DocumentIdentity(
    val documentId: String,
    val title: String,
    val sourceInfo: SourceInfo,
    val revisionInfo: RevisionInfo,
) {
    init {
        require(documentId.isNotBlank()) { "documentId must not be blank" }
        require(revisionInfo.revisionId.isNotBlank()) { "revisionId must not be blank" }
    }
}

/** Which extraction boundary produced the normalized IR. */
enum class NormalizationSourceKind {
    PDF_TEXT,
    PRINTED_OCR,
    LAYOUT_ANALYSIS,
    DOCUMENT_IR,
}

enum class NormalizationFailureReason {
    INVALID_INPUT,
    INVALID_OUTPUT,
}

enum class NormalizationDiagnosticCode {
    /** The source extraction omitted pages because a page limit was reached. */
    PDF_PAGES_NOT_EXTRACTED,

    /** One source page was cut off because a line limit was reached. */
    PDF_PAGE_TRUNCATED,

    /** A retained source mapping points at a page index that is not present in the IR. */
    SOURCE_MAPPING_PAGE_UNKNOWN,
}

/** Informational normalization evidence. Diagnostics never carry document text. */
data class NormalizationDiagnostic(
    val code: NormalizationDiagnosticCode,
    val message: String,
    val pageIndex: Int? = null,
    val elementId: String? = null,
)

/** One deterministic ordering adjustment made by the IR normalizer. */
data class NormalizationAdjustment(
    val path: String,
    val field: String,
    val from: String,
    val to: String,
)

enum class MappingOwnerKind {
    ELEMENT,
    UNCERTAINTY_REGION,
}

data class SourceMappingEntry(
    val ownerId: String,
    val ownerKind: MappingOwnerKind,
    val mapping: SourceMapping,
)

/**
 * Read-only index over retained source mappings.
 *
 * The index only references mappings already present in the document. It never fabricates a
 * mapping for content that does not carry one.
 */
class SourceMappingIndex(entries: List<SourceMappingEntry>) {
    val entries: List<SourceMappingEntry> = entries.sortedWith(
        compareBy({ it.ownerKind.name }, { it.ownerId }),
    )

    fun byOwner(ownerId: String): List<SourceMappingEntry> =
        entries.filter { it.ownerId == ownerId }

    fun onPage(pageIndex: Int): List<SourceMappingEntry> =
        entries.filter { it.mapping.pageIndex == pageIndex }

    fun byMethod(method: ExtractionMethod): List<SourceMappingEntry> =
        entries.filter { it.mapping.extractionMethod == method }

    fun bySourceKind(kind: SourceKind): List<SourceMappingEntry> =
        entries.filter { it.mapping.sourceKind == kind }

    fun byPackagePart(packagePart: String): List<SourceMappingEntry> =
        entries.filter { it.mapping.packagePart == packagePart }
}

data class NormalizationReport(
    val sourceKind: NormalizationSourceKind,
    val documentId: String,
    val sectionCount: Int,
    val pageCount: Int,
    val elementCount: Int,
    val mappedElementCount: Int,
    val unmappedElementIds: List<String>,
    val elementsWithoutBounds: Int,
    val elementsWithoutKnownConfidence: Int,
    val adjustments: List<NormalizationAdjustment>,
    val diagnostics: List<NormalizationDiagnostic>,
    val sourceMappingIndex: SourceMappingIndex,
)

sealed interface NormalizationOutcome {
    data class Success(
        val document: DocumentIr,
        val report: NormalizationReport,
    ) : NormalizationOutcome

    data class Failure(
        val reason: NormalizationFailureReason,
        val detail: String,
        val issues: List<IrValidationIssue> = emptyList(),
    ) : NormalizationOutcome
}
