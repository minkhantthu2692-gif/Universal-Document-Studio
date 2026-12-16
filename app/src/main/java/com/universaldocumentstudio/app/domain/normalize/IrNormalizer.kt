package com.universaldocumentstudio.app.domain.normalize

import com.universaldocumentstudio.app.domain.ir.Confidence
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.DocumentIrValidator
import com.universaldocumentstudio.app.domain.ir.IrValidationIssue
import com.universaldocumentstudio.app.domain.ir.Page
import com.universaldocumentstudio.app.domain.ir.Section

/**
 * Deterministic Document IR normalization.
 *
 * The normalizer only changes container ordering metadata: sections and elements are stable-sorted
 * by their existing `order` (then source order) and receive contiguous zero-based orders. Content,
 * IDs, payloads, bounds, source mappings, provenance, confidence, extensions and revisions are
 * copied unchanged. Structural input issues fail closed instead of being guessed away.
 */
object IrNormalizer {

    fun normalize(
        document: DocumentIr,
        sourceKind: NormalizationSourceKind = NormalizationSourceKind.DOCUMENT_IR,
        extraDiagnostics: List<NormalizationDiagnostic> = emptyList(),
    ): NormalizationOutcome {
        val inputIssues = DocumentIrValidator.validate(document).toMutableList()
        val duplicatePageIndexes = document.pages.groupBy { it.index }.filterValues { it.size > 1 }.keys
        if (duplicatePageIndexes.isNotEmpty()) {
            inputIssues += IrValidationIssue(
                path = "pages",
                message = "Page indices must be unique: ${duplicatePageIndexes.sorted()}",
            )
        }
        if (inputIssues.isNotEmpty()) {
            return NormalizationOutcome.Failure(
                reason = NormalizationFailureReason.INVALID_INPUT,
                detail = "Source document has structural issues",
                issues = inputIssues,
            )
        }

        val adjustments = mutableListOf<NormalizationAdjustment>()
        val sections = normalizeSections(document.sections, adjustments)
        val pages = document.pages
            .withIndex()
            .sortedWith(compareBy({ it.value.index }, { it.index }))
            .map { indexed ->
                val page = indexed.value
                page.copy(elements = normalizeElements(page.elements, "pages/${page.id}", adjustments))
            }
        val normalized = document.copy(sections = sections, pages = pages)

        val outputIssues = DocumentIrValidator.validate(normalized)
        if (outputIssues.isNotEmpty()) {
            return NormalizationOutcome.Failure(
                reason = NormalizationFailureReason.INVALID_OUTPUT,
                detail = "Normalized document failed validation",
                issues = outputIssues,
            )
        }

        val diagnostics = extraDiagnostics.toMutableList()
        val mappingEntries = buildMappingEntries(normalized)
        val pageIndexes = normalized.pages.map { it.index }.toSet()
        mappingEntries.forEach { entry ->
            val pageIndex = entry.mapping.pageIndex ?: return@forEach
            if (pageIndex !in pageIndexes) {
                diagnostics += NormalizationDiagnostic(
                    code = NormalizationDiagnosticCode.SOURCE_MAPPING_PAGE_UNKNOWN,
                    message = "Source mapping references page index $pageIndex, which is not in the document",
                    pageIndex = pageIndex,
                    elementId = entry.ownerId.takeIf { entry.ownerKind == MappingOwnerKind.ELEMENT },
                )
            }
        }

        val allElements = normalized.sections.flatMap { it.elements } + normalized.pages.flatMap { it.elements }
        val unmappedElementIds = allElements.filter { it.sourceMapping == null }.map { it.id }.sorted()
        val report = NormalizationReport(
            sourceKind = sourceKind,
            documentId = normalized.documentId,
            sectionCount = normalized.sections.size,
            pageCount = normalized.pages.size,
            elementCount = allElements.size,
            mappedElementCount = allElements.count { it.sourceMapping != null },
            unmappedElementIds = unmappedElementIds,
            elementsWithoutBounds = allElements.count { it.bounds == null },
            elementsWithoutKnownConfidence = allElements.count { element ->
                element.confidence == null || !element.confidence.isKnown
            },
            adjustments = adjustments.toList(),
            diagnostics = diagnostics.toList(),
            sourceMappingIndex = SourceMappingIndex(mappingEntries),
        )
        return NormalizationOutcome.Success(normalized, report)
    }

    private fun normalizeSections(
        sections: List<Section>,
        adjustments: MutableList<NormalizationAdjustment>,
    ): List<Section> {
        val ordered = sections.withIndex().sortedWith(
            compareBy({ it.value.order }, { it.index }),
        )
        return ordered.mapIndexed { newOrder, indexed ->
            val section = indexed.value
            if (section.order != newOrder) {
                adjustments += NormalizationAdjustment(
                    path = "sections/${section.id}",
                    field = "order",
                    from = section.order.toString(),
                    to = newOrder.toString(),
                )
            }
            section.copy(
                order = newOrder,
                elements = normalizeElements(
                    section.elements,
                    "sections/${section.id}",
                    adjustments,
                ),
            )
        }
    }

    private fun normalizeElements(
        elements: List<DocumentElement>,
        containerPath: String,
        adjustments: MutableList<NormalizationAdjustment>,
    ): List<DocumentElement> {
        val ordered = elements.withIndex().sortedWith(
            compareBy({ it.value.order }, { it.index }),
        )
        return ordered.mapIndexed { newOrder, indexed ->
            val element = indexed.value
            if (element.order != newOrder) {
                adjustments += NormalizationAdjustment(
                    path = "$containerPath/${element.id}",
                    field = "order",
                    from = element.order.toString(),
                    to = newOrder.toString(),
                )
            }
            if (element.order == newOrder) element else element.copy(order = newOrder)
        }
    }

    private fun buildMappingEntries(document: DocumentIr): List<SourceMappingEntry> = buildList {
        (document.sections.flatMap { it.elements } + document.pages.flatMap { it.elements }).forEach { element ->
            element.sourceMapping?.let { mapping ->
                add(SourceMappingEntry(element.id, MappingOwnerKind.ELEMENT, mapping))
            }
        }
        document.uncertaintyRegions.forEach { region ->
            region.sourceMapping?.let { mapping ->
                add(SourceMappingEntry(region.id, MappingOwnerKind.UNCERTAINTY_REGION, mapping))
            }
        }
    }
}
