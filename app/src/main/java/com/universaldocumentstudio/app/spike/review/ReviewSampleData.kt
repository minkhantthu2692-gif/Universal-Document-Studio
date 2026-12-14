package com.universaldocumentstudio.app.spike.review

/**
 * Clearly synthetic sample session for the P0.14 review prototype.
 *
 * Every engine name is prefixed with `synthetic-`, all content is invented for the demo, and the
 * reported confidence values are illustrative. They are not output from any engine and must not be
 * read as measured or calibrated confidence. No real document is parsed, rendered or stored.
 */
object ReviewSampleData {

    fun session(): ReviewSession = ReviewSession(
        items = listOf(
            ReviewItem(
                id = "item-title",
                pageIndex = 0,
                kind = ContentKind.HEADING,
                label = "Document title (synthetic)",
                provenance = ProvenanceState.DETECTED,
                elementConfidence = Confidence.Unknown,
                engine = EngineProvenance(
                    engineId = "synthetic-native-text",
                    extractionMethod = ExtractionMethod.NATIVE_TEXT,
                ),
                fields = listOf(
                    ReviewField(
                        fieldId = "text",
                        originalValue = "Quarterly Summary",
                        provenance = ProvenanceState.DETECTED,
                        isCritical = true,
                    ),
                ),
                bounds = SourceRegion(pageIndex = 0, x = 120, y = 90, width = 680, height = 44),
                isCritical = true,
            ),
            ReviewItem(
                id = "item-body",
                pageIndex = 0,
                kind = ContentKind.PARAGRAPH,
                label = "Body paragraph (synthetic OCR)",
                provenance = ProvenanceState.RECOGNIZED,
                elementConfidence = Confidence.Reported(0.42, ConfidenceScale.PROBABILITY_0_1),
                engine = EngineProvenance(
                    engineId = "synthetic-printed-ocr",
                    engineVersion = "0.0-demo",
                    packId = "synthetic-latin",
                    packVersion = "1",
                    preprocessingVariant = "illumination-normalized (synthetic)",
                    extractionMethod = ExtractionMethod.PRINTED_OCR,
                ),
                fields = listOf(
                    ReviewField(
                        fieldId = "text",
                        originalValue = "Total revenue increased by 12% in Q3.",
                        provenance = ProvenanceState.RECOGNIZED,
                        isCritical = true,
                    ),
                ),
                bounds = SourceRegion(pageIndex = 0, x = 120, y = 160, width = 700, height = 60),
                isCritical = true,
            ),
            ReviewItem(
                id = "item-table-cell",
                pageIndex = 0,
                kind = ContentKind.TABLE_CELL,
                label = "Table cell B3 (synthetic, inferred)",
                provenance = ProvenanceState.INFERRED,
                elementConfidence = Confidence.Unknown,
                engine = EngineProvenance(
                    engineId = "synthetic-table-geometry",
                    preprocessingVariant = "none",
                    extractionMethod = ExtractionMethod.INFERENCE,
                ),
                fields = listOf(
                    ReviewField(
                        fieldId = "value",
                        originalValue = "1,250.00",
                        provenance = ProvenanceState.INFERRED,
                        confidence = Confidence.Unknown,
                        isCritical = true,
                    ),
                    ReviewField(
                        fieldId = "structure",
                        originalValue = "row 3, column 2",
                        provenance = ProvenanceState.RECONSTRUCTED,
                        confidence = Confidence.Reported(0.80, ConfidenceScale.PROBABILITY_0_1),
                        isCritical = false,
                    ),
                ),
                bounds = SourceRegion(pageIndex = 0, x = 420, y = 260, width = 180, height = 40),
                isCritical = true,
                note = "Value derived from table geometry, not read directly from the cell.",
            ),
            ReviewItem(
                id = "item-handwriting",
                pageIndex = 1,
                kind = ContentKind.HANDWRITING,
                label = "Handwritten margin note (synthetic)",
                provenance = ProvenanceState.UNCERTAIN,
                elementConfidence = Confidence.Reported(58.0, ConfidenceScale.PERCENT_0_100),
                engine = EngineProvenance(
                    engineId = "synthetic-handwriting",
                    packId = "synthetic-latin-handwriting",
                    packVersion = "1",
                    preprocessingVariant = "deskewed 3 degrees (synthetic)",
                    extractionMethod = ExtractionMethod.HANDWRITING_OCR,
                ),
                fields = listOf(
                    ReviewField(
                        fieldId = "text",
                        originalValue = "Approved by A. Tan",
                        provenance = ProvenanceState.UNCERTAIN,
                        isCritical = true,
                    ),
                ),
                bounds = SourceRegion(pageIndex = 1, x = 80, y = 520, width = 300, height = 80),
                isCritical = true,
            ),
            ReviewItem(
                id = "item-equation",
                pageIndex = 1,
                kind = ContentKind.EQUATION,
                label = "Equation block (unreadable in synthetic sample)",
                provenance = ProvenanceState.MISSING,
                elementConfidence = Confidence.Unknown,
                engine = EngineProvenance(
                    engineId = "synthetic-math",
                    extractionMethod = ExtractionMethod.PRINTED_OCR,
                ),
                fields = listOf(
                    ReviewField(
                        fieldId = "latex",
                        originalValue = "",
                        provenance = ProvenanceState.MISSING,
                        isCritical = true,
                    ),
                ),
                bounds = SourceRegion(pageIndex = 1, x = 300, y = 700, width = 260, height = 90),
                isCritical = true,
                note = "No candidate was read. Do not fill this in with invented content.",
            ),
            ReviewItem(
                id = "item-footer",
                pageIndex = 1,
                kind = ContentKind.HEADER_FOOTER,
                label = "Footer page number (synthetic, non-comparable score)",
                provenance = ProvenanceState.RECOGNIZED,
                elementConfidence = Confidence.Reported(3.2, ConfidenceScale.LOGIT_UNBOUNDED),
                engine = EngineProvenance(
                    engineId = "synthetic-printed-ocr",
                    engineVersion = "0.0-demo",
                    preprocessingVariant = "none",
                    extractionMethod = ExtractionMethod.PRINTED_OCR,
                ),
                fields = listOf(
                    ReviewField(
                        fieldId = "text",
                        originalValue = "Page 1 of 4",
                        provenance = ProvenanceState.RECOGNIZED,
                        isCritical = false,
                    ),
                ),
                bounds = SourceRegion(pageIndex = 1, x = 300, y = 1180, width = 200, height = 30),
                isCritical = false,
                note = "Reports a raw logit; it cannot be thresholded until calibrated.",
            ),
        ),
    )
}
