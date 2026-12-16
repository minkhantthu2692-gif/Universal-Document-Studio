package com.universaldocumentstudio.app.domain.review

import com.universaldocumentstudio.app.domain.ir.Confidence
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.EngineProvenance
import com.universaldocumentstudio.app.domain.ir.ProvenanceState
import com.universaldocumentstudio.app.domain.ir.TableCell
import com.universaldocumentstudio.app.domain.ir.TextPayload

/** Reviewed content plus the unresolved/excluded metadata an export must report. */
data class ReviewResult(
    val document: DocumentIr,
    val summary: ReviewSummary,
    val unresolvedItemIds: List<String>,
    val excludedElementIds: Set<String>,
) {
    val isSafeToExportAsReviewed: Boolean get() = summary.isSafeToExportAsReviewed
}

/**
 * Maps Document IR v2 into a reviewable session and applies reviewed decisions back to a copy.
 *
 * Mapping only reads existing content and evidence: it never invents text, confidence or structure.
 * Standalone uncertainty regions become pseudo-items with no content field so they can be acknowledged
 * without changing the document. Reclassification is limited to payload-compatible text roles.
 */
object DocumentIrReviewer {
    const val REGION_CONTAINER: String = "review:regions"

    const val FIELD_TEXT: String = "text"
    const val FIELD_LATEX: String = "latex"
    const val FIELD_PLAIN_TEXT: String = "plain-text"
    const val FIELD_ALT_TEXT: String = "alt-text"
    const val FIELD_TITLE: String = "title"
    const val FIELD_ANNOTATION_TEXT: String = "annotation-text"

    private val CELL_FIELD = Regex("^cell-(\\d+)-(\\d+)$")

    fun regionItemId(regionId: String): String = "@region/$regionId"

    fun createSession(
        document: DocumentIr,
        timestampEpochMillis: Long,
        sessionId: String = document.documentId,
    ): ReviewSession {
        val regionsByElement = document.uncertaintyRegions
            .mapNotNull { region -> region.elementId?.let { it to region.id } }
            .groupBy({ it.first }, { it.second })
        val elementIds = buildSet {
            document.sections.forEach { section -> section.elements.forEach { add(it.id) } }
            document.pages.forEach { page -> page.elements.forEach { add(it.id) } }
        }
        val items = mutableListOf<ReviewItem>()

        document.sections.forEach { section ->
            section.elements.forEachIndexed { index, element ->
                items += itemFor(
                    element = element,
                    containerId = section.id,
                    pageIndex = element.sourceMapping?.pageIndex ?: 0,
                    order = index,
                    uncertaintyRegionIds = regionsByElement[element.id].orEmpty(),
                )
            }
        }
        document.pages.forEach { page ->
            page.elements.forEachIndexed { index, element ->
                items += itemFor(
                    element = element,
                    containerId = page.id,
                    pageIndex = page.index,
                    order = index,
                    uncertaintyRegionIds = regionsByElement[element.id].orEmpty(),
                )
            }
        }

        document.uncertaintyRegions.forEachIndexed { index, region ->
            val linkedElement = region.elementId
            if (linkedElement == null || linkedElement !in elementIds) {
                items += ReviewItem(
                    id = regionItemId(region.id),
                    containerId = REGION_CONTAINER,
                    pageIndex = region.sourceMapping?.pageIndex ?: 0,
                    elementType = ElementType.UNKNOWN,
                    label = region.note?.takeIf { it.isNotBlank() } ?: region.id,
                    provenance = region.provenance,
                    elementConfidence = region.confidence,
                    bounds = region.sourceMapping?.bounds,
                    sourceMapping = region.sourceMapping,
                    order = index,
                )
            }
        }

        return ReviewSession(
            sessionId = sessionId,
            documentId = document.documentId,
            documentTitle = document.title,
            createdAtEpochMillis = timestampEpochMillis,
            updatedAtEpochMillis = timestampEpochMillis,
            items = items,
        )
    }

    fun apply(session: ReviewSession, document: DocumentIr): ReviewResult {
        val items = session.items.associateBy { it.id }
        val excluded = mutableSetOf<String>()

        fun applyAll(elements: List<DocumentElement>): List<DocumentElement> = elements.map { element ->
            val item = items[element.id]
            if (item == null) {
                element
            } else {
                if (item.excludedFromExport) excluded += element.id
                applyItem(element, item)
            }
        }

        val updated = document.copy(
            sections = document.sections.map { section ->
                section.copy(elements = applyAll(section.elements))
            },
            pages = document.pages.map { page ->
                page.copy(elements = applyAll(page.elements))
            },
        )
        val summary = session.summary()
        return ReviewResult(
            document = updated,
            summary = summary,
            unresolvedItemIds = session.filtered(ReviewFilter.NEEDS_REVIEW).map { it.id },
            excludedElementIds = excluded,
        )
    }

    private fun itemFor(
        element: DocumentElement,
        containerId: String,
        pageIndex: Int,
        order: Int,
        uncertaintyRegionIds: List<String>,
    ): ReviewItem {
        val fields = fieldsFor(element)
        return ReviewItem(
            id = element.id,
            containerId = containerId,
            pageIndex = pageIndex,
            elementType = element.type,
            label = labelFor(element),
            provenance = element.provenance,
            elementConfidence = element.confidence ?: Confidence.Unknown,
            engine = element.engine ?: EngineProvenance(),
            fields = fields,
            bounds = element.bounds ?: element.sourceMapping?.bounds,
            sourceMapping = element.sourceMapping,
            isCritical = fields.any { it.isCritical },
            order = order,
            uncertaintyRegionIds = uncertaintyRegionIds,
        )
    }

    private fun fieldsFor(element: DocumentElement): List<ReviewField> {
        val elementConfidence = element.confidence ?: Confidence.Unknown
        fun confidenceFor(fieldId: String): Confidence =
            element.fieldConfidences.firstOrNull { it.fieldId == fieldId }?.confidence
                ?: elementConfidence

        fun criticalFor(fieldId: String): Boolean =
            element.fieldConfidences.firstOrNull { it.fieldId == fieldId }?.isCritical == true

        val fields = mutableListOf<ReviewField>()
        element.text?.let { text ->
            fields += ReviewField(
                fieldId = FIELD_TEXT,
                originalValue = text.plainText,
                provenance = element.provenance,
                confidence = confidenceFor(FIELD_TEXT),
                isCritical = criticalFor(FIELD_TEXT),
                sourceMapping = element.sourceMapping,
            )
        }
        element.table?.let { table ->
            table.rows.forEachIndexed { rowIndex, row ->
                row.cells.forEachIndexed { columnIndex, cell ->
                    val fieldId = "cell-$rowIndex-$columnIndex"
                    fields += ReviewField(
                        fieldId = fieldId,
                        originalValue = cell.text?.plainText.orEmpty(),
                        provenance = element.provenance,
                        confidence = cell.confidence ?: confidenceFor(fieldId),
                        isCritical = row.isHeader || criticalFor(fieldId),
                        sourceMapping = cell.sourceMapping,
                    )
                }
            }
        }
        element.equation?.let { equation ->
            fields += ReviewField(
                fieldId = FIELD_LATEX,
                originalValue = equation.latex.orEmpty(),
                provenance = element.provenance,
                confidence = equation.confidence ?: confidenceFor(FIELD_LATEX),
                isCritical = true,
                sourceMapping = element.sourceMapping,
            )
            equation.plainText?.let { plainText ->
                fields += ReviewField(
                    fieldId = FIELD_PLAIN_TEXT,
                    originalValue = plainText,
                    provenance = element.provenance,
                    confidence = confidenceFor(FIELD_PLAIN_TEXT),
                    sourceMapping = element.sourceMapping,
                )
            }
        }
        element.image?.altText?.let { altText ->
            fields += ReviewField(
                fieldId = FIELD_ALT_TEXT,
                originalValue = altText,
                provenance = element.provenance,
                confidence = confidenceFor(FIELD_ALT_TEXT),
                sourceMapping = element.sourceMapping,
            )
        }
        element.figure?.altText?.let { altText ->
            fields += ReviewField(
                fieldId = FIELD_ALT_TEXT,
                originalValue = altText,
                provenance = element.provenance,
                confidence = confidenceFor(FIELD_ALT_TEXT),
                sourceMapping = element.sourceMapping,
            )
        }
        element.chart?.title?.let { title ->
            fields += ReviewField(
                fieldId = FIELD_TITLE,
                originalValue = title,
                provenance = element.provenance,
                confidence = confidenceFor(FIELD_TITLE),
                sourceMapping = element.sourceMapping,
            )
        }
        element.annotation?.let { annotation ->
            fields += ReviewField(
                fieldId = FIELD_ANNOTATION_TEXT,
                originalValue = annotation.text,
                provenance = element.provenance,
                confidence = confidenceFor(FIELD_ANNOTATION_TEXT),
                sourceMapping = element.sourceMapping,
            )
        }
        return fields
    }

    private fun labelFor(element: DocumentElement): String {
        val typeLabel = element.type.name.lowercase().replace('_', ' ')
        val preview = element.text?.plainText
            ?.trim()
            ?.replace(Regex("\\s+"), " ")
            ?.take(80)
            .orEmpty()
        return if (preview.isEmpty()) typeLabel else "$typeLabel: $preview"
    }

    private fun applyItem(element: DocumentElement, item: ReviewItem): DocumentElement {
        var result = element.copy(type = item.elementType, order = item.order)
        val missing = item.status == ReviewStatus.INTENTIONALLY_MISSING ||
            item.provenance == ProvenanceState.MISSING
        result = if (missing) clearContent(result) else applyFields(result, item)
        val provenance = when {
            missing -> ProvenanceState.MISSING
            item.provenance == ProvenanceState.USER_CORRECTED -> ProvenanceState.USER_CORRECTED
            else -> element.provenance
        }
        return result.copy(provenance = provenance)
    }

    private fun applyFields(
        element: DocumentElement,
        item: ReviewItem,
    ): DocumentElement {
        var result = element
        item.fields.forEach { field ->
            if (field.currentValue != field.originalValue) {
                result = applyField(result, field)
            }
        }
        return result
    }

    private fun applyField(element: DocumentElement, field: ReviewField): DocumentElement {
        val value = field.currentValue
        return when {
            field.fieldId == FIELD_TEXT ->
                element.text?.let { element.copy(text = it.copy(plainText = value)) } ?: element

            field.fieldId == FIELD_LATEX ->
                element.equation?.let {
                    element.copy(equation = it.copy(latex = value.ifBlank { null }))
                } ?: element

            field.fieldId == FIELD_PLAIN_TEXT ->
                element.equation?.let {
                    element.copy(equation = it.copy(plainText = value))
                } ?: element

            field.fieldId == FIELD_ALT_TEXT -> when {
                element.image != null -> element.copy(image = element.image.copy(altText = value))
                element.figure != null -> element.copy(figure = element.figure.copy(altText = value))
                else -> element
            }

            field.fieldId == FIELD_TITLE ->
                element.chart?.let { element.copy(chart = it.copy(title = value)) } ?: element

            field.fieldId == FIELD_ANNOTATION_TEXT ->
                element.annotation?.let {
                    element.copy(annotation = it.copy(text = value))
                } ?: element

            else -> applyCellField(element, field.fieldId, value)
        }
    }

    private fun applyCellField(
        element: DocumentElement,
        fieldId: String,
        value: String,
    ): DocumentElement {
        val match = CELL_FIELD.matchEntire(fieldId) ?: return element
        val rowIndex = match.groupValues[1].toIntOrNull() ?: return element
        val columnIndex = match.groupValues[2].toIntOrNull() ?: return element

        val table = element.table ?: return element
        val row = table.rows.getOrNull(rowIndex) ?: return element
        val cell = row.cells.getOrNull(columnIndex) ?: return element
        val updatedCell = cell.withText(value)
        val updatedRows = table.rows.toMutableList().also { rows ->
            val cells = row.cells.toMutableList().also { it[columnIndex] = updatedCell }
            rows[rowIndex] = row.copy(cells = cells)
        }
        return element.copy(table = table.copy(rows = updatedRows))
    }

    private fun TableCell.withText(value: String): TableCell =
        copy(text = (text ?: TextPayload()).copy(plainText = value))

    private fun clearContent(element: DocumentElement): DocumentElement = element.copy(
        text = element.text?.copy(plainText = "", rawText = null),
        list = element.list?.copy(items = emptyList()),
        image = element.image?.copy(altText = null, title = null),
        figure = element.figure?.copy(caption = null, altText = null),
        table = element.table?.let { table ->
            table.copy(
                caption = null,
                rows = table.rows.map { row ->
                    row.copy(cells = row.cells.map { it.copy(text = null) })
                },
            )
        },
        chart = element.chart?.copy(title = null),
        equation = element.equation?.copy(latex = null, mathMl = null, plainText = null),
        annotation = element.annotation?.copy(text = ""),
    )
}
