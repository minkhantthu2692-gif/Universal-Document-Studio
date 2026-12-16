package com.universaldocumentstudio.app.domain.ir

/**
 * A single structural problem found in a decoded document.
 */
data class IrValidationIssue(
    val path: String,
    val message: String,
)

/**
 * Structural validation for producers and tests.
 *
 * This deliberately does not enforce visual or semantic correctness. It catches broken references,
 * duplicate IDs and payload/type mismatches that typed decoding alone cannot detect in the flat
 * node model.
 */
object DocumentIrValidator {
    fun validate(document: DocumentIr): List<IrValidationIssue> {
        val issues = mutableListOf<IrValidationIssue>()

        if (document.schemaVersion != IR_SCHEMA_VERSION) {
            issues += IrValidationIssue(
                path = "schemaVersion",
                message = "Expected $IR_SCHEMA_VERSION but was ${document.schemaVersion}",
            )
        }

        val containerIds = mutableSetOf<String>()
        document.sections.forEach { section ->
            if (!containerIds.add(section.id)) {
                issues += IrValidationIssue("sections[${section.id}]", "Duplicate section id")
            }
            if (section.order < 0) {
                issues += IrValidationIssue("sections[${section.id}].order", "Order must be >= 0")
            }
        }
        document.pages.forEach { page ->
            if (!containerIds.add(page.id)) {
                issues += IrValidationIssue("pages[${page.id}]", "Duplicate page id")
            }
            if (page.index < 0) {
                issues += IrValidationIssue("pages[${page.id}].index", "Index must be >= 0")
            }
            if (page.size.width <= 0.0 || page.size.height <= 0.0) {
                issues += IrValidationIssue("pages[${page.id}].size", "Page size must be positive")
            }
        }

        val elements = document.sections.flatMap { it.elements } + document.pages.flatMap { it.elements }
        val elementIds = mutableSetOf<String>()
        elements.forEach { element ->
            if (!elementIds.add(element.id)) {
                issues += IrValidationIssue("elements[${element.id}]", "Duplicate element id")
            }
            if (element.order < 0) {
                issues += IrValidationIssue("elements[${element.id}].order", "Order must be >= 0")
            }
            element.bounds?.let { bounds ->
                if (bounds.width < 0.0 || bounds.height < 0.0) {
                    issues += IrValidationIssue(
                        "elements[${element.id}].bounds",
                        "Bounds width and height must be >= 0",
                    )
                }
            }
            val fieldIds = mutableSetOf<String>()
            element.fieldConfidences.forEach { field ->
                if (field.fieldId.isBlank()) {
                    issues += IrValidationIssue(
                        "elements[${element.id}].fieldConfidences",
                        "Field confidence id must not be blank",
                    )
                } else if (!fieldIds.add(field.fieldId)) {
                    issues += IrValidationIssue(
                        "elements[${element.id}].fieldConfidences[${field.fieldId}]",
                        "Duplicate field confidence id",
                    )
                }
            }
            if (element.provenance == ProvenanceState.MISSING) {
                val text = element.text
                if (text != null && (text.plainText.isNotEmpty() || !text.rawText.isNullOrEmpty())) {
                    issues += IrValidationIssue(
                        "elements[${element.id}].provenance",
                        "Missing content must not carry text",
                    )
                }
            }
            payloadProblem(element)?.let { message ->
                issues += IrValidationIssue("elements[${element.id}]", message)
            }
        }

        val knownIds = containerIds + elementIds
        elements.forEach { element ->
            element.parentId?.let { parentId ->
                if (parentId !in knownIds) {
                    issues += IrValidationIssue(
                        "elements[${element.id}].parentId",
                        "Unknown parent '$parentId'",
                    )
                }
            }
        }

        val assetIds = document.assets.map { it.id }
        if (assetIds.size != assetIds.toSet().size) {
            issues += IrValidationIssue("assets", "Duplicate asset id")
        }
        val knownAssets = assetIds.toSet()
        elements.forEach { element ->
            assetReferences(element).forEach { assetId ->
                if (assetId !in knownAssets) {
                    issues += IrValidationIssue(
                        "elements[${element.id}]",
                        "Unknown asset reference '$assetId'",
                    )
                }
            }
        }

        val regionIds = mutableSetOf<String>()
        document.uncertaintyRegions.forEach { region ->
            if (!regionIds.add(region.id)) {
                issues += IrValidationIssue(
                    "uncertaintyRegions[${region.id}]",
                    "Duplicate uncertainty region id",
                )
            }
            region.elementId?.let { elementId ->
                if (elementId !in elementIds) {
                    issues += IrValidationIssue(
                        "uncertaintyRegions[${region.id}].elementId",
                        "Unknown element '$elementId'",
                    )
                }
            }
            region.sourceMapping?.bounds?.let { bounds ->
                if (bounds.width < 0.0 || bounds.height < 0.0) {
                    issues += IrValidationIssue(
                        "uncertaintyRegions[${region.id}].bounds",
                        "Bounds width and height must be >= 0",
                    )
                }
            }
        }

        return issues
    }

    private fun payloadProblem(element: DocumentElement): String? = when (element.type) {
        ElementType.PARAGRAPH,
        ElementType.HEADING,
        ElementType.HEADER,
        ElementType.FOOTER,
        ElementType.FOOTNOTE,
        -> if (element.text == null) "Text element requires a text payload" else null

        ElementType.LIST -> if (element.list == null) "List element requires a list payload" else null
        ElementType.IMAGE -> if (element.image == null) "Image element requires an image payload" else null
        ElementType.FIGURE -> if (element.figure == null) "Figure element requires a figure payload" else null
        ElementType.SHAPE -> if (element.shape == null) "Shape element requires a shape payload" else null
        ElementType.CONNECTOR -> if (element.connector == null) "Connector element requires a connector payload" else null
        ElementType.GROUP -> if (element.group == null) "Group element requires a group payload" else null
        ElementType.TABLE -> if (element.table == null) "Table element requires a table payload" else null
        ElementType.CHART -> if (element.chart == null) "Chart element requires a chart payload" else null
        ElementType.EQUATION -> if (element.equation == null) "Equation element requires an equation payload" else null
        ElementType.COMMENT,
        ElementType.HIGHLIGHT,
        ElementType.NOTE,
        -> if (element.annotation == null) "Annotation element requires an annotation payload" else null

        ElementType.UNKNOWN -> null
    }

    private fun assetReferences(element: DocumentElement): List<String> = buildList {
        element.image?.let { add(it.assetId) }
        element.figure?.let { add(it.assetId) }
        element.equation?.sourceAssetId?.let { add(it) }
        element.chart?.series?.forEach { series -> series.sourceAssetId?.let { add(it) } }
    }
}
