package com.universaldocumentstudio.app.data.docx

import com.universaldocumentstudio.app.domain.docx.DocxReadLimits
import com.universaldocumentstudio.app.domain.docx.DocxUnsupportedFeature
import com.universaldocumentstudio.app.domain.docx.MalformedDocxPackageException
import com.universaldocumentstudio.app.domain.docx.UnsafeDocxPackageException
import com.universaldocumentstudio.app.domain.image.EmbeddedImageExtractor
import com.universaldocumentstudio.app.domain.image.MalformedEmbeddedImageException
import com.universaldocumentstudio.app.domain.image.OversizedEmbeddedImageException
import com.universaldocumentstudio.app.domain.ir.AssetKind
import com.universaldocumentstudio.app.domain.ir.AssetProvenance
import com.universaldocumentstudio.app.domain.ir.Bounds
import com.universaldocumentstudio.app.domain.ir.Confidence
import com.universaldocumentstudio.app.domain.ir.ConfidenceScale
import com.universaldocumentstudio.app.domain.ir.ConfidenceSource
import com.universaldocumentstudio.app.domain.ir.DocumentAsset
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.Editability
import com.universaldocumentstudio.app.domain.ir.ElementStyle
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.ExtractionMethod
import com.universaldocumentstudio.app.domain.ir.Hyperlink
import com.universaldocumentstudio.app.domain.ir.HyperlinkKind
import com.universaldocumentstudio.app.domain.ir.ImageFit
import com.universaldocumentstudio.app.domain.ir.ImagePayload
import com.universaldocumentstudio.app.domain.ir.InlineStyle
import com.universaldocumentstudio.app.domain.ir.LayoutMode
import com.universaldocumentstudio.app.domain.ir.LengthUnit
import com.universaldocumentstudio.app.domain.ir.PageOrientation
import com.universaldocumentstudio.app.domain.ir.PageSize
import com.universaldocumentstudio.app.domain.ir.SourceKind
import com.universaldocumentstudio.app.domain.ir.SourceMapping
import com.universaldocumentstudio.app.domain.ir.TableCell
import com.universaldocumentstudio.app.domain.ir.TablePayload
import com.universaldocumentstudio.app.domain.ir.TableRow
import com.universaldocumentstudio.app.domain.ir.TextAlignment
import com.universaldocumentstudio.app.domain.ir.TextDirection
import com.universaldocumentstudio.app.domain.ir.TextPayload
import com.universaldocumentstudio.app.domain.ir.TextRole
import com.universaldocumentstudio.app.domain.ir.TextRun
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.xml.sax.Attributes
import org.xml.sax.SAXParseException
import org.xml.sax.helpers.DefaultHandler
import java.io.File
import java.time.Instant

internal data class DocxCoreProperties(
    val title: String? = null,
    val author: String? = null,
    val subject: String? = null,
    val keywords: List<String> = emptyList(),
    val createdEpochMillis: Long? = null,
    val modifiedEpochMillis: Long? = null,
)

internal data class ParsedDocxBody(
    val elements: List<DocumentElement>,
    val pageSize: PageSize?,
    val paragraphCount: Int,
    val tableCount: Int,
    val imageCount: Int,
    val characterCount: Int,
    val assets: List<DocumentAsset>,
    val unsupported: List<DocxUnsupportedFeature>,
    val warnings: List<String>,
)

/**
 * Streaming DOCX body parser for the production text/style/table subset.
 *
 * It intentionally models a small, explicit subset of WordprocessingML: paragraphs, runs and
 * inline formatting, heading styles, hyperlinks, tables (with `gridSpan` and `vMerge` source data),
 * core properties, section page size and inline embedded images. Numbering semantics and floating
 * images are not extracted; those structures are reported and their package parts are preserved.
 */
internal class DocxDocumentParser(
    private val packageRef: DocxPackage,
    private val relationships: Map<String, DocxRelationship>,
    private val limits: DocxReadLimits,
    private val assetDirectory: File,
    private val imageExtractor: EmbeddedImageExtractor,
    private val checkCancellation: () -> Unit,
) {

    private val warnings = mutableListOf<String>()
    private val unsupported = mutableListOf<DocxUnsupportedFeature>()
    private val reportedMediaParts = mutableSetOf<String>()
    private val assets = mutableListOf<DocumentAsset>()
    private val imageAssetByPart = mutableMapOf<String, DocumentAsset>()
    private var extractedImageBytes = 0L

    private val bodyElements = mutableListOf<DocumentElement>()
    private var elementSequence = 0
    private var paragraphSequence = 0
    private var runSequence = 0
    private var tableSequence = 0
    private var imageElementSequence = 0
    private var imageCount = 0
    private var characterCount = 0
    private var drawingSequence = 0
    private var drawingDepth = 0
    private var drawing: DrawingContext? = null

    private var paragraph: ParagraphBuilder? = null
    private var paragraphNestingDepth = 0
    private var runText: StringBuilder? = null
    private var runProps = RunProps()
    private var currentHyperlink: Hyperlink? = null

    private var table: TableBuilder? = null
    private var row: RowBuilder? = null
    private var cell: CellBuilder? = null
    private var tableDepth = 0
    private var ignoredNestedTableDepth = 0

    private var deletedDepth = 0
    private var trackedChangeWarned = false
    private var contentControlWarned = false
    private var equationWarned = false
    private var footnoteWarned = false
    private var verticalMergeWarned = false
    private var numberingWarned = false

    private var pageSize: PageSize? = null

    fun parse(): ParsedDocxBody {
        val stream = packageRef.openPart("word/document.xml")
            ?: throw MalformedDocxPackageException(
                "Package has no word/document.xml main part",
            )
        try {
            stream.use { input ->
                parseXml(
                    input,
                    object : DefaultHandler() {
                        override fun startElement(
                            uri: String?,
                            localName: String?,
                            qName: String?,
                            attributes: Attributes,
                        ) {
                            checkCancellation()
                            onStart(uri.orEmpty(), localName ?: qName.orEmpty(), attributes)
                        }

                        override fun endElement(
                            uri: String?,
                            localName: String?,
                            qName: String?,
                        ) {
                            checkCancellation()
                            onEnd(uri.orEmpty(), localName ?: qName.orEmpty())
                        }

                        override fun characters(ch: CharArray, start: Int, length: Int) {
                            checkCancellation()
                            if (deletedDepth > 0) return
                            val target = runText ?: return
                            characterCount += length
                            if (characterCount > limits.maxXmlCharacters) {
                                throw UnsafeDocxPackageException(
                                    "Document text exceeds the configured character limit",
                                )
                            }
                            target.append(ch, start, length)
                        }

                        override fun warning(exception: SAXParseException) {
                            warnings += "XML warning at line ${exception.lineNumber}."
                        }
                    },
                    checkCancellation,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: SAXParseException) {
            throw MalformedDocxPackageException(
                "word/document.xml is malformed at line ${error.lineNumber}: " +
                    error.message,
                error,
            )
        }
        return ParsedDocxBody(
            elements = bodyElements,
            pageSize = pageSize,
            paragraphCount = paragraphSequence,
            tableCount = tableSequence,
            imageCount = imageCount,
            characterCount = characterCount,
            assets = assets,
            unsupported = unsupported,
            warnings = warnings,
        )
    }

    private fun onStart(uri: String, name: String, attributes: Attributes) {
        if (ignoredNestedTableDepth > 0) {
            if (name == "tbl") ignoredNestedTableDepth += 1
            return
        }
        when (name) {
            "document", "body" -> Unit

            "p" -> startParagraph()

            "pPr" -> Unit

            "pStyle" -> paragraph?.styleId = attributes.value("val")

            "jc" -> paragraph?.alignment = alignmentOf(attributes.value("val"))

            "numPr" -> if (!numberingWarned) {
                numberingWarned = true
                unsupported += DocxUnsupportedFeature(
                    code = "NUMBERING_NOT_EXTRACTED",
                    detail = "Numbering definitions and list marker semantics are not extracted.",
                    packagePart = "word/numbering.xml",
                )
            }

            "r" -> startRun()

            "rPr" -> Unit

            "b" -> runProps = runProps.copy(bold = attributes.value("val") != "0")

            "i" -> runProps = runProps.copy(italic = attributes.value("val") != "0")

            "u" -> runProps = runProps.copy(
                underline = attributes.value("val") != "none",
            )

            "strike", "dstrike" -> runProps = runProps.copy(strikeThrough = true)

            "rFonts" -> runProps = runProps.copy(
                fontFamily = attributes.value("ascii")
                    ?: attributes.value("eastAsia")
                    ?: runProps.fontFamily,
            )

            "sz" -> runProps = runProps.copy(
                fontSizePt = attributes.value("val")?.toDoubleOrNull()?.div(2.0),
            )

            "color" -> runProps = runProps.copy(colorArgb = parseColor(attributes))

            "t", "tab", "br" -> startTextRun(name, attributes)

            "hyperlink" -> startHyperlink(attributes)

            "drawing" -> {
                if (drawingDepth == 0) {
                    drawingSequence += 1
                    drawing = DrawingContext(elementRef = "w:drawing#$drawingSequence")
                }
                drawingDepth += 1
            }

            "inline" -> drawing?.let { it.anchored = false }

            "anchor" -> drawing?.let { it.anchored = true }

            "extent" -> drawing?.let { context ->
                if (context.widthEmu == null) {
                    context.widthEmu = attributes.value("cx")?.toLongOrNull()
                    context.heightEmu = attributes.value("cy")?.toLongOrNull()
                }
            }

            "docPr" -> drawing?.let { context ->
                context.description = attributes.value("descr") ?: context.description
                context.title = attributes.value("title") ?: context.title
                context.name = attributes.value("name") ?: context.name
            }

            "blip" -> onBlip(attributes)

            "oMath", "oMathPara" -> {
                noteEquation()
            }

            "sdt" -> {
                if (!contentControlWarned) {
                    contentControlWarned = true
                    unsupported += DocxUnsupportedFeature(
                        code = "CONTENT_CONTROL",
                        detail = "Structured document tags (content controls) are read as plain " +
                            "text; the control itself is not modeled.",
                        packagePart = "word/document.xml",
                    )
                }
            }

            "footnoteReference", "endnoteReference" -> {
                if (!footnoteWarned) {
                    footnoteWarned = true
                    unsupported += DocxUnsupportedFeature(
                        code = "FOOTNOTE_REFERENCE",
                        detail = "Footnotes/endnotes are not imported; the reference is reported.",
                        packagePart = "word/document.xml",
                    )
                }
            }

            "del" -> {
                deletedDepth += 1
                noteTrackedChanges()
            }

            "ins" -> noteTrackedChanges()

            "tbl" -> startTable()

            "tblStyle" -> table?.styleId = attributes.value("val")

            "tr" -> if (tableDepth == 1) row = RowBuilder()

            "tc" -> if (tableDepth == 1) {
                cell = CellBuilder(
                    gridSpan = attributes.value("gridSpan")?.toIntOrNull() ?: 1,
                )
            }

            "tcPr" -> Unit

            "gridSpan" -> if (cell != null) {
                cell?.gridSpan = attributes.value("val")?.toIntOrNull() ?: cell?.gridSpan ?: 1
            }

            "vMerge" -> if (cell != null) {
                cell?.verticalMerge = attributes.value("val") ?: "continue"
                if (!verticalMergeWarned) {
                    verticalMergeWarned = true
                    unsupported += DocxUnsupportedFeature(
                        code = "VERTICAL_MERGE",
                        detail = "Vertical table merges are recorded but row spans are not " +
                            "resolved; cells remain one row each.",
                        packagePart = "word/document.xml",
                    )
                }
            }

            "tblGrid" -> Unit

            "gridCol" -> table?.let { it.gridColumns += 1 }

            "pgSz" -> {
                val widthTwips = attributes.value("w")?.toDoubleOrNull()
                val heightTwips = attributes.value("h")?.toDoubleOrNull()
                if (widthTwips != null && heightTwips != null &&
                    widthTwips > 0 && heightTwips > 0
                ) {
                    val widthPt = widthTwips / TWIPS_PER_POINT
                    val heightPt = heightTwips / TWIPS_PER_POINT
                    val landscape = attributes.value("orient") == "landscape" || widthPt > heightPt
                    pageSize = PageSize(
                        width = widthPt,
                        height = heightPt,
                        orientation = if (landscape) {
                            PageOrientation.LANDSCAPE
                        } else {
                            PageOrientation.PORTRAIT
                        },
                    )
                }
            }

            "txbxContent" -> unsupported += DocxUnsupportedFeature(
                code = "TEXT_BOX",
                detail = "Text boxes are flattened into body paragraphs; floating anchor " +
                    "position is not modeled.",
                packagePart = "word/document.xml",
            )

            "sectPr", "pgMar", "cols" -> Unit
        }
    }

    private fun onEnd(uri: String, name: String) {
        if (ignoredNestedTableDepth > 0) {
            if (name == "tbl") ignoredNestedTableDepth -= 1
            return
        }
        if (name == "p" && paragraphNestingDepth > 0) {
            paragraphNestingDepth -= 1
            return
        }
        when (name) {
            "t" -> commitRunText()

            "r" -> {
                commitRunText()
                runProps = RunProps()
            }

            "hyperlink" -> currentHyperlink = null

            "p" -> finishParagraph()

            "tc" -> finishCell()

            "tr" -> finishRow()

            "tbl" -> finishTable()

            "del" -> if (deletedDepth > 0) deletedDepth -= 1

            "drawing" -> if (drawingDepth > 0) {
                drawingDepth -= 1
                if (drawingDepth == 0) drawing = null
            }
        }
    }

    private fun startParagraph() {
        if (paragraph != null) {
            if (paragraphNestingDepth == 0) {
                unsupported += DocxUnsupportedFeature(
                    code = "NESTED_PARAGRAPH",
                    detail = "Nested paragraphs (text boxes) are merged into the outer paragraph.",
                    packagePart = "word/document.xml",
                )
            }
            paragraphNestingDepth += 1
            return
        }
        paragraph = ParagraphBuilder(sequence = paragraphSequence + 1)
    }

    private fun startRun() {
        if (paragraph == null) {
            // Runs can occur inside content controls without an explicit paragraph wrapper;
            // the spike only models runs that belong to a paragraph.
            return
        }
        runProps = RunProps()
        runText = StringBuilder()
    }

    private fun startTextRun(name: String, attributes: Attributes) {
        if (paragraph == null) return
        if (name == "t") {
            runText = StringBuilder()
            return
        }
        val target = runText ?: StringBuilder()
        runText = target
        when (name) {
            "tab" -> target.append('\t')
            "br" -> {
                target.append('\n')
                if (attributes.value("type") == "page") {
                    unsupported += DocxUnsupportedFeature(
                        code = "PAGE_BREAK",
                        detail = "Explicit page breaks are collapsed to a newline in flow layout.",
                        packagePart = "word/document.xml",
                    )
                }
            }
        }
    }

    private fun commitRunText() {
        val text = runText ?: return
        runText = null
        if (text.isEmpty()) return
        paragraph?.runs?.add(
            PendingRun(
                text = text.toString(),
                style = runProps.toInlineStyle(),
                hyperlink = currentHyperlink,
                elementRef = "w:p#${paragraph?.sequence}/w:r#${++runSequence}",
            ),
        )
    }

    private fun startHyperlink(attributes: Attributes) {
        val relationshipId = attributes.value(RELATIONSHIP_NS, "id")
            ?: attributes.value("id")
        val anchor = attributes.value("anchor")
        val relationship = relationshipId?.let { relationships[it] }
        val target = when {
            relationship != null -> relationship.target
            !anchor.isNullOrBlank() -> "#$anchor"
            else -> null
        }
        if (target == null) {
            warnings += "Resolved no target for hyperlink relationship '$relationshipId'"
            return
        }
        currentHyperlink = Hyperlink(
            target = target,
            tooltip = attributes.value("tooltip"),
            kind = when {
                target.startsWith("#") -> HyperlinkKind.INTERNAL
                target.startsWith("mailto:", ignoreCase = true) -> HyperlinkKind.EMAIL
                target.contains("://") -> HyperlinkKind.URL
                else -> HyperlinkKind.UNKNOWN
            },
        )
    }

    private fun onBlip(attributes: Attributes) {
        val context = drawing
        if (context == null || context.handled) {
            reportUnmodeledImage(attributes)
            return
        }
        context.handled = true

        val relationshipId = attributes.value(RELATIONSHIP_NS, "embed")
        if (relationshipId == null) {
            if (attributes.value(RELATIONSHIP_NS, "link") != null) {
                unsupported += DocxUnsupportedFeature(
                    code = "EXTERNAL_IMAGE",
                    detail = "Linked external images are not fetched for privacy and offline safety.",
                    packagePart = "word/document.xml",
                )
            } else {
                warnings += "Drawing at ${context.elementRef} has no image relationship"
            }
            return
        }
        val relationship = relationships[relationshipId]
        if (relationship == null) {
            warnings += "Image relationship '$relationshipId' is missing"
            return
        }
        if (relationship.isExternal) {
            unsupported += DocxUnsupportedFeature(
                code = "EXTERNAL_IMAGE",
                detail = "Linked external images are not fetched for privacy and offline safety.",
                packagePart = "word/document.xml",
            )
            return
        }
        val partName = resolveTarget("word/document.xml", relationship.target)
        if (context.anchored) {
            unsupported += DocxUnsupportedFeature(
                code = "FLOATING_IMAGE",
                detail = "Anchored/floating images are reported but not extracted or positioned.",
                packagePart = partName,
            )
            return
        }
        if (cell != null) {
            unsupported += DocxUnsupportedFeature(
                code = "EMBEDDED_IMAGE_IN_TABLE",
                detail = "Images inside table cells are reported but not extracted.",
                packagePart = partName,
            )
            return
        }
        val asset = imageAssetByPart[partName] ?: extractImageAsset(partName) ?: return
        val pending = PendingImage(
            assetId = asset.id,
            bounds = boundsOf(context),
            altText = context.description,
            title = context.title,
            elementRef = context.elementRef,
            mediaPart = partName,
        )
        val targetParagraph = paragraph
        if (targetParagraph == null) {
            emitImage(pending)
        } else {
            targetParagraph.images += pending
        }
    }

    private fun reportUnmodeledImage(attributes: Attributes) {
        val relationshipId = attributes.value(RELATIONSHIP_NS, "embed") ?: return
        val relationship = relationships[relationshipId] ?: return
        if (relationship.isExternal) return
        val partName = resolveTarget("word/document.xml", relationship.target)
        if (reportedMediaParts.add(partName)) {
            unsupported += DocxUnsupportedFeature(
                code = "EMBEDDED_IMAGE_NOT_EXTRACTED",
                detail = "Image outside a modeled drawing placement is not extracted.",
                packagePart = partName,
            )
        }
    }

    private fun extractImageAsset(partName: String): DocumentAsset? {
        val remaining = limits.imageLimits.maxTotalImageBytes - extractedImageBytes
        if (remaining <= 0) {
            unsupported += DocxUnsupportedFeature(
                code = "EMBEDDED_IMAGE_TOO_LARGE",
                detail = "Total embedded image byte limit reached; the image was not stored.",
                packagePart = partName,
            )
            return null
        }
        val input = packageRef.openPart(partName)
        if (input == null) {
            warnings += "Image part '$partName' is missing"
            return null
        }
        val extracted = try {
            input.use { stream ->
                imageExtractor.extract(
                    input = stream,
                    destinationDirectory = assetDirectory,
                    baseName = "docx-image-${assets.size + 1}",
                    declaredMediaType = packageRef.contentTypeOf(partName),
                    limits = limits.imageLimits.copy(
                        maxImageBytes = minOf(limits.imageLimits.maxImageBytes, remaining),
                    ),
                    checkCancellation = checkCancellation,
                )
            }
        } catch (oversized: OversizedEmbeddedImageException) {
            unsupported += DocxUnsupportedFeature(
                code = "EMBEDDED_IMAGE_TOO_LARGE",
                detail = "Embedded image exceeds the configured byte or pixel limit.",
                packagePart = partName,
            )
            return null
        } catch (malformed: MalformedEmbeddedImageException) {
            unsupported += DocxUnsupportedFeature(
                code = "EMBEDDED_IMAGE_MALFORMED",
                detail = "Embedded image header is unsupported or malformed; no asset was stored.",
                packagePart = partName,
            )
            return null
        }
        extractedImageBytes += extracted.byteSize
        val asset = DocumentAsset(
            id = "docx-image-${assets.size + 1}",
            kind = AssetKind.EMBEDDED_IMAGE,
            storageRef = extracted.storageRef,
            mediaType = extracted.mediaType,
            byteSize = extracted.byteSize,
            sha256 = extracted.sha256,
            widthPx = extracted.widthPx,
            heightPx = extracted.heightPx,
            provenance = AssetProvenance(
                operation = "embedded-image-extraction",
                parameters = mapOf("packagePart" to partName),
                engine = "docx-native",
            ),
        )
        assets += asset
        imageAssetByPart[partName] = asset
        return asset
    }

    private fun boundsOf(context: DrawingContext): Bounds? {
        val widthEmu = context.widthEmu?.takeIf { it > 0 } ?: return null
        val heightEmu = context.heightEmu?.takeIf { it > 0 } ?: return null
        return Bounds(
            x = 0.0,
            y = 0.0,
            width = widthEmu / EMU_PER_POINT,
            height = heightEmu / EMU_PER_POINT,
            unit = LengthUnit.POINT,
        )
    }

    private fun emitImage(pending: PendingImage) {
        checkCancellation()
        imageElementSequence += 1
        imageCount += 1
        bodyElements += DocumentElement(
            id = "image-$imageElementSequence",
            type = ElementType.IMAGE,
            order = nextOrder(),
            layoutMode = LayoutMode.FLOW,
            bounds = pending.bounds,
            image = ImagePayload(
                assetId = pending.assetId,
                altText = pending.altText,
                title = pending.title,
                fit = ImageFit.CONTAIN,
                sourceBounds = pending.bounds,
            ),
            sourceMapping = SourceMapping(
                sourceKind = SourceKind.DOCX,
                packagePart = "word/document.xml",
                elementRef = pending.elementRef,
                bounds = pending.bounds,
                extractionMethod = ExtractionMethod.NATIVE_STRUCTURE,
                extensions = buildJsonObject {
                    put("mediaPart", JsonPrimitive(pending.mediaPart))
                },
            ),
            confidence = NATIVE_CONFIDENCE,
            editability = Editability.NATIVE,
        )
    }

    private fun finishParagraph() {
        val builder = paragraph ?: return
        paragraph = null
        paragraphSequence += 1
        val payload = builder.toTextPayload()
        if (cell != null) {
            cell?.paragraphs += payload
            return
        }
        builder.images.forEach { emitImage(it) }
        val styleName = builder.styleId?.let { styleNames[it] } ?: builder.styleId
        val headingLevel = headingLevelOf(builder.styleId, styleName)
        val elementType = if (headingLevel != null) ElementType.HEADING else ElementType.PARAGRAPH
        val role = when {
            headingLevel != null -> TextRole.HEADING
            styleName?.contains("title", ignoreCase = true) == true -> TextRole.TITLE
            styleName?.contains("caption", ignoreCase = true) == true -> TextRole.CAPTION
            else -> TextRole.BODY
        }
        bodyElements += DocumentElement(
            id = "paragraph-${builder.sequence}",
            type = elementType,
            order = nextOrder(),
            layoutMode = LayoutMode.FLOW,
            style = ElementStyle(
                reference = builder.styleId,
                inline = builder.alignment?.let { InlineStyle(alignment = it) },
            ),
            text = payload.copy(role = role),
            sourceMapping = sourceMapping(elementRef = "w:p#${builder.sequence}"),
            confidence = NATIVE_CONFIDENCE,
            extensions = if (headingLevel != null) {
                buildJsonObject { put("headingLevel", JsonPrimitive(headingLevel)) }
            } else {
                emptyMap()
            },
        )
    }

    private fun startTable() {
        if (tableDepth > 0) {
            ignoredNestedTableDepth = 1
            unsupported += DocxUnsupportedFeature(
                code = "NESTED_TABLE",
                detail = "Nested tables are skipped; only top-level tables are imported.",
                packagePart = "word/document.xml",
            )
            return
        }
        tableDepth = 1
        table = TableBuilder(sequence = tableSequence + 1)
    }

    private fun finishCell() {
        val builder = cell ?: return
        cell = null
        val rows = row ?: return
        rows.cells += builder
    }

    private fun finishRow() {
        val builder = row ?: return
        row = null
        table?.rows += builder
    }

    private fun finishTable() {
        if (tableDepth == 0) return
        val builder = table
        table = null
        tableDepth = 0
        if (builder == null) return
        tableSequence += 1
        val rows = builder.rows.mapIndexed { rowIndex, rowBuilder ->
            TableRow(
                cells = rowBuilder.cells.mapIndexed { cellIndex, cellBuilder ->
                    cellBuilder.toTableCell(
                        id = "cell-${builder.sequence}-${rowIndex + 1}-${cellIndex + 1}",
                        packagePart = "word/document.xml",
                        rowIndex = rowIndex,
                        cellIndex = cellIndex,
                    )
                },
            )
        }
        bodyElements += DocumentElement(
            id = "table-${builder.sequence}",
            type = ElementType.TABLE,
            order = nextOrder(),
            layoutMode = LayoutMode.FLOW,
            table = TablePayload(
                rows = rows,
                columnCount = if (builder.gridColumns > 0) {
                    builder.gridColumns
                } else {
                    rows.maxOfOrNull { it.cells.sumOf { cell -> cell.columnSpan } }
                },
                headerRowCount = 0,
                borderless = false,
                extensions = builder.styleId?.let { styleId ->
                    buildJsonObject { put("tableStyle", JsonPrimitive(styleId)) }
                } ?: emptyMap(),
            ),
            sourceMapping = sourceMapping(elementRef = "w:tbl#${builder.sequence}"),
            confidence = NATIVE_CONFIDENCE,
        )
    }

    private fun noteEquation() {
        if (equationWarned) return
        equationWarned = true
        unsupported += DocxUnsupportedFeature(
            code = "OMML_EQUATION",
            detail = "Office Math (OMML) is flattened to plain text; LaTeX/MathML is not produced.",
            packagePart = "word/document.xml",
        )
    }

    private fun noteTrackedChanges() {
        if (trackedChangeWarned) return
        trackedChangeWarned = true
        unsupported += DocxUnsupportedFeature(
            code = "TRACKED_CHANGES",
            detail = "Tracked insertions are read as normal text and deletions are skipped; " +
                "revision authorship is not modeled.",
            packagePart = "word/document.xml",
        )
    }

    private fun nextOrder(): Int {
        elementSequence += 1
        return elementSequence - 1
    }

    private fun sourceMapping(elementRef: String): SourceMapping = SourceMapping(
        sourceKind = SourceKind.DOCX,
        packagePart = "word/document.xml",
        elementRef = elementRef,
        extractionMethod = ExtractionMethod.NATIVE_STRUCTURE,
    )

    private fun alignmentOf(value: String?): TextAlignment? = when (value) {
        "left", "start" -> TextAlignment.START
        "center" -> TextAlignment.CENTER
        "right", "end" -> TextAlignment.END
        "both", "justify" -> TextAlignment.JUSTIFY
        else -> null
    }

    private fun parseColor(attributes: Attributes): Long? {
        val hex = attributes.value("val") ?: return null
        if (hex == "auto") return null
        val rgb = hex.removePrefix("#").toLongOrNull(16) ?: return null
        return 0xFF000000L or rgb
    }

    private var styleNames: Map<String, String> = emptyMap()

    fun loadStyleNames(): Map<String, String> {
        val stream = packageRef.openPart("word/styles.xml")
        if (stream == null) {
            warnings += "word/styles.xml is missing; heading detection falls back to style IDs"
            return emptyMap()
        }
        val names = mutableMapOf<String, String>()
        try {
            stream.use { input ->
                var currentStyleId: String? = null
                parseXml(
                    input,
                    object : DefaultHandler() {
                        override fun startElement(
                            uri: String?,
                            localName: String?,
                            qName: String?,
                            attributes: Attributes,
                        ) {
                            when (localName ?: qName) {
                                "style" -> currentStyleId = attributes.value("styleId")
                                "name" -> {
                                    val styleId = currentStyleId
                                    val name = attributes.value("val")
                                    if (styleId != null && name != null) {
                                        names[styleId] = name
                                    }
                                }
                            }
                        }

                        override fun endElement(uri: String?, localName: String?, qName: String?) {
                            if ((localName ?: qName) == "style") currentStyleId = null
                        }
                    },
                    checkCancellation,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: SAXParseException) {
            warnings += "word/styles.xml is malformed at line ${error.lineNumber}"
        }
        return names
    }

    init {
        styleNames = loadStyleNames()
    }

    private data class RunProps(
        val bold: Boolean? = null,
        val italic: Boolean? = null,
        val underline: Boolean? = null,
        val strikeThrough: Boolean? = null,
        val fontFamily: String? = null,
        val fontSizePt: Double? = null,
        val colorArgb: Long? = null,
    ) {
        fun toInlineStyle(): InlineStyle? {
            if (
                bold == null && italic == null && underline == null &&
                strikeThrough == null && fontFamily == null && fontSizePt == null &&
                colorArgb == null
            ) {
                return null
            }
            return InlineStyle(
                fontFamily = fontFamily,
                fontSizePt = fontSizePt,
                bold = bold,
                italic = italic,
                underline = underline,
                strikeThrough = strikeThrough,
                colorArgb = colorArgb,
            )
        }
    }

    private data class PendingRun(
        val text: String,
        val style: InlineStyle?,
        val hyperlink: Hyperlink?,
        val elementRef: String,
    )

    private data class PendingImage(
        val assetId: String,
        val bounds: Bounds?,
        val altText: String?,
        val title: String?,
        val elementRef: String,
        val mediaPart: String,
    )

    private class DrawingContext(val elementRef: String) {
        var anchored: Boolean = false
        var widthEmu: Long? = null
        var heightEmu: Long? = null
        var description: String? = null
        var title: String? = null
        var name: String? = null
        var handled: Boolean = false
    }

    private class ParagraphBuilder(val sequence: Int) {
        var styleId: String? = null
        var alignment: TextAlignment? = null
        val runs = mutableListOf<PendingRun>()
        val images = mutableListOf<PendingImage>()

        fun toTextPayload(): TextPayload = TextPayload(
            plainText = runs.joinToString("") { it.text },
            runs = runs.map { run ->
                TextRun(
                    text = run.text,
                    style = run.style,
                    sourceMapping = SourceMapping(
                        sourceKind = SourceKind.DOCX,
                        packagePart = "word/document.xml",
                        elementRef = run.elementRef,
                        extractionMethod = ExtractionMethod.NATIVE_STRUCTURE,
                    ),
                    hyperlink = run.hyperlink,
                )
            },
            direction = TextDirection.AUTO,
        )
    }

    private class TableBuilder(val sequence: Int) {
        val rows = mutableListOf<RowBuilder>()
        var gridColumns: Int = 0
        var styleId: String? = null
    }

    private class RowBuilder {
        val cells = mutableListOf<CellBuilder>()
    }

    private class CellBuilder(var gridSpan: Int) {
        var verticalMerge: String? = null
        val paragraphs = mutableListOf<TextPayload>()

        fun toTableCell(
            id: String,
            packagePart: String,
            rowIndex: Int,
            cellIndex: Int,
        ): TableCell {
            val runs = paragraphs.flatMap { it.runs }
            val text = TextPayload(
                plainText = paragraphs.joinToString("\n") { it.plainText },
                runs = runs,
                direction = TextDirection.AUTO,
            )
            return TableCell(
                id = id,
                rowSpan = 1,
                columnSpan = maxOf(1, gridSpan),
                text = text,
                sourceMapping = SourceMapping(
                    sourceKind = SourceKind.DOCX,
                    packagePart = packagePart,
                    elementRef = "w:tbl/tr[${rowIndex + 1}]/tc[${cellIndex + 1}]",
                    extractionMethod = ExtractionMethod.NATIVE_STRUCTURE,
                ),
                extensions = if (verticalMerge != null) {
                    buildJsonObject { put("vMerge", JsonPrimitive(verticalMerge!!)) }
                } else {
                    emptyMap()
                },
            )
        }
    }

    companion object {
        private const val TWIPS_PER_POINT = 20.0
        private const val EMU_PER_POINT = 12_700.0
        private val NATIVE_CONFIDENCE = Confidence.Reported(
            value = 1.0,
            scale = ConfidenceScale.PROBABILITY_0_1,
            source = ConfidenceSource.NATIVE,
        )

        fun headingLevelOf(styleId: String?, styleName: String?): Int? {
            val candidates = listOfNotNull(styleId, styleName)
            for (candidate in candidates) {
                val normalized = candidate.lowercase().replace(" ", "").replace("-", "")
                val match = Regex("^(?:heading|überschrift|titre)(\\d)$").find(normalized)
                if (match != null) return match.groupValues[1].toIntOrNull()
                if (normalized == "title") return 0
            }
            return null
        }

        fun resolveTarget(sourcePart: String, target: String): String {
            if (target.startsWith("/")) return target.removePrefix("/")
            val base = sourcePart.substringBeforeLast('/', "")
            val segments = (base.split('/').filter { it.isNotEmpty() } +
                target.split('/')).toMutableList()
            val resolved = mutableListOf<String>()
            segments.forEach { segment ->
                when (segment) {
                    "", "." -> Unit
                    ".." -> if (resolved.isNotEmpty()) resolved.removeAt(resolved.lastIndex)
                    else -> resolved += segment
                }
            }
            return resolved.joinToString("/")
        }
    }
}

/** Reads `docProps/core.xml` without loading unrelated metadata parts. */
internal fun readCoreProperties(
    packageRef: DocxPackage,
    checkCancellation: () -> Unit,
): DocxCoreProperties {
    val stream = packageRef.openPart("docProps/core.xml") ?: return DocxCoreProperties()
    val values = mutableMapOf<String, String>()
    try {
        stream.use { input ->
            parseXml(
                input,
                object : DefaultHandler() {
                    private val current = StringBuilder()
                    private var capture: String? = null

                    override fun startElement(
                        uri: String?,
                        localName: String?,
                        qName: String?,
                        attributes: Attributes,
                    ) {
                        val name = localName ?: qName ?: return
                        if (name in CORE_FIELDS) {
                            capture = name
                            current.setLength(0)
                        }
                    }

                    override fun characters(ch: CharArray, start: Int, length: Int) {
                        if (capture != null) current.append(ch, start, length)
                    }

                    override fun endElement(uri: String?, localName: String?, qName: String?) {
                        val name = localName ?: qName
                        if (name != null && name == capture) {
                            values[name] = current.toString()
                            capture = null
                        }
                    }
                },
                checkCancellation,
            )
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: SAXParseException) {
        return DocxCoreProperties()
    }
    return DocxCoreProperties(
        title = values["title"]?.takeIf { it.isNotBlank() },
        author = values["creator"]?.takeIf { it.isNotBlank() },
        subject = values["subject"]?.takeIf { it.isNotBlank() },
        keywords = values["keywords"]
            ?.split(',', ';')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty(),
        createdEpochMillis = values["created"]?.toEpochMillis(),
        modifiedEpochMillis = values["modified"]?.toEpochMillis(),
    )
}

private val CORE_FIELDS = setOf(
    "title", "creator", "subject", "keywords", "created", "modified",
)

private fun String.toEpochMillis(): Long? = runCatching { Instant.parse(this).toEpochMilli() }
    .getOrNull()
