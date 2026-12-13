package com.universaldocumentstudio.app.spike.docx

import com.universaldocumentstudio.app.domain.ir.AssetKind
import com.universaldocumentstudio.app.domain.ir.Confidence
import com.universaldocumentstudio.app.domain.ir.ConfidenceSource
import com.universaldocumentstudio.app.domain.ir.DocumentAsset
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.ElementStyle
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.ExtractionMethod
import com.universaldocumentstudio.app.domain.ir.Hyperlink
import com.universaldocumentstudio.app.domain.ir.HyperlinkKind
import com.universaldocumentstudio.app.domain.ir.ImagePayload
import com.universaldocumentstudio.app.domain.ir.InlineStyle
import com.universaldocumentstudio.app.domain.ir.LayoutMode
import com.universaldocumentstudio.app.domain.ir.ListInfo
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
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.xml.sax.Attributes
import org.xml.sax.SAXParseException
import org.xml.sax.helpers.DefaultHandler
import java.security.MessageDigest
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
 * Minimal streaming DOCX body parser used only for the P0.6 spike.
 *
 * It intentionally models a small, explicit subset of WordprocessingML: paragraphs, runs and
 * inline formatting, heading styles, numbered paragraphs, hyperlinks, tables (with `gridSpan`,
 * `vMerge` recorded), inline images, core properties and section page size. Everything else is
 * surfaced as an unsupported feature instead of being silently dropped.
 */
internal class DocxDocumentParser(
    private val packageRef: DocxPackage,
    private val relationships: Map<String, DocxRelationship>,
    private val limits: DocxReadLimits,
) {

    private val warnings = mutableListOf<String>()
    private val unsupported = mutableListOf<DocxUnsupportedFeature>()
    private val assets = mutableListOf<DocumentAsset>()
    private val assetByRelationship = mutableMapOf<String, DocumentAsset>()

    private val bodyElements = mutableListOf<DocumentElement>()
    private var elementSequence = 0
    private var paragraphSequence = 0
    private var tableSequence = 0
    private var imageSequence = 0
    private var characterCount = 0

    private var paragraph: ParagraphBuilder? = null
    private var paragraphNestingDepth = 0
    private var runText: StringBuilder? = null
    private var runProps = RunProps()
    private var currentHyperlink: Hyperlink? = null
    private val pendingImages = mutableListOf<PendingImage>()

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
                            onStart(uri.orEmpty(), localName ?: qName.orEmpty(), attributes)
                        }

                        override fun endElement(
                            uri: String?,
                            localName: String?,
                            qName: String?,
                        ) {
                            onEnd(uri.orEmpty(), localName ?: qName.orEmpty())
                        }

                        override fun characters(ch: CharArray, start: Int, length: Int) {
                            if (deletedDepth > 0) return
                            val target = runText ?: return
                            characterCount += length
                            if (characterCount > limits.maxXmlCharacters) {
                                throw MalformedDocxPackageException(
                                    "Document text exceeds ${limits.maxXmlCharacters} characters",
                                )
                            }
                            target.append(ch, start, length)
                        }

                        override fun warning(exception: SAXParseException) {
                            warnings += "XML warning at line ${exception.lineNumber}: " +
                                exception.message
                        }
                    },
                )
            }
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
            imageCount = imageSequence,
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

            "numPr" -> paragraph?.numbered = true

            "ilvl" -> paragraph?.listLevel = attributes.value("val")?.toIntOrNull() ?: 0

            "numId" -> paragraph?.listId = attributes.value("val")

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
                sourcePart = "word/document.xml",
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
        val relationshipId = attributes.value(RELATIONSHIP_NS, "embed")
            ?: attributes.value(RELATIONSHIP_NS, "link")
            ?: return
        val relationship = relationships[relationshipId]
        if (relationship == null || relationship.isExternal) {
            warnings += "Inline image relationship '$relationshipId' is missing or external"
            return
        }
        val partName = resolveTarget("word/document.xml", relationship.target)
        if (cell != null) {
            unsupported += DocxUnsupportedFeature(
                code = "IMAGE_IN_TABLE",
                detail = "Images inside table cells are reported but not placed in the table " +
                    "payload.",
                packagePart = partName,
            )
            return
        }
        val asset = assetByRelationship[relationshipId]
            ?: createMediaAsset(partName)?.also { created ->
                assetByRelationship[relationshipId] = created
            }
            ?: return
        imageSequence += 1
        pendingImages += PendingImage(
            assetId = asset.id,
            title = partName.substringAfterLast('/'),
            partName = partName,
            sequence = imageSequence,
        )
    }

    private fun createMediaAsset(partName: String): DocumentAsset? {
        val stream = packageRef.openPart(partName)
        if (stream == null) {
            warnings += "Referenced media part '$partName' is missing from the package"
            return null
        }
        val digest = MessageDigest.getInstance("SHA-256")
        val header = ByteArray(32)
        var headerLength = 0
        var total = 0L
        stream.use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (headerLength < header.size) {
                    val copy = minOf(read, header.size - headerLength)
                    System.arraycopy(buffer, 0, header, headerLength, copy)
                    headerLength += copy
                }
                digest.update(buffer, 0, read)
                total += read
            }
        }
        val dimensions = pngDimensions(header, headerLength)
        val id = "asset-media-${assets.size + 1}"
        val asset = DocumentAsset(
            id = id,
            kind = AssetKind.EMBEDDED_IMAGE,
            storageRef = "docx:$partName",
            mediaType = packageRef.contentTypeOf(partName),
            byteSize = total,
            sha256 = digest.digest().toHex(),
            widthPx = dimensions?.first,
            heightPx = dimensions?.second,
        )
        assets += asset
        return asset
    }

    private fun finishParagraph() {
        val builder = paragraph ?: return
        paragraph = null
        paragraphSequence += 1
        val payload = builder.toTextPayload()
        if (cell != null) {
            cell?.paragraphs += payload
            pendingImages.clear()
            return
        }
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
        if (pendingImages.isNotEmpty()) {
            bodyElements += pendingImages.map { image ->
                DocumentElement(
                    id = "image-${image.sequence}",
                    type = ElementType.IMAGE,
                    order = nextOrder(),
                    layoutMode = LayoutMode.FLOW,
                    image = ImagePayload(
                        assetId = image.assetId,
                        title = image.title,
                    ),
                    sourceMapping = sourceMapping(elementRef = "w:drawing#${image.sequence}"),
                    confidence = NATIVE_CONFIDENCE,
                )
            }
            pendingImages.clear()
        }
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
                )
            }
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
        val sourcePart: String,
    )

    private data class PendingImage(
        val assetId: String,
        val title: String,
        val partName: String,
        val sequence: Int,
    )

    private class ParagraphBuilder(val sequence: Int) {
        var styleId: String? = null
        var alignment: TextAlignment? = null
        var numbered: Boolean = false
        var listLevel: Int = 0
        var listId: String? = null
        val runs = mutableListOf<PendingRun>()

        fun toTextPayload(): TextPayload = TextPayload(
            plainText = runs.joinToString("") { it.text },
            runs = runs.map { run ->
                TextRun(
                    text = run.text,
                    style = run.style,
                    hyperlink = run.hyperlink,
                )
            },
            direction = TextDirection.AUTO,
            listInfo = if (numbered) {
                ListInfo(ordered = true, level = listLevel, start = 1)
            } else {
                null
            },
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
        private val NATIVE_CONFIDENCE = Confidence(1.0, ConfidenceSource.NATIVE)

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

        /** Reads PNG IHDR width/height from the first bytes without decoding the image. */
        fun pngDimensions(header: ByteArray, length: Int): Pair<Int, Int>? {
            if (length < 24) return null
            val signature = byteArrayOf(
                0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            )
            for (index in signature.indices) {
                if (header[index] != signature[index]) return null
            }
            fun readInt(offset: Int): Int =
                ((header[offset].toInt() and 0xFF) shl 24) or
                    ((header[offset + 1].toInt() and 0xFF) shl 16) or
                    ((header[offset + 2].toInt() and 0xFF) shl 8) or
                    (header[offset + 3].toInt() and 0xFF)
            return readInt(16) to readInt(20)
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
internal fun readCoreProperties(packageRef: DocxPackage): DocxCoreProperties {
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
            )
        }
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
