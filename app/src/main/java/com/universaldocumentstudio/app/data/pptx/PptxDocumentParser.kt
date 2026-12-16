package com.universaldocumentstudio.app.data.pptx

import com.universaldocumentstudio.app.data.image.NativeEmbeddedImageExtractor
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
import com.universaldocumentstudio.app.domain.ir.GroupPayload
import com.universaldocumentstudio.app.domain.ir.ImageFit
import com.universaldocumentstudio.app.domain.ir.ImagePayload
import com.universaldocumentstudio.app.domain.ir.InlineStyle
import com.universaldocumentstudio.app.domain.ir.LayoutMode
import com.universaldocumentstudio.app.domain.ir.LengthUnit
import com.universaldocumentstudio.app.domain.ir.ListInfo
import com.universaldocumentstudio.app.domain.ir.Page
import com.universaldocumentstudio.app.domain.ir.PageOrientation
import com.universaldocumentstudio.app.domain.ir.PageSize
import com.universaldocumentstudio.app.domain.ir.ShapeKind
import com.universaldocumentstudio.app.domain.ir.ShapePayload
import com.universaldocumentstudio.app.domain.ir.SourceKind
import com.universaldocumentstudio.app.domain.ir.SourceMapping
import com.universaldocumentstudio.app.domain.ir.TextAlignment
import com.universaldocumentstudio.app.domain.ir.TextDirection
import com.universaldocumentstudio.app.domain.ir.TextPayload
import com.universaldocumentstudio.app.domain.ir.TextRole
import com.universaldocumentstudio.app.domain.ir.TextRun
import com.universaldocumentstudio.app.domain.pptx.MalformedPptxPackageException
import com.universaldocumentstudio.app.domain.pptx.PptxReadLimits
import com.universaldocumentstudio.app.domain.pptx.PptxUnsupportedFeature
import com.universaldocumentstudio.app.domain.pptx.UnsafePptxPackageException
import java.io.File
import java.io.InputStream
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.xml.sax.Attributes
import org.xml.sax.SAXParseException
import org.xml.sax.helpers.DefaultHandler

internal data class PptxCoreProperties(
    val title: String? = null,
    val author: String? = null,
    val subject: String? = null,
    val keywords: List<String> = emptyList(),
    val createdEpochMillis: Long? = null,
    val modifiedEpochMillis: Long? = null,
)

internal data class ParsedPptxDocument(
    val pages: List<Page>,
    val slideSize: PageSize,
    val slideCount: Int,
    val shapeCount: Int,
    val imageCount: Int,
    val textElementCount: Int,
    val characterCount: Int,
    val assets: List<DocumentAsset>,
    val title: String?,
    val unsupported: List<PptxUnsupportedFeature>,
    val warnings: List<String>,
)

/**
 * Streaming PresentationML parser for the production slide/text/basic-shape subset.
 *
 * It models slide order and size, title/body paragraphs with runs and bullets, preset-shape
 * geometry with fill/stroke, connectors, group transforms and inline embedded pictures. Charts,
 * tables, notes, layouts, themes, media, transitions and animations are reported rather than
 * extracted.
 */
internal class PptxDocumentParser(
    private val packageRef: PptxPackage,
    private val limits: PptxReadLimits,
    private val assetDirectory: File,
    private val imageExtractor: EmbeddedImageExtractor = NativeEmbeddedImageExtractor(),
    private val checkCancellation: () -> Unit,
) {
    private val unsupported = linkedMapOf<String, PptxUnsupportedFeature>()
    private val warnings = mutableListOf<String>()
    private val assets = mutableListOf<DocumentAsset>()
    private val imageAssetByPart = mutableMapOf<String, DocumentAsset>()
    private var extractedImageBytes = 0L

    private fun note(code: String, detail: String, part: String? = null) {
        unsupported.putIfAbsent(code, PptxUnsupportedFeature(code, detail, part))
    }

    fun parse(): ParsedPptxDocument {
        val presentation = readPresentation()
        val slideResults = presentation.slideParts.mapIndexed { index, partName ->
            parseSlide(index, partName)
        }
        val pages = slideResults.map { slide ->
            Page(
                id = "slide-${slide.index + 1}",
                index = slide.index,
                size = presentation.slideSize,
                elements = slide.elements,
                sourceMapping = SourceMapping(
                    sourceKind = SourceKind.PPTX,
                    packagePart = slide.partName,
                    elementRef = "p:sld",
                    extractionMethod = ExtractionMethod.NATIVE_STRUCTURE,
                ),
            )
        }
        return ParsedPptxDocument(
            pages = pages,
            slideSize = presentation.slideSize,
            slideCount = pages.size,
            shapeCount = slideResults.sumOf { it.shapeCount },
            imageCount = slideResults.sumOf { it.imageCount },
            textElementCount = slideResults.sumOf { it.textCount },
            characterCount = slideResults.sumOf { it.characterCount },
            assets = assets,
            title = slideResults.firstNotNullOfOrNull { it.title },
            unsupported = unsupported.values.toList(),
            warnings = warnings,
        )
    }

    private data class PresentationInfo(
        val slideParts: List<String>,
        val slideSize: PageSize,
    )

    private fun readPresentation(): PresentationInfo {
        val part = "ppt/presentation.xml"
        val stream = packageRef.openPart(part)
            ?: throw MalformedPptxPackageException("Package has no $part main part")
        val slideIds = mutableListOf<String>()
        var slideSize: PageSize? = null
        try {
            stream.use { input ->
                parsePptxXml(
                    input,
                    object : DefaultHandler() {
                        override fun startElement(
                            uri: String?,
                            localName: String?,
                            qName: String?,
                            attributes: Attributes,
                        ) {
                            when (localName ?: qName) {
                                "sldSz" -> {
                                    val cx = attributes.value("cx")?.toDoubleOrNull()
                                    val cy = attributes.value("cy")?.toDoubleOrNull()
                                    if (cx != null && cy != null && cx > 0 && cy > 0) {
                                        val widthPt = cx / EMU_PER_POINT
                                        val heightPt = cy / EMU_PER_POINT
                                        slideSize = PageSize(
                                            width = widthPt,
                                            height = heightPt,
                                            orientation = if (widthPt > heightPt) {
                                                PageOrientation.LANDSCAPE
                                            } else {
                                                PageOrientation.PORTRAIT
                                            },
                                        )
                                    }
                                }

                                "sldId" -> {
                                    attributes.value(R_NS, "id")?.let { slideIds += it }
                                }
                            }
                        }
                    },
                    checkCancellation,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: SAXParseException) {
            throw MalformedPptxPackageException(
                "$part is malformed at line ${error.lineNumber}",
                error,
            )
        }
        if (slideIds.isEmpty()) {
            throw MalformedPptxPackageException("Presentation has no slides")
        }
        if (slideIds.size > limits.maxSlideCount) {
            throw MalformedPptxPackageException(
                "Presentation has ${slideIds.size} slides; limit is ${limits.maxSlideCount}",
            )
        }
        val relationships = packageRef.relationshipsFor(part)
        val slideParts = slideIds.map { relationshipId ->
            val relationship = relationships[relationshipId]
                ?: throw MalformedPptxPackageException(
                    "Slide relationship '$relationshipId' is missing from presentation.xml.rels",
                )
            relationship.target
        }
        slideParts.forEach { slidePart ->
            if (!packageRef.hasPart(slidePart)) {
                throw MalformedPptxPackageException("Slide part '$slidePart' is missing")
            }
        }
        val themePart = packageRef.parts.firstOrNull { it.name.startsWith("ppt/theme/") }
        if (themePart != null) {
            note(
                "THEME_NOT_APPLIED",
                "Theme colors and fonts are not applied; only direct formatting is preserved.",
                themePart.name,
            )
        }
        val resolvedSize = slideSize
        if (resolvedSize == null) {
            note(
                "SLIDE_SIZE_DEFAULTED",
                "Slides have no explicit size; the OOXML default 10x7.5in is used.",
                part,
            )
        }
        return PresentationInfo(
            slideParts = slideParts,
            slideSize = resolvedSize ?: DEFAULT_SLIDE_SIZE,
        )
    }

    private data class SlideResult(
        val index: Int,
        val partName: String,
        val elements: List<DocumentElement>,
        val title: String?,
        val shapeCount: Int,
        val imageCount: Int,
        val textCount: Int,
        val characterCount: Int,
    )

    private fun parseSlide(
        index: Int,
        partName: String,
    ): SlideResult {
        val relationships = packageRef.relationshipsFor(partName)
        if (relationships.values.any { it.type.endsWith("/slideLayout") }) {
            note(
                "SLIDE_LAYOUT_NOT_APPLIED",
                "Slide layouts and masters are not applied; inherited placeholders and " +
                    "backgrounds are not imported.",
                partName,
            )
        }
        if (relationships.values.any { it.type.endsWith("/notesSlide") }) {
            note(
                "NOTES_SLIDE_NOT_IMPORTED",
                "Speaker notes are preserved as package parts but not imported.",
                partName,
            )
        }
        val stream = packageRef.openPart(partName)
            ?: throw MalformedPptxPackageException("Slide part '$partName' is missing")
        val parser = PptxSlideParser(
            slideNumber = index + 1,
            partName = partName,
            relationships = relationships,
            limits = limits,
            checkCancellation = checkCancellation,
            resolveImageAsset = ::resolveImageAsset,
            onUnsupported = ::note,
            onWarning = { warnings += it },
        )
        val parsed = try {
            stream.use { input -> parser.parse(input) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: SAXParseException) {
            throw MalformedPptxPackageException(
                "$partName is malformed at line ${error.lineNumber}",
                error,
            )
        }
        if (parsed.hidden) {
            note(
                "HIDDEN_SLIDE",
                "Hidden slides are imported like visible slides; visibility is reported only.",
                partName,
            )
        }
        return SlideResult(
            index = index,
            partName = partName,
            elements = parsed.elements,
            title = parsed.title,
            shapeCount = parsed.shapeCount,
            imageCount = parsed.imageCount,
            textCount = parsed.textCount,
            characterCount = parsed.characterCount,
        )
    }

    private fun resolveImageAsset(partName: String): String? {
        imageAssetByPart[partName]?.let { asset -> return asset.id }
        val remaining = limits.imageLimits.maxTotalImageBytes - extractedImageBytes
        if (remaining <= 0) {
            note(
                "EMBEDDED_IMAGE_TOO_LARGE",
                "Total embedded image byte limit reached; the image was not stored.",
                partName,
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
                    baseName = "pptx-image-${assets.size + 1}",
                    declaredMediaType = packageRef.contentTypeOf(partName),
                    limits = limits.imageLimits.copy(
                        maxImageBytes = minOf(limits.imageLimits.maxImageBytes, remaining),
                    ),
                    checkCancellation = checkCancellation,
                )
            }
        } catch (oversized: OversizedEmbeddedImageException) {
            note(
                "EMBEDDED_IMAGE_TOO_LARGE",
                "Embedded image exceeds the configured byte or pixel limit.",
                partName,
            )
            return null
        } catch (malformed: MalformedEmbeddedImageException) {
            note(
                "EMBEDDED_IMAGE_MALFORMED",
                "Embedded image header is unsupported or malformed; no asset was stored.",
                partName,
            )
            return null
        }
        extractedImageBytes += extracted.byteSize
        val asset = DocumentAsset(
            id = "pptx-image-${assets.size + 1}",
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
                engine = "pptx-native",
            ),
        )
        assets += asset
        imageAssetByPart[partName] = asset
        return asset.id
    }

    private companion object {
        val DEFAULT_SLIDE_SIZE = PageSize(
            width = 720.0,
            height = 540.0,
            orientation = PageOrientation.LANDSCAPE,
        )
    }
}

/** Reads `docProps/core.xml` without loading unrelated metadata parts. */
internal fun readPptxCoreProperties(
    packageRef: PptxPackage,
    checkCancellation: () -> Unit,
): PptxCoreProperties {
    val stream = packageRef.openPart("docProps/core.xml") ?: return PptxCoreProperties()
    val values = mutableMapOf<String, String>()
    try {
        stream.use { input ->
            parsePptxXml(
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
        return PptxCoreProperties()
    }
    return PptxCoreProperties(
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

private fun String.toEpochMillis(): Long? =
    runCatching { Instant.parse(this).toEpochMilli() }.getOrNull()

private const val EMU_PER_POINT = 12_700.0
private val TITLE_PLACEHOLDERS = setOf("title", "ctrTitle")

private val NATIVE_CONFIDENCE = Confidence.Reported(
    value = 1.0,
    scale = ConfidenceScale.PROBABILITY_0_1,
    source = ConfidenceSource.NATIVE,
)

/**
 * Streaming slide parser. Emits fixed-layout elements in document order. Group children are
 * transformed into slide coordinates and parented to a GROUP element that is emitted when the group
 * closes, so list order is not a strict paint order for grouped shapes.
 */
private class PptxSlideParser(
    private val slideNumber: Int,
    private val partName: String,
    private val relationships: Map<String, PptxRelationship>,
    private val limits: PptxReadLimits,
    private val checkCancellation: () -> Unit,
    private val resolveImageAsset: (String) -> String?,
    private val onUnsupported: (String, String, String?) -> Unit,
    private val onWarning: (String) -> Unit,
) {
    private val elements = mutableListOf<DocumentElement>()
    private val groups = mutableListOf<GroupFrame>()
    private var shape: ShapeFrame? = null
    private var order = 0
    private var elementId = 0
    private var shapeCount = 0
    private var imageCount = 0
    private var textCount = 0
    private var characterCount = 0
    private var hidden = false
    private var title: String? = null

    private var inShapeProperties = false
    private var inTextBody = false
    private var inLine = false
    private var inTransform = false
    private var inRun = false
    private var inTable = 0
    private var groupCounter = 0
    private var runText: StringBuilder? = null
    private var runProps = RunProperties()
    private var paragraph: ParagraphBuilder? = null

    data class ParsedSlide(
        val elements: List<DocumentElement>,
        val shapeCount: Int,
        val imageCount: Int,
        val textCount: Int,
        val characterCount: Int,
        val hidden: Boolean,
        val title: String?,
    )

    fun parse(input: InputStream): ParsedSlide {
        parsePptxXml(
            input,
            object : DefaultHandler() {
                override fun startElement(
                    uri: String?,
                    localName: String?,
                    qName: String?,
                    attributes: Attributes,
                ) {
                    checkCancellation()
                    onStart(localName ?: qName ?: return, attributes)
                }

                override fun endElement(uri: String?, localName: String?, qName: String?) {
                    checkCancellation()
                    onEnd(localName ?: qName ?: return)
                }

                override fun characters(ch: CharArray, start: Int, length: Int) {
                    checkCancellation()
                    val target = runText ?: return
                    characterCount += length
                    if (characterCount > limits.maxXmlCharacters) {
                        throw UnsafePptxPackageException(
                            "Slide text exceeds the configured character limit",
                        )
                    }
                    target.append(ch, start, length)
                }
            },
            checkCancellation,
        )
        return ParsedSlide(
            elements = elements,
            shapeCount = shapeCount,
            imageCount = imageCount,
            textCount = textCount,
            characterCount = characterCount,
            hidden = hidden,
            title = title,
        )
    }

    private fun onStart(name: String, attributes: Attributes) {
        if (inTable > 0) {
            if (name == "tbl") inTable += 1
            return
        }
        if (name == "tbl") {
            inTable = 1
            onUnsupported(
                "TABLE_NOT_EXTRACTED",
                "Table content and cell structure are not part of this slide/text/shape extraction.",
                partName,
            )
            return
        }
        when (name) {
            "sld" -> hidden = attributes.value("show") == "0"

            "sp" -> shape = SpFrame(id = attributes.value("id").orEmpty())
            "pic" -> shape = PicFrame(id = attributes.value("id").orEmpty())
            "graphicFrame" -> shape = GraphicFrame(id = attributes.value("id").orEmpty())
            "cxnSp" -> shape = ConnectorFrame(id = attributes.value("id").orEmpty())

            "grpSp" -> {
                groupCounter += 1
                groups += GroupFrame(id = "slide$slideNumber-grp-$groupCounter")
                shape = null
            }

            "cNvPr" -> shape?.let { current ->
                current.id = attributes.value("id") ?: current.id
                current.name = attributes.value("name") ?: current.name
                current.description = attributes.value("descr")
            }

            "ph" -> (shape as? SpFrame)?.placeholderType = attributes.value("type") ?: "body"

            "xfrm" -> {
                inTransform = true
                val target = shape ?: groups.lastOrNull()
                if (target != null && target.bounds == null) {
                    target.bounds = Bounds(0.0, 0.0, 0.0, 0.0, LengthUnit.POINT)
                }
            }

            "off" -> if (inTransform) {
                val offsetX = attributes.value("x")?.toDoubleOrNull()
                val offsetY = attributes.value("y")?.toDoubleOrNull()
                val target = shape ?: groups.lastOrNull()
                if (offsetX != null && offsetY != null && target != null) {
                    target.offsetX = offsetX / EMU_PER_POINT
                    target.offsetY = offsetY / EMU_PER_POINT
                    updateBounds(target)
                }
            }

            "ext" -> if (inTransform) {
                val extentX = attributes.value("cx")?.toDoubleOrNull()
                val extentY = attributes.value("cy")?.toDoubleOrNull()
                val target = shape ?: groups.lastOrNull()
                if (extentX != null && extentY != null && target != null) {
                    target.extentX = extentX / EMU_PER_POINT
                    target.extentY = extentY / EMU_PER_POINT
                    updateBounds(target)
                }
            }

            "chOff" -> groups.lastOrNull()?.let { group ->
                group.childOffsetX = attributes.value("x")?.toDoubleOrNull()
                    ?.div(EMU_PER_POINT) ?: group.childOffsetX
                group.childOffsetY = attributes.value("y")?.toDoubleOrNull()
                    ?.div(EMU_PER_POINT) ?: group.childOffsetY
            }

            "chExt" -> groups.lastOrNull()?.let { group ->
                group.childExtentX = attributes.value("cx")?.toDoubleOrNull()
                    ?.div(EMU_PER_POINT) ?: group.childExtentX
                group.childExtentY = attributes.value("cy")?.toDoubleOrNull()
                    ?.div(EMU_PER_POINT) ?: group.childExtentY
            }

            "spPr" -> inShapeProperties = true
            "prstGeom" -> {
                val preset = attributes.value("prst")
                val current = shape
                if (current != null && preset != null) {
                    current.preset = preset
                    current.hasGeometry = true
                }
            }

            "ln" -> if (inShapeProperties) {
                inLine = true
                val width = attributes.value("w")?.toDoubleOrNull()
                if (width != null) {
                    shape?.strokeWidthPt = width / EMU_PER_POINT
                }
            }

            "srgbClr" -> {
                val color = srgbColor(attributes)
                when {
                    inRun -> runProps = runProps.copy(colorArgb = color)
                    inLine -> shape?.strokeColorArgb = color
                    inShapeProperties && !inTextBody -> shape?.fillColorArgb = color
                }
            }

            "txBody" -> {
                inTextBody = true
                paragraph = null
            }

            "p" -> startParagraph()

            "pPr" -> paragraph?.let { builder ->
                builder.level = attributes.value("lvl")?.toIntOrNull() ?: 0
                builder.alignment = alignmentOf(attributes.value("algn"))
            }

            "buChar" -> paragraph?.let { builder ->
                builder.bullet = true
                builder.ordered = false
                builder.marker = attributes.value("char")
            }

            "buAutoNum" -> paragraph?.let { builder ->
                builder.bullet = true
                builder.ordered = true
            }

            "r" -> if (paragraph != null) {
                inRun = true
                runProps = RunProperties()
                runText = StringBuilder()
            }

            "rPr" -> if (inRun) {
                runProps = runProps.copy(
                    bold = attributes.value("b")?.let { truthy(it) },
                    italic = attributes.value("i")?.let { truthy(it) },
                    underline = attributes.value("u")?.let { it != "none" },
                    fontSizePt = attributes.value("sz")?.toDoubleOrNull()?.div(100.0),
                )
            }

            "t" -> if (inRun) runText = StringBuilder()

            "br" -> if (paragraph != null) {
                runText = (runText ?: StringBuilder()).append('\n')
            }

            "fld" -> onUnsupported(
                "SLIDE_FIELD",
                "Slide fields (dates, slide numbers) are reported but not resolved.",
                partName,
            )

            "blip" -> (shape as? PicFrame)?.let { picture ->
                picture.imageRelationshipId = attributes.value(R_NS, "embed")
                    ?: attributes.value(R_NS, "link")
            }

            "videoFile", "audioFile" -> {
                (shape as? PicFrame)?.mediaLink = true
                onUnsupported(
                    "MEDIA_CLIP",
                    "Embedded audio/video clips are reported but not extracted.",
                    partName,
                )
            }

            "chart" -> (shape as? GraphicFrame)?.let { frame ->
                frame.chartRelationshipId = attributes.value(R_NS, "id")
            }

            "graphicData" -> {
                val uri = attributes.value("uri").orEmpty()
                when {
                    uri.contains("/diagram") -> onUnsupported(
                        "SMARTART",
                        "SmartArt diagrams are reported as a graphic frame but not expanded.",
                        partName,
                    )

                    uri.contains("/oleObject") -> onUnsupported(
                        "OLE_EMBEDDED",
                        "Embedded OLE objects are reported but not extracted.",
                        partName,
                    )
                }
            }

            "transition" -> onUnsupported(
                "SLIDE_TRANSITION",
                "Slide transitions are reported but not modeled.",
                partName,
            )

            "timing" -> onUnsupported(
                "ANIMATION",
                "Slide animations are reported but not modeled.",
                partName,
            )
        }
    }

    private fun onEnd(name: String) {
        if (inTable > 0) {
            if (name == "tbl") inTable -= 1
            return
        }
        when (name) {
            "p" -> finishParagraph()
            "br" -> {
                commitRunText()
                if (!inRun) runText = null
            }

            "r" -> {
                commitRunText()
                inRun = false
            }

            "t" -> commitRunText()

            "txBody" -> inTextBody = false
            "spPr" -> inShapeProperties = false
            "ln" -> inLine = false
            "xfrm" -> inTransform = false

            "sp", "pic", "graphicFrame", "cxnSp" -> {
                val finished = shape
                shape = null
                finished?.let { emitShape(it) }
            }

            "grpSp" -> {
                val group = groups.removeLastOrNull() ?: return
                emitGroup(group)
            }
        }
    }

    private fun updateBounds(target: ShapeFrame) {
        if (target.extentX <= 0.0 && target.extentY <= 0.0) {
            target.bounds = null
            return
        }
        target.bounds = Bounds(
            x = target.offsetX,
            y = target.offsetY,
            width = target.extentX,
            height = target.extentY,
            unit = LengthUnit.POINT,
        )
    }

    private fun startParagraph() {
        val textShape = shape as? SpFrame ?: return
        paragraph = ParagraphBuilder(
            sequence = textShape.paragraphs.size + 1,
            shapeRef = "p:sp#${textShape.id}",
        )
    }

    private fun commitRunText() {
        val text = runText ?: return
        runText = null
        if (text.isEmpty()) return
        val builder = paragraph ?: return
        builder.runs += PendingRun(
            text = text.toString(),
            style = runProps.toInlineStyle(),
            sourceMapping = sourceMapping(builder.nextRunRef()),
        )
    }

    private fun finishParagraph() {
        val builder = paragraph ?: return
        paragraph = null
        if (builder.runs.isEmpty() && builder.marker == null) return
        val textShape = shape as? SpFrame ?: return
        textShape.paragraphs += builder
    }

    private fun emitShape(frame: ShapeFrame) {
        val parent = groups.lastOrNull()
        val chain = groups.toList()
        when (frame) {
            is SpFrame -> emitTextShape(frame, parent, chain)
            is PicFrame -> emitPicture(frame, parent, chain)
            is ConnectorFrame -> emitConnector(frame, parent, chain)
            is GraphicFrame -> emitGraphicFrame(frame)
            is GroupFrame -> Unit
        }
    }

    private fun emitTextShape(frame: SpFrame, parent: GroupFrame?, chain: List<GroupFrame>) {
        val bounds = transformBounds(frame.bounds, chain)
        val isTitle = frame.placeholderType in TITLE_PLACEHOLDERS
        val isPlaceholder = frame.placeholderType != null
        val sourceRef = "p:sp#${frame.id}"
        val childIds = mutableListOf<String>()
        var shapeElementId: String? = null
        if (frame.hasGeometry && (!isPlaceholder || frame.paragraphs.isEmpty())) {
            val id = nextElementId()
            shapeElementId = id
            childIds += id
            elements += DocumentElement(
                id = id,
                type = ElementType.SHAPE,
                parentId = parent?.id,
                order = nextOrder(),
                layoutMode = LayoutMode.FIXED,
                bounds = bounds,
                shape = ShapePayload(
                    kind = shapeKindOf(frame.preset),
                    fillColorArgb = frame.fillColorArgb,
                    strokeColorArgb = frame.strokeColorArgb,
                    strokeWidthPt = frame.strokeWidthPt,
                ),
                sourceMapping = sourceMapping(sourceRef),
                confidence = NATIVE_CONFIDENCE,
                extensions = frame.preset?.let { preset ->
                    buildJsonObject { put("presetGeometry", JsonPrimitive(preset)) }
                } ?: emptyMap(),
            )
            shapeCount += 1
        }

        frame.paragraphs.forEachIndexed { index, paragraphBuilder ->
            val payload = paragraphBuilder.toTextPayload()
            val isHeading = isTitle && index == 0
            val id = nextElementId()
            childIds += id
            elements += DocumentElement(
                id = id,
                type = if (isHeading) ElementType.HEADING else ElementType.PARAGRAPH,
                parentId = shapeElementId ?: parent?.id,
                order = nextOrder(),
                layoutMode = LayoutMode.FIXED,
                bounds = bounds,
                style = paragraphBuilder.alignment?.let { alignment ->
                    ElementStyle(inline = InlineStyle(alignment = alignment))
                },
                text = payload.copy(role = if (isTitle) TextRole.TITLE else TextRole.BODY),
                sourceMapping = sourceMapping("$sourceRef/a:p[${index + 1}]"),
                confidence = NATIVE_CONFIDENCE,
                editability = Editability.NATIVE,
            )
            textCount += 1
            if (isTitle && title == null) {
                title = payload.plainText.takeIf { it.isNotBlank() }
            }
        }

        if (parent != null) parent.childElementIds += childIds
    }

    private fun emitPicture(
        frame: PicFrame,
        parent: GroupFrame?,
        chain: List<GroupFrame>,
    ) {
        if (frame.mediaLink) {
            onUnsupported(
                "MEDIA_CLIP",
                "Picture frame hosts an audio/video clip; the clip is not extracted.",
                partName,
            )
            return
        }
        val relationshipId = frame.imageRelationshipId
        val relationship = relationshipId?.let { relationships[it] }
        when {
            relationship == null -> onWarning(
                "Picture relationship '$relationshipId' is missing",
            )

            relationship.isExternal -> onUnsupported(
                "EXTERNAL_IMAGE",
                "Linked external images are not fetched for privacy and offline safety.",
                partName,
            )

            else -> {
                val assetId = resolveImageAsset(relationship.target) ?: return
                val id = nextElementId()
                val bounds = transformBounds(frame.bounds, chain)
                elements += DocumentElement(
                    id = id,
                    type = ElementType.IMAGE,
                    parentId = parent?.id,
                    order = nextOrder(),
                    layoutMode = LayoutMode.FIXED,
                    bounds = bounds,
                    image = ImagePayload(
                        assetId = assetId,
                        altText = frame.description,
                        title = frame.name,
                        fit = ImageFit.CONTAIN,
                        sourceBounds = bounds,
                    ),
                    sourceMapping = sourceMapping("p:pic#${frame.id}"),
                    confidence = NATIVE_CONFIDENCE,
                    editability = Editability.NATIVE,
                )
                imageCount += 1
                parent?.childElementIds?.add(id)
            }
        }
    }

    private fun emitConnector(
        frame: ConnectorFrame,
        parent: GroupFrame?,
        chain: List<GroupFrame>,
    ) {
        val id = nextElementId()
        elements += DocumentElement(
            id = id,
            type = ElementType.SHAPE,
            parentId = parent?.id,
            order = nextOrder(),
            layoutMode = LayoutMode.FIXED,
            bounds = transformBounds(frame.bounds, chain),
            shape = ShapePayload(
                kind = ShapeKind.LINE,
                strokeColorArgb = frame.strokeColorArgb,
                strokeWidthPt = frame.strokeWidthPt,
            ),
            sourceMapping = sourceMapping("p:cxnSp#${frame.id}"),
            confidence = NATIVE_CONFIDENCE,
        )
        shapeCount += 1
        parent?.childElementIds?.add(id)
    }

    private fun emitGraphicFrame(frame: GraphicFrame) {
        if (frame.chartRelationshipId != null) {
            onUnsupported(
                "CHART_NOT_EXTRACTED",
                "Chart data and formatting are not part of this slide/text/shape extraction.",
                partName,
            )
        }
    }

    private fun emitGroup(group: GroupFrame) {
        val parentChain = groups.toList()
        val id = group.id
        elements += DocumentElement(
            id = id,
            type = ElementType.GROUP,
            parentId = parentChain.lastOrNull()?.id,
            order = nextOrder(),
            layoutMode = LayoutMode.FIXED,
            bounds = transformBounds(group.bounds, parentChain),
            group = GroupPayload(childElementIds = group.childElementIds),
            sourceMapping = sourceMapping("p:grpSp#${group.id}"),
            confidence = NATIVE_CONFIDENCE,
        )
        parentChain.lastOrNull()?.childElementIds?.add(id)
    }

    private fun transformBounds(bounds: Bounds?, chain: List<GroupFrame>): Bounds? {
        if (bounds == null) return null
        var result: Bounds = bounds
        chain.asReversed().forEach { group ->
            val childWidth = group.childExtentX
            val childHeight = group.childExtentY
            val scaleX = if (childWidth > 0) group.extentX / childWidth else 1.0
            val scaleY = if (childHeight > 0) group.extentY / childHeight else 1.0
            result = result.copy(
                x = group.offsetX + (result.x - group.childOffsetX) * scaleX,
                y = group.offsetY + (result.y - group.childOffsetY) * scaleY,
                width = result.width * scaleX,
                height = result.height * scaleY,
            )
        }
        return result.copy(
            width = result.width.coerceAtLeast(0.0),
            height = result.height.coerceAtLeast(0.0),
        )
    }

    private fun nextOrder(): Int = order++

    private fun nextElementId(): String = "slide$slideNumber-el-${++elementId}"

    private fun sourceMapping(elementRef: String): SourceMapping = SourceMapping(
        sourceKind = SourceKind.PPTX,
        packagePart = partName,
        elementRef = elementRef,
        extractionMethod = ExtractionMethod.NATIVE_STRUCTURE,
    )

    private fun srgbColor(attributes: Attributes): Long? {
        val value = attributes.value("val") ?: return null
        val rgb = value.toLongOrNull(16) ?: return null
        return 0xFF000000L or rgb
    }

    private fun truthy(value: String): Boolean = value == "1" || value == "true"

    private fun alignmentOf(value: String?): TextAlignment? = when (value) {
        "l", "left" -> TextAlignment.START
        "ctr", "center" -> TextAlignment.CENTER
        "r", "right" -> TextAlignment.END
        "just", "justify" -> TextAlignment.JUSTIFY
        else -> null
    }

    private fun shapeKindOf(preset: String?): ShapeKind = when (preset) {
        "rect", "roundRect", "flowChartProcess" -> ShapeKind.RECTANGLE
        "ellipse" -> ShapeKind.ELLIPSE
        "line", "straightConnector1" -> ShapeKind.LINE
        null -> ShapeKind.UNKNOWN
        else -> ShapeKind.OTHER
    }

    private sealed class ShapeFrame(var id: String) {
        var name: String? = null
        var description: String? = null
        var bounds: Bounds? = null
        var offsetX = 0.0
        var offsetY = 0.0
        var extentX = 0.0
        var extentY = 0.0
        var preset: String? = null
        var hasGeometry = false
        var fillColorArgb: Long? = null
        var strokeColorArgb: Long? = null
        var strokeWidthPt: Double? = null
    }

    private class SpFrame(id: String) : ShapeFrame(id) {
        var placeholderType: String? = null
        val paragraphs = mutableListOf<ParagraphBuilder>()
    }

    private class PicFrame(id: String) : ShapeFrame(id) {
        var imageRelationshipId: String? = null
        var mediaLink: Boolean = false
    }

    private class ConnectorFrame(id: String) : ShapeFrame(id)

    private class GraphicFrame(id: String) : ShapeFrame(id) {
        var chartRelationshipId: String? = null
    }

    private class GroupFrame(id: String) : ShapeFrame(id) {
        val childElementIds = mutableListOf<String>()
        var childOffsetX = 0.0
        var childOffsetY = 0.0
        var childExtentX = 0.0
        var childExtentY = 0.0
    }

    private data class RunProperties(
        val bold: Boolean? = null,
        val italic: Boolean? = null,
        val underline: Boolean? = null,
        val fontSizePt: Double? = null,
        val colorArgb: Long? = null,
    ) {
        fun toInlineStyle(): InlineStyle? {
            if (
                bold == null && italic == null && underline == null &&
                fontSizePt == null && colorArgb == null
            ) {
                return null
            }
            return InlineStyle(
                bold = bold,
                italic = italic,
                underline = underline,
                fontSizePt = fontSizePt,
                colorArgb = colorArgb,
            )
        }
    }

    private data class PendingRun(
        val text: String,
        val style: InlineStyle?,
        val sourceMapping: SourceMapping,
    )

    private class ParagraphBuilder(
        private val sequence: Int,
        private val shapeRef: String,
    ) {
        val runs = mutableListOf<PendingRun>()
        var level = 0
        var bullet = false
        var ordered = false
        var marker: String? = null
        var alignment: TextAlignment? = null
        private var runSequence = 0

        fun nextRunRef(): String = "$shapeRef/a:p[$sequence]/a:r[${++runSequence}]"

        fun toTextPayload(): TextPayload = TextPayload(
            plainText = runs.joinToString("") { it.text },
            runs = runs.map { run ->
                TextRun(
                    text = run.text,
                    style = run.style,
                    sourceMapping = run.sourceMapping,
                )
            },
            direction = TextDirection.AUTO,
            listInfo = if (bullet) {
                ListInfo(ordered = ordered, level = level, marker = marker)
            } else {
                null
            },
        )
    }
}
