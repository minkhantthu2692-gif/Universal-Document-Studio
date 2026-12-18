package com.universaldocumentstudio.app.domain.export

import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.ElementType

/**
 * Cross-format fidelity outcome for one source element.
 *
 * [CONVERTED] means exported without notices. [APPROXIMATED] means exported with a layout, font,
 * glyph or partial-content notice (for example a dropped hyperlink or flattened group).
 * [PRESERVED_ONLY] means the target format could not represent the element, so it remains in the
 * preserved source/IR and is absent from the exported output. [LOST] means required content could
 * not be exported because its asset/data was missing or exceeded an export limit.
 */
enum class ExportFidelityStatus {
    CONVERTED,
    APPROXIMATED,
    PRESERVED_ONLY,
    LOST,
}

/** One source element with its fidelity status and the notices linked to it. */
data class ExportElementFidelity(
    val elementId: String,
    val elementType: ElementType,
    val status: ExportFidelityStatus,
    val notices: List<ExportNotice> = emptyList(),
)

/**
 * Cross-format summary of an [ExportReport] against the source [DocumentIr].
 *
 * The report only carries element IDs, types, statuses and notice metadata; it never contains
 * document text. [notices] preserves the exporter's original notice order, [documentNotices] holds
 * notices that are document-level or reference an element ID not present in the source, and
 * [noticeCounts] summarizes all notices by kind.
 */
data class ExportFidelityReport(
    val format: ExportFormat,
    val pageCount: Int,
    val outputByteCount: Int,
    val outputValidated: Boolean,
    val totalElementCount: Int,
    val exportedElementCount: Int,
    val sourceElementCounts: Map<ElementType, Int>,
    val elementStatuses: List<ExportElementFidelity>,
    val documentNotices: List<ExportNotice>,
    val notices: List<ExportNotice>,
) {
    val statusCounts: Map<ExportFidelityStatus, Int>
        get() = ExportFidelityStatus.entries.associateWith { status ->
            elementStatuses.count { it.status == status }
        }

    val statusCountsByType: Map<ElementType, Map<ExportFidelityStatus, Int>>
        get() = elementStatuses.groupBy { it.elementType }.mapValues { (_, elements) ->
            ExportFidelityStatus.entries.associateWith { status ->
                elements.count { it.status == status }
            }
        }

    val noticeCounts: Map<ExportNoticeKind, Int>
        get() = notices.groupingBy { it.kind }.eachCount()

    val unsupportedElementCount: Int
        get() = (statusCounts[ExportFidelityStatus.PRESERVED_ONLY] ?: 0) +
            (statusCounts[ExportFidelityStatus.LOST] ?: 0)

    /** True only when the output was verified and every source element converted without notices. */
    val isLossless: Boolean
        get() = outputValidated &&
            outputByteCount > 0 &&
            documentNotices.isEmpty() &&
            elementStatuses.all { it.status == ExportFidelityStatus.CONVERTED }
}

/** Builds a cross-format [ExportFidelityReport] from a source document and an exporter report. */
object ExportFidelityReporter {
    private val blockingNoticeKinds = setOf(
        ExportNoticeKind.UNSUPPORTED_ELEMENT,
        ExportNoticeKind.UNSUPPORTED_SHAPE,
        ExportNoticeKind.UNSUPPORTED_CHART,
        ExportNoticeKind.UNSUPPORTED_ANNOTATION,
        ExportNoticeKind.MISSING_ASSET,
        ExportNoticeKind.ASSET_LIMIT_EXCEEDED,
    )

    private val lostNoticeKinds = setOf(
        ExportNoticeKind.MISSING_ASSET,
        ExportNoticeKind.ASSET_LIMIT_EXCEEDED,
    )

    fun build(document: DocumentIr, report: ExportReport): ExportFidelityReport {
        val sourceElements = sourceElements(document)
        val sourceCounts = sourceElements.groupingBy { it.type }.eachCount()
        val noticesByElementId = report.notices
            .mapNotNull { notice -> notice.elementId?.let { it to notice } }
            .groupBy({ it.first }, { it.second })
        val matchedElementIds = mutableSetOf<String>()
        val statuses = sourceElements.map { element ->
            val elementNotices = noticesByElementId[element.id].orEmpty()
            if (elementNotices.isNotEmpty()) matchedElementIds += element.id
            ExportElementFidelity(
                elementId = element.id,
                elementType = element.type,
                status = statusFor(element, elementNotices, report.exportedElementCounts),
                notices = elementNotices,
            )
        }
        val documentNotices = report.notices.filter { notice ->
            val elementId = notice.elementId
            elementId == null || elementId !in matchedElementIds
        }
        return ExportFidelityReport(
            format = report.format,
            pageCount = report.pageCount,
            outputByteCount = report.outputByteCount,
            outputValidated = report.outputValidated,
            totalElementCount = sourceElements.size,
            exportedElementCount = report.exportedElementCount,
            sourceElementCounts = sourceCounts,
            elementStatuses = statuses,
            documentNotices = documentNotices,
            notices = report.notices.toList(),
        )
    }

    private fun statusFor(
        element: DocumentElement,
        notices: List<ExportNotice>,
        exportedElementCounts: Map<ElementType, Int>,
    ): ExportFidelityStatus {
        val hasBlockingNotice = notices.any { it.kind in blockingNoticeKinds }
        val exportedOfType = exportedElementCounts[element.type] ?: 0
        val wasExported = !hasBlockingNotice && exportedOfType > 0
        return when {
            !wasExported -> when {
                notices.any { it.kind in lostNoticeKinds } -> ExportFidelityStatus.LOST
                notices.isEmpty() -> ExportFidelityStatus.LOST
                else -> ExportFidelityStatus.PRESERVED_ONLY
            }

            notices.isEmpty() -> ExportFidelityStatus.CONVERTED
            else -> ExportFidelityStatus.APPROXIMATED
        }
    }

    private fun sourceElements(document: DocumentIr): List<DocumentElement> {
        val seen = mutableSetOf<String>()
        val result = mutableListOf<DocumentElement>()
        document.pages.forEach { page ->
            page.elements.forEach { element ->
                if (seen.add(element.id)) result.add(element)
            }
        }
        document.sections.forEach { section ->
            section.elements.forEach { element ->
                if (seen.add(element.id)) result.add(element)
            }
        }
        return result
    }
}

/** Returns the P4.5 cross-format fidelity report for this export result and source document. */
fun ExportReport.fidelityReport(document: DocumentIr): ExportFidelityReport =
    ExportFidelityReporter.build(document, this)

/**
 * Deterministic, dependency-free text formatter for an [ExportFidelityReport].
 *
 * The formatted output contains IDs, enums, counts and notice details only; it intentionally never
 * reads document content or titles.
 */
object ExportFidelityTextFormatter {
    fun format(report: ExportFidelityReport): String = buildString {
        val counts = report.statusCounts
        appendLine("Export fidelity report")
        appendLine("Format: ${report.format}")
        appendLine(
            "Output: ${report.outputByteCount} bytes (" +
                (if (report.outputValidated) "verified" else "not verified") + ")",
        )
        appendLine("Pages: ${report.pageCount}")
        appendLine("Elements: ${report.totalElementCount} source, ${report.exportedElementCount} reported exported")
        appendLine("Fidelity: ${if (report.isLossless) "lossless" else "conversion loss reported"}")
        appendLine(
            "Statuses: converted=${counts[ExportFidelityStatus.CONVERTED] ?: 0}, " +
                "approximated=${counts[ExportFidelityStatus.APPROXIMATED] ?: 0}, " +
                "preservedOnly=${counts[ExportFidelityStatus.PRESERVED_ONLY] ?: 0}, " +
                "lost=${counts[ExportFidelityStatus.LOST] ?: 0}",
        )
        if (report.sourceElementCounts.isNotEmpty()) {
            appendLine("Source elements by type:")
            report.sourceElementCounts.entries.sortedBy { it.key.ordinal }.forEach { (type, count) ->
                appendLine("- $type: $count")
            }
        }
        appendLine("Notices: ${report.notices.size}")
        if (report.noticeCounts.isNotEmpty()) {
            appendLine("Notice kinds:")
            report.noticeCounts.entries.sortedBy { it.key.ordinal }.forEach { (kind, count) ->
                appendLine("- $kind: $count")
            }
        }
        if (report.elementStatuses.isNotEmpty()) {
            appendLine("Elements:")
            report.elementStatuses.forEach { element ->
                appendLine("- ${element.elementId} (${element.elementType}): ${element.status}")
                element.notices.forEach { notice ->
                    appendLine("  - ${elementNoticeSummary(notice)}")
                }
            }
        }
        if (report.documentNotices.isNotEmpty()) {
            appendLine("Document notices:")
            report.documentNotices.forEach { notice ->
                appendLine("- ${documentNoticeSummary(notice)}")
            }
        }
    }.trimEnd() + "\n"

    private fun elementNoticeSummary(notice: ExportNotice): String = buildString {
        append(notice.kind)
        notice.detail?.let { append(": ").append(it) }
    }

    private fun documentNoticeSummary(notice: ExportNotice): String = buildString {
        append(notice.kind)
        notice.elementId?.let { append(" [element=").append(it).append(']') }
        notice.detail?.let { append(": ").append(it) }
    }
}
