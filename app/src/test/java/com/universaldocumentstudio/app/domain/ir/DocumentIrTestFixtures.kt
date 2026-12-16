package com.universaldocumentstudio.app.domain.ir

import kotlinx.serialization.json.JsonPrimitive

object DocumentIrTestFixtures {
    fun sampleDocument(): DocumentIr {
        val paragraph = DocumentElement(
            id = "el-para-1",
            type = ElementType.PARAGRAPH,
            order = 0,
            sourceMapping = SourceMapping(
                sourceKind = SourceKind.PDF,
                pageIndex = 0,
                bounds = Bounds(10.0, 20.0, 300.0, 40.0),
                extractionMethod = ExtractionMethod.OCR,
                rawText = "Hello\nWorld",
            ),
            confidence = Confidence.Reported(
                value = 0.92,
                scale = ConfidenceScale.PROBABILITY_0_1,
                source = ConfidenceSource.OCR,
            ),
            provenance = ProvenanceState.RECOGNIZED,
            engine = EngineProvenance(
                engineId = "synthetic-ocr",
                engineVersion = "1.0",
                packId = "eng",
                preprocessingVariant = "grey",
                extractionMethod = ExtractionMethod.OCR,
            ),
            fieldConfidences = listOf(
                ConfidenceField(
                    fieldId = "text",
                    confidence = Confidence.Reported(0.92, ConfidenceScale.PROBABILITY_0_1),
                    isCritical = true,
                ),
                ConfidenceField(
                    fieldId = "language",
                    confidence = Confidence.Unknown,
                ),
            ),
            editability = Editability.RECONSTRUCTED,
            text = TextPayload(
                role = TextRole.BODY,
                plainText = "Hello World",
                rawText = "Hello\nWorld",
                runs = listOf(
                    TextRun(text = "Hello ", style = InlineStyle(bold = true)),
                    TextRun(
                        text = "World",
                        hyperlink = Hyperlink(target = "https://example.com", tooltip = "Example"),
                    ),
                ),
                languageTag = "en",
            ),
            extensions = mapOf("pdf.rawOperator" to JsonPrimitive("BT")),
        )

        val list = DocumentElement(
            id = "el-list-1",
            type = ElementType.LIST,
            order = 1,
            list = ListPayload(
                ordered = true,
                items = listOf(
                    ListItem(
                        id = "li-1",
                        runs = listOf(TextRun(text = "First")),
                        children = listOf(ListItem(id = "li-1-1", level = 1, runs = listOf(TextRun(text = "Nested")))),
                    ),
                    ListItem(id = "li-2", runs = listOf(TextRun(text = "Second"))),
                ),
            ),
        )

        val table = DocumentElement(
            id = "el-table-1",
            type = ElementType.TABLE,
            order = 6,
            table = TablePayload(
                caption = "Quarterly results",
                headerRowCount = 1,
                columnCount = 2,
                rows = listOf(
                    TableRow(
                        isHeader = true,
                        cells = listOf(
                            TableCell(id = "c-1-1", text = TextPayload(plainText = "Quarter")),
                            TableCell(id = "c-1-2", text = TextPayload(plainText = "Total")),
                        ),
                    ),
                    TableRow(
                        cells = listOf(
                            TableCell(id = "c-2-1", text = TextPayload(plainText = "Q1")),
                            TableCell(
                                id = "c-2-2",
                                columnSpan = 1,
                                text = TextPayload(plainText = "1,200"),
                                confidence = Confidence.Reported(
                                    value = 0.88,
                                    scale = ConfidenceScale.PROBABILITY_0_1,
                                    source = ConfidenceSource.OCR,
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )

        val chart = DocumentElement(
            id = "el-chart-1",
            type = ElementType.CHART,
            order = 7,
            chart = ChartPayload(
                kind = ChartKind.BAR,
                title = "Revenue",
                categories = listOf("Q1", "Q2"),
                series = listOf(
                    ChartSeries(
                        name = "Total",
                        values = listOf(1200.0, null),
                        unit = "USD",
                        sourceAssetId = "asset-chart-1",
                    ),
                ),
                confidence = Confidence.Reported(
                    value = 0.75,
                    scale = ConfidenceScale.PROBABILITY_0_1,
                    source = ConfidenceSource.LAYOUT,
                ),
            ),
        )

        val equation = DocumentElement(
            id = "el-equation-1",
            type = ElementType.EQUATION,
            order = 8,
            equation = EquationPayload(
                latex = "E = mc^2",
                mathMl = "<math><mi>E</mi></math>",
                plainText = "E = mc^2",
                sourceAssetId = "asset-math-1",
                confidence = Confidence.Reported(
                    value = 0.6,
                    scale = ConfidenceScale.PROBABILITY_0_1,
                    source = ConfidenceSource.OCR,
                ),
            ),
        )

        val page = Page(
            id = "page-1",
            index = 0,
            size = PageSize(width = 595.0, height = 842.0, orientation = PageOrientation.PORTRAIT),
            elements = listOf(
                DocumentElement(
                    id = "el-image-1",
                    type = ElementType.IMAGE,
                    order = 0,
                    layoutMode = LayoutMode.FIXED,
                    bounds = Bounds(50.0, 60.0, 200.0, 120.0),
                    image = ImagePayload(assetId = "asset-img-1", altText = "Logo", fit = ImageFit.CONTAIN),
                ),
                DocumentElement(
                    id = "el-figure-1",
                    type = ElementType.FIGURE,
                    order = 1,
                    layoutMode = LayoutMode.FIXED,
                    figure = FigurePayload(assetId = "asset-img-1", caption = "Figure 1"),
                ),
                DocumentElement(
                    id = "el-shape-1",
                    type = ElementType.SHAPE,
                    order = 2,
                    layoutMode = LayoutMode.FIXED,
                    shape = ShapePayload(
                        kind = ShapeKind.RECTANGLE,
                        fillColorArgb = 0xFF3366CC,
                        strokeWidthPt = 1.5,
                        zIndex = 3,
                    ),
                ),
                DocumentElement(
                    id = "el-connector-1",
                    type = ElementType.CONNECTOR,
                    order = 3,
                    layoutMode = LayoutMode.FIXED,
                    connector = ConnectorPayload(
                        fromElementId = "el-image-1",
                        toElementId = "el-figure-1",
                        kind = ConnectorKind.ELBOW,
                    ),
                ),
                DocumentElement(
                    id = "el-group-1",
                    type = ElementType.GROUP,
                    order = 4,
                    layoutMode = LayoutMode.FIXED,
                    group = GroupPayload(childElementIds = listOf("el-image-1", "el-figure-1")),
                ),
                table,
                chart,
                equation,
                DocumentElement(
                    id = "el-comment-1",
                    type = ElementType.COMMENT,
                    order = 9,
                    parentId = "page-1",
                    annotation = AnnotationPayload(
                        kind = AnnotationKind.COMMENT,
                        text = "Check this value",
                        author = "reviewer",
                        targetElementId = "el-table-1",
                        resolved = false,
                    ),
                ),
                DocumentElement(
                    id = "el-highlight-1",
                    type = ElementType.HIGHLIGHT,
                    order = 10,
                    annotation = AnnotationPayload(
                        kind = AnnotationKind.HIGHLIGHT,
                        text = "Important",
                        colorArgb = 0xFFFFFF00,
                    ),
                ),
                DocumentElement(
                    id = "el-note-1",
                    type = ElementType.NOTE,
                    order = 11,
                    annotation = AnnotationPayload(kind = AnnotationKind.NOTE, text = "Footnote note"),
                ),
            ),
        )

        return DocumentIr(
            documentId = "doc-1",
            title = "Sample document",
            sourceInfo = SourceInfo(
                sourceType = SourceType.PDF,
                displayName = "sample.pdf",
                mimeType = "application/pdf",
                sizeBytes = 4096,
                contentHash = "sha256:abc",
                pageCount = 1,
            ),
            documentSettings = DocumentSettings(
                defaultLanguageTag = "en",
                pageSize = PageSize(595.0, 842.0),
            ),
            sections = listOf(
                Section(
                    id = "sec-1",
                    title = "Introduction",
                    order = 0,
                    elements = listOf(
                        paragraph,
                        DocumentElement(
                            id = "el-heading-1",
                            type = ElementType.HEADING,
                            order = 1,
                            text = TextPayload(role = TextRole.HEADING, plainText = "Overview"),
                        ),
                        list,
                        DocumentElement(
                            id = "el-header-1",
                            type = ElementType.HEADER,
                            order = 2,
                            text = TextPayload(plainText = "Header"),
                        ),
                        DocumentElement(
                            id = "el-footer-1",
                            type = ElementType.FOOTER,
                            order = 3,
                            text = TextPayload(plainText = "Footer"),
                        ),
                        DocumentElement(
                            id = "el-footnote-1",
                            type = ElementType.FOOTNOTE,
                            order = 4,
                            text = TextPayload(plainText = "Footnote"),
                        ),
                    ),
                ),
            ),
            pages = listOf(page),
            uncertaintyRegions = listOf(
                UncertaintyRegion(
                    id = "region-1",
                    provenance = ProvenanceState.UNCERTAIN,
                    confidence = Confidence.Reported(
                        value = 0.42,
                        scale = ConfidenceScale.PROBABILITY_0_1,
                        source = ConfidenceSource.OCR,
                    ),
                    sourceMapping = SourceMapping(
                        sourceKind = SourceKind.PDF,
                        pageIndex = 0,
                        bounds = Bounds(10.0, 20.0, 300.0, 40.0),
                        extractionMethod = ExtractionMethod.OCR,
                    ),
                    elementId = "el-para-1",
                    note = "Low-confidence text",
                ),
            ),
            assets = listOf(
                DocumentAsset(
                    id = "asset-img-1",
                    kind = AssetKind.EMBEDDED_IMAGE,
                    storageRef = "assets/img-1.png",
                    mediaType = "image/png",
                    byteSize = 2048,
                    widthPx = 400,
                    heightPx = 240,
                    derivedFromAssetId = null,
                ),
                DocumentAsset(
                    id = "asset-chart-1",
                    kind = AssetKind.OTHER,
                    storageRef = "assets/chart-1.json",
                    mediaType = "application/json",
                ),
                DocumentAsset(
                    id = "asset-math-1",
                    kind = AssetKind.OTHER,
                    storageRef = "assets/math-1.svg",
                    mediaType = "image/svg+xml",
                ),
            ),
            metadata = DocumentMetadata(
                author = "Test Author",
                keywords = listOf("sample", "ir"),
                locale = "en",
            ),
            revisionInfo = RevisionInfo(
                revisionId = "rev-1",
                createdAtEpochMillis = 1_700_000_000_000,
            ),
        )
    }
}
