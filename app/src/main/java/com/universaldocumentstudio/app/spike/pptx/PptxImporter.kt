package com.universaldocumentstudio.app.spike.pptx

import com.universaldocumentstudio.app.domain.ir.AssetKind
import com.universaldocumentstudio.app.domain.ir.Bounds
import com.universaldocumentstudio.app.domain.ir.ChartKind
import com.universaldocumentstudio.app.domain.ir.ChartPayload
import com.universaldocumentstudio.app.domain.ir.ChartSeries
import com.universaldocumentstudio.app.domain.ir.Confidence
import com.universaldocumentstudio.app.domain.ir.ConfidenceScale
import com.universaldocumentstudio.app.domain.ir.ConfidenceSource
import com.universaldocumentstudio.app.domain.ir.DocumentAsset
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.DocumentIrValidator
import com.universaldocumentstudio.app.domain.ir.DocumentMetadata
import com.universaldocumentstudio.app.domain.ir.DocumentSettings
import com.universaldocumentstudio.app.domain.ir.Editability
import com.universaldocumentstudio.app.domain.ir.ElementStyle
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.ExtractionMethod
import com.universaldocumentstudio.app.domain.ir.GroupPayload
import com.universaldocumentstudio.app.domain.ir.ImagePayload
import com.universaldocumentstudio.app.domain.ir.InlineStyle
import com.universaldocumentstudio.app.domain.ir.LayoutMode
import com.universaldocumentstudio.app.domain.ir.LengthUnit
import com.universaldocumentstudio.app.domain.ir.ListInfo
import com.universaldocumentstudio.app.domain.ir.Page
import com.universaldocumentstudio.app.domain.ir.PageOrientation
import com.universaldocumentstudio.app.domain.ir.PageSize
import com.universaldocumentstudio.app.domain.ir.RevisionInfo
import com.universaldocumentstudio.app.domain.ir.ShapeKind
import com.universaldocumentstudio.app.domain.ir.ShapePayload
import com.universaldocumentstudio.app.domain.ir.SourceInfo
import com.universaldocumentstudio.app.domain.ir.SourceKind
import com.universaldocumentstudio.app.domain.ir.SourceMapping
import com.universaldocumentstudio.app.domain.ir.SourceType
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
import java.io.File
import java.security.MessageDigest
import java.time.Instant

/**
 * P0.7 PPTX feasibility importer. Not production code and not wired into the UI.
 *
 * Parses presentation order and slide size, per-slide relationships, text runs, preset shapes,
 * pictures, chart parts and tables into Document IR v1 fixed-layout pages. Layouts, masters, themes,
 * notes, animations and media clips are reported rather than applied.
 */
object PptxImporter {

    fun import(
        file: File,
        limits: PptxReadLimits = PptxReadLimits(),
        preserveUnknownPartsTo: File? = null,
    ): PptxImportResult {
        val startedAt = System.nanoTime()
        val sourceHash = sha256OfFile(file)
        PptxPackage.open(file, limits).use { packageRef ->
            val session = PptxSession(
            packageRef = packageRef,
            limits = limits,
            fileName = file.name,
            sourceHash = sourceHash,
            fileLength = file.length(),
        )
            val result = session.run(preserveUnknownPartsTo)
            return result.copy(
                stats = result.stats.copy(
                    elapsedMs = (System.nanoTime() - startedAt) / 1_000_000L,
                ),
            )
        }
    }

    private fun sha256OfFile(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHex()
    }
}

private class PptxSession(
    private val packageRef: PptxPackage,
    private val limits: PptxReadLimits,
    private val fileName: String,
    private val sourceHash: String,
    private val fileLength: Long,
) {
    private val unsupported = linkedMapOf<String, PptxUnsupportedFeature>()
    private val warnings = mutableListOf<String>()
    private val assets = mutableListOf<DocumentAsset>()
    private val assetByPart = mutableMapOf<String, DocumentAsset>()

    private var shapeCounter = 0
    private var textCounter = 0
    private var imageCounter = 0
    private var chartCounter = 0
    private var tableCounter = 0
    private var characterCount = 0

    fun run(preserveUnknownPartsTo: File?): PptxImportResult {
        val presentation = readPresentation()
        val slideSize = presentation.slideSize ?: DEFAULT_SLIDE_SIZE
        val slideResults = presentation.slideParts.mapIndexed { index, slidePart ->
            parseSlide(index, slidePart, slideSize)
        }
        val core = readCoreProperties()
        val title = core.title
            ?: slideResults.firstNotNullOfOrNull { it.title }
            ?: fileName.substringBeforeLast('.')

        val pages = slideResults.map { slide ->
            Page(
                id = "slide-${slide.index + 1}",
                index = slide.index,
                size = slideSize,
                elements = slide.elements,
                sourceMapping = SourceMapping(
                    sourceKind = SourceKind.PPTX,
                    packagePart = slide.partName,
                    elementRef = "p:sld",
                    extractionMethod = ExtractionMethod.NATIVE_STRUCTURE,
                ),
            )
        }

        val document = DocumentIr(
            documentId = "pptx-spike-${sourceHash.take(16)}",
            title = title,
            sourceInfo = SourceInfo(
                sourceType = SourceType.PPTX,
                displayName = fileName,
                mimeType = PPTX_MIME_TYPE,
                sizeBytes = fileLength,
                contentHash = sourceHash,
                pageCount = pages.size,
                originalUnits = "EMU",
            ),
            documentSettings = DocumentSettings(
                defaultLayoutMode = LayoutMode.FIXED,
                pageSize = slideSize,
            ),
            pages = pages,
            assets = assets,
            metadata = DocumentMetadata(
                author = core.author,
                subject = core.subject,
                keywords = core.keywords,
                createdAtEpochMillis = core.createdEpochMillis,
                modifiedAtEpochMillis = core.modifiedEpochMillis,
            ),
            revisionInfo = RevisionInfo(
                revisionId = "rev-1",
                createdAtEpochMillis = System.currentTimeMillis(),
                createdBy = "pptx-spike",
                note = "P0.7 PPTX OOXML feasibility import",
            ),
        )

        val validation = DocumentIrValidator.validate(document)
        val validationWarnings = if (validation.isEmpty()) {
            emptyList()
        } else {
            listOf(
                "Document IR validation reported ${validation.size} issue(s): " +
                    validation.joinToString("; ") { "${it.path}: ${it.message}" },
            )
        }
        val preserved = preserveUnknownPartsTo?.let { target ->
            packageRef.preserveParts(target)
        }.orEmpty()

        return PptxImportResult(
            document = document,
            parts = packageRef.parts,
            unsupportedFeatures = unsupported.values.toList(),
            warnings = warnings + validationWarnings,
            stats = PptxImportStats(
                partCount = packageRef.parts.size,
                unknownPartCount = packageRef.parts.count { !it.isKnown },
                slideCount = pages.size,
                shapeCount = shapeCounter,
                textElementCount = textCounter,
                imageCount = imageCounter,
                chartCount = chartCounter,
                tableCount = tableCounter,
                characterCount = characterCount,
                elapsedMs = 0,
            ),
            preservedUnknownParts = preserved,
        )
    }

    private fun note(code: String, detail: String, part: String? = null) {
        unsupported.putIfAbsent(code, PptxUnsupportedFeature(code, detail, part))
    }

    private data class PresentationInfo(
        val slideParts: List<String>,
        val slideSize: PageSize?,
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
                )
            }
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
        if (relationships.values.any { it.type.endsWith("/theme") }) {
            note(
                "THEME_NOT_APPLIED",
                "Theme colors and fonts are not applied; direct formatting is preserved.",
                "ppt/theme/theme1.xml",
            )
        }
        return PresentationInfo(slideParts, slideSize)
    }

    private data class SlideResult(
        val index: Int,
        val partName: String,
        val elements: List<DocumentElement>,
        val title: String?,
        val hidden: Boolean,
    )

    private fun parseSlide(
        index: Int,
        partName: String,
        slideSize: PageSize,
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
            onUnsupported = ::note,
            onWarning = { warnings += it },
            onAssetNeeded = ::assetFor,
            onChartNeeded = ::parseChart,
        )
        val parsed = try {
            stream.use { input -> parser.parse(input) }
        } catch (error: SAXParseException) {
            throw MalformedPptxPackageException(
                "$partName is malformed at line ${error.lineNumber}",
                error,
            )
        }
        shapeCounter += parsed.shapeCount
        textCounter += parsed.textCount
        imageCounter += parsed.imageCount
        chartCounter += parsed.chartCount
        tableCounter += parsed.tableCount
        characterCount += parsed.characterCount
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
            hidden = parsed.hidden,
        )
    }

    private data class CoreProperties(
        val title: String? = null,
        val author: String? = null,
        val subject: String? = null,
        val keywords: List<String> = emptyList(),
        val createdEpochMillis: Long? = null,
        val modifiedEpochMillis: Long? = null,
    )

    private fun readCoreProperties(): CoreProperties {
        val stream = packageRef.openPart("docProps/core.xml") ?: return CoreProperties()
        val values = mutableMapOf<String, String>()
        try {
            stream.use { input ->
                parsePptxXml(
                    input,
                    object : DefaultHandler() {
                        private val buffer = StringBuilder()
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
                                buffer.setLength(0)
                            }
                        }

                        override fun characters(ch: CharArray, start: Int, length: Int) {
                            if (capture != null) buffer.append(ch, start, length)
                        }

                        override fun endElement(uri: String?, localName: String?, qName: String?) {
                            val name = localName ?: qName
                            if (name != null && name == capture) {
                                values[name] = buffer.toString()
                                capture = null
                            }
                        }
                    },
                )
            }
        } catch (_: SAXParseException) {
            return CoreProperties()
        }
        return CoreProperties(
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

    private fun assetFor(partName: String): DocumentAsset? =
        assetByPart[partName] ?: createAsset(partName)?.also { assetByPart[partName] = it }

    private fun createAsset(partName: String): DocumentAsset? {
        val stream = packageRef.openPart(partName)
        if (stream == null) {
            warnings += "Referenced media part '$partName' is missing"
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
        val asset = DocumentAsset(
            id = "asset-media-${assets.size + 1}",
            kind = AssetKind.EMBEDDED_IMAGE,
            storageRef = "pptx:$partName",
            mediaType = packageRef.contentTypeOf(partName),
            byteSize = total,
            sha256 = digest.digest().toHex(),
            widthPx = dimensions?.first,
            heightPx = dimensions?.second,
        )
        assets += asset
        return asset
    }

    private fun parseChart(partName: String): ChartPayload? {
        val stream = packageRef.openPart(partName)
        if (stream == null) {
            warnings += "Chart part '$partName' is missing"
            return null
        }
        val series = mutableListOf<ChartSeries>()
        val titleBuffer = StringBuilder()
        var kind = ChartKind.UNKNOWN
        var inTitle = 0
        var txDepth = 0
        var catDepth = 0
        var valDepth = 0
        var currentSeries: ChartSeriesBuilder? = null
        var firstCategories: Map<Int, String> = emptyMap()
        var currentIndex = -1
        var textBuffer: StringBuilder? = null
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
                                "barChart" -> kind = ChartKind.BAR
                                "pieChart", "doughnutChart" -> kind = ChartKind.PIE
                                "lineChart" -> kind = ChartKind.LINE
                                "areaChart" -> kind = ChartKind.AREA
                                "scatterChart" -> kind = ChartKind.SCATTER
                                "title" -> inTitle += 1
                                "ser" -> currentSeries = ChartSeriesBuilder()
                                "tx" -> txDepth += 1
                                "cat" -> catDepth += 1
                                "val" -> valDepth += 1
                                "pt" -> currentIndex =
                                    attributes.value("idx")?.toIntOrNull() ?: -1
                                "v" -> textBuffer = StringBuilder()
                                "t" -> if (inTitle > 0) textBuffer = StringBuilder()
                            }
                        }

                        override fun characters(ch: CharArray, start: Int, length: Int) {
                            textBuffer?.append(ch, start, length)
                        }

                        override fun endElement(uri: String?, localName: String?, qName: String?) {
                            when (localName ?: qName) {
                                "v" -> {
                                    val text = textBuffer?.toString()
                                    textBuffer = null
                                    if (text == null) return
                                    when {
                                        inTitle > 0 -> titleBuffer.append(text)
                                        txDepth > 0 -> {
                                    if (currentSeries != null) currentSeries?.name = text
                                }
                                        catDepth > 0 -> if (currentIndex >= 0) {
                                            currentSeries?.categories?.put(currentIndex, text)
                                        }

                                        valDepth > 0 -> if (currentIndex >= 0) {
                                            currentSeries?.values?.put(
                                                currentIndex,
                                                text.toDoubleOrNull(),
                                            )
                                        }
                                    }
                                }

                                "t" -> {
                                    val text = textBuffer?.toString()
                                    textBuffer = null
                                    if (inTitle > 0 && text != null) titleBuffer.append(text)
                                }

                                "ser" -> currentSeries?.let { builder ->
                                    if (series.isEmpty()) {
                                        firstCategories = builder.categories.toMap()
                                    }
                                    series += builder.toSeries(series.size + 1)
                                }.also { currentSeries = null }

                                "title" -> if (inTitle > 0) inTitle -= 1
                                "tx" -> if (txDepth > 0) txDepth -= 1
                                "cat" -> if (catDepth > 0) catDepth -= 1
                                "val" -> if (valDepth > 0) valDepth -= 1
                            }
                        }
                    },
                )
            }
        } catch (_: SAXParseException) {
            warnings += "Chart part '$partName' is malformed"
            return null
        }
        if (series.isEmpty()) return null
        val categories = firstCategories.toSortedMap().values.toList()
        return ChartPayload(
            kind = kind,
            title = titleBuffer.toString().takeIf { it.isNotBlank() },
            categories = categories,
            series = series,
        )
    }

    private class ChartSeriesBuilder {
        var name: String? = null
        val categories = mutableMapOf<Int, String>()
        val values = mutableMapOf<Int, Double?>()

        fun toSeries(fallbackIndex: Int): ChartSeries = ChartSeries(
            name = name ?: "Series $fallbackIndex",
            values = values.toSortedMap().values.toList(),
        )
    }

    private companion object {
        val DEFAULT_SLIDE_SIZE = PageSize(960.0, 540.0, orientation = PageOrientation.LANDSCAPE)
        val CORE_FIELDS = setOf(
            "title", "creator", "subject", "keywords", "created", "modified",
        )
    }
}

private const val EMU_PER_POINT = 12_700.0
private const val PPTX_MIME_TYPE =
    "application/vnd.openxmlformats-officedocument.presentationml.presentation"

private fun String.toEpochMillis(): Long? =
    runCatching { Instant.parse(this).toEpochMilli() }.getOrNull()

private fun pngDimensions(header: ByteArray, length: Int): Pair<Int, Int>? {
    if (length < 24) return null
    val signature = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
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

/**
 * Streaming slide parser for the spike. Emits fixed-layout elements in document order. Group
 * children are transformed into slide coordinates and parented to a GROUP element that is emitted
 * when the group closes, so list order is not a strict paint order for grouped shapes.
 */
private class PptxSlideParser(
    private val slideNumber: Int,
    private val partName: String,
    private val relationships: Map<String, PptxRelationship>,
    private val limits: PptxReadLimits,
    private val onUnsupported: (String, String, String?) -> Unit,
    private val onWarning: (String) -> Unit,
    private val onAssetNeeded: (String) -> DocumentAsset?,
    private val onChartNeeded: (String) -> ChartPayload?,
) {
    private val elements = mutableListOf<DocumentElement>()
    private val groups = mutableListOf<GroupFrame>()
    private var shape: ShapeFrame? = null
    private var order = 0
    private var elementId = 0
    private var shapeCount = 0
    private var textCount = 0
    private var imageCount = 0
    private var chartCount = 0
    private var tableCount = 0
    private var characterCount = 0
    private var hidden = false
    private var title: String? = null

    private var inShapeProperties = false
    private var inTextBody = false
    private var inLine = false
    private var inTransform = false
    private var inRun = false
    private var groupCounter = 0
    private var runText: StringBuilder? = null
    private var runProps = RunProperties()
    private var paragraph: ParagraphBuilder? = null
    private var cell: TableCellBuilder? = null

    data class ParsedSlide(
        val elements: List<DocumentElement>,
        val shapeCount: Int,
        val textCount: Int,
        val imageCount: Int,
        val chartCount: Int,
        val tableCount: Int,
        val characterCount: Int,
        val hidden: Boolean,
        val title: String?,
    )

    fun parse(input: java.io.InputStream): ParsedSlide {
        parsePptxXml(
            input,
            object : DefaultHandler() {
                override fun startElement(
                    uri: String?,
                    localName: String?,
                    qName: String?,
                    attributes: Attributes,
                ) {
                    onStart(localName ?: qName ?: return, attributes)
                }

                override fun endElement(uri: String?, localName: String?, qName: String?) {
                    onEnd(localName ?: qName ?: return)
                }

                override fun characters(ch: CharArray, start: Int, length: Int) {
                    val target = runText ?: return
                    characterCount += length
                    if (characterCount > limits.maxXmlCharacters) {
                        throw MalformedPptxPackageException(
                            "Slide text exceeds ${limits.maxXmlCharacters} characters",
                        )
                    }
                    target.append(ch, start, length)
                }
            },
        )
        return ParsedSlide(
            elements = elements,
            shapeCount = shapeCount,
            textCount = textCount,
            imageCount = imageCount,
            chartCount = chartCount,
            tableCount = tableCount,
            characterCount = characterCount,
            hidden = hidden,
            title = title,
        )
    }

    private fun onStart(name: String, attributes: Attributes) {
        when (name) {
            "sld" -> hidden = attributes.value("show") == "0"

            "sp" -> shape = SpFrame(id = attributes.value("id").orEmpty())
            "pic" -> shape = PicFrame(id = attributes.value("id").orEmpty())
            "graphicFrame" -> shape = GraphicFrame(id = attributes.value("id").orEmpty())
            "cxnSp" -> shape = ConnectorFrame(id = attributes.value("id").orEmpty())

            "grpSp" -> {
                groupCounter += 1
                groups += GroupFrame(id = "grp-$groupCounter")
                shape = null
            }

            "cNvPr" -> {
                val current = shape
                if (current != null) {
                    current.id = attributes.value("id") ?: current.id
                    current.name = attributes.value("name") ?: current.name
                    current.description = attributes.value("descr")
                }
            }

            "ph" -> (shape as? SpFrame)?.placeholderType = attributes.value("type")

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
                group.childOffsetX = attributes.value("x")?.toDoubleOrNull()?.div(EMU_PER_POINT)
                    ?: group.childOffsetX
                group.childOffsetY = attributes.value("y")?.toDoubleOrNull()?.div(EMU_PER_POINT)
                    ?: group.childOffsetY
            }

            "chExt" -> groups.lastOrNull()?.let { group ->
                group.childExtentX = attributes.value("cx")?.toDoubleOrNull()?.div(EMU_PER_POINT)
                    ?: group.childExtentX
                group.childExtentY = attributes.value("cy")?.toDoubleOrNull()?.div(EMU_PER_POINT)
                    ?: group.childExtentY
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

            "solidFill" -> Unit
            "srgbClr" -> {
                val color = attributes.value("val")?.toLongOrNull(16)?.let { 0xFF000000L or it }
                when {
                    inRun -> runProps = runProps.copy(colorArgb = color)
                    inShapeProperties && !inTextBody && inLine ->
                        shape?.strokeColorArgb = color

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
                    bold = attributes.value("b")?.let { it == "1" || it == "true" },
                    italic = attributes.value("i")?.let { it == "1" || it == "true" },
                    underline = attributes.value("u")?.let { it != "none" },
                    fontSizePt = attributes.value("sz")?.toDoubleOrNull()?.div(100.0),
                )
            }

            "t" -> if (inRun) runText = StringBuilder()

            "fld" -> onUnsupported(
                "SLIDE_FIELD",
                "Slide fields (dates, slide numbers) are flattened to their cached text.",
                partName,
            )

            "blip" -> (shape as? PicFrame)?.let { picture ->
                val embed = attributes.value(R_NS, "embed")
                if (embed != null) picture.imageRelationshipId = embed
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

            "tbl" -> (shape as? GraphicFrame)?.let { frame ->
                frame.table = TableBuilder()
            }

            "tr" -> (shape as? GraphicFrame)?.table?.let { table ->
                table.rows.add(mutableListOf())
            }

            "tc" -> (shape as? GraphicFrame)?.table?.let { table ->
                if (table.rows.isEmpty()) table.rows.add(mutableListOf())
                cell = TableCellBuilder()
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
        when (name) {
            "p" -> finishParagraph()
            "r" -> {
                commitRunText()
                inRun = false
            }

            "t" -> commitRunText()

            "txBody" -> inTextBody = false
            "spPr" -> inShapeProperties = false
            "ln" -> inLine = false
            "xfrm" -> inTransform = false

            "tc" -> {
                val builder = cell
                cell = null
                val table = (shape as? GraphicFrame)?.table
                if (builder != null && table != null) {
                    table.rows.lastOrNull()?.add(builder)
                }
            }

            "tbl" -> (shape as? GraphicFrame)?.let { frame ->
                frame.bounds?.let { emitTable(it, frame.table) }
            }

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
        if (target.extentX == 0.0 && target.extentY == 0.0) return
        target.bounds = Bounds(
            x = target.offsetX,
            y = target.offsetY,
            width = target.extentX,
            height = target.extentY,
            unit = LengthUnit.POINT,
        )
    }

    private fun startParagraph() {
        val builder = ParagraphBuilder()
        paragraph = builder
    }

    private fun commitRunText() {
        val text = runText ?: return
        runText = null
        if (text.isEmpty()) return
        paragraph?.runs?.add(
            PendingRun(
                text = text.toString(),
                style = runProps.toInlineStyle(),
            ),
        )
    }

    private fun finishParagraph() {
        val builder = paragraph ?: return
        paragraph = null
        if (builder.runs.isEmpty() && builder.marker == null) return
        val targetCell = cell
        if (targetCell != null) {
            targetCell.paragraphs.add(builder.toTextPayload())
        } else {
            (shape as? SpFrame)?.paragraphs?.add(builder)
        }
    }

    private fun emitShape(frame: ShapeFrame) {
        val parent = groups.lastOrNull()
        val chain = groups.toList()
        when (frame) {
            is SpFrame -> emitTextShape(frame, parent, chain)
            is PicFrame -> emitPicture(frame, parent, chain)
            is ConnectorFrame -> emitConnector(frame, parent, chain)
            is GraphicFrame -> emitGraphicFrame(frame, parent, chain)
            is GroupFrame -> Unit
        }
    }

    private fun emitTextShape(frame: SpFrame, parent: GroupFrame?, chain: List<GroupFrame>) {
        shapeCount += 1
        val parentId = parent?.id
        val sourceRef = "p:sp#${frame.id}"
        val bounds = transformBounds(frame.bounds, chain)
        val isTitlePlaceholder = frame.placeholderType in setOf("title", "ctrTitle")
        val emittedIds = mutableListOf<String>()
        var shapeElementId: String? = null
        if (frame.hasGeometry && !isTitlePlaceholder) {
            val id = nextElementId()
            shapeElementId = id
            emittedIds += id
            val shapeKind = shapeKindOf(frame.preset)
            elements += DocumentElement(
                id = id,
                type = ElementType.SHAPE,
                parentId = parentId,
                order = nextOrder(),
                layoutMode = LayoutMode.FIXED,
                bounds = bounds,
                shape = ShapePayload(
                    kind = shapeKind,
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
        }

        frame.paragraphs.forEachIndexed { index, paragraphBuilder ->
            val payload = paragraphBuilder.toTextPayload()
            val isHeading = isTitlePlaceholder && index == 0
            val id = nextElementId()
            emittedIds += id
            elements += DocumentElement(
                id = id,
                type = if (isHeading) ElementType.HEADING else ElementType.PARAGRAPH,
                parentId = shapeElementId ?: parentId,
                order = nextOrder(),
                layoutMode = LayoutMode.FIXED,
                bounds = bounds,
                style = paragraphBuilder.alignment?.let { alignment ->
                    ElementStyle(inline = InlineStyle(alignment = alignment))
                },
                text = payload.copy(
                    role = if (isTitlePlaceholder) TextRole.TITLE else TextRole.BODY,
                ),
                sourceMapping = sourceMapping("$sourceRef/a:p[${index + 1}]"),
                confidence = NATIVE_CONFIDENCE,
                editability = Editability.NATIVE,
            )
            textCount += 1
            if (isTitlePlaceholder && title == null) {
                title = payload.plainText.takeIf { it.isNotBlank() }
            }
        }

        if (parent != null) {
            if (shapeElementId != null) {
                parent.childElementIds += shapeElementId
            } else {
                parent.childElementIds += emittedIds
            }
        }
    }

    private fun emitPicture(frame: PicFrame, parent: GroupFrame?, chain: List<GroupFrame>) {
        shapeCount += 1
        if (frame.mediaLink) {
            onUnsupported(
                "MEDIA_CLIP",
                "Picture frame hosts an audio/video clip; only the poster image exists in " +
                    "this spike and the clip is not extracted.",
                partName,
            )
        }
        val relationshipId = frame.imageRelationshipId ?: return
        val relationship = relationships[relationshipId]
        if (relationship == null) {
            onWarning("Picture relationship '$relationshipId' is missing")
            return
        }
        if (relationship.isExternal) {
            onUnsupported(
                "EXTERNAL_IMAGE",
                "Linked external images are not fetched for privacy and offline safety.",
                partName,
            )
            return
        }
        val asset = onAssetNeeded(relationship.target) ?: return
        val id = nextElementId()
        elements += DocumentElement(
            id = id,
            type = ElementType.IMAGE,
            parentId = parent?.id,
            order = nextOrder(),
            layoutMode = LayoutMode.FIXED,
            bounds = transformBounds(frame.bounds, chain),
            image = ImagePayload(
                assetId = asset.id,
                altText = frame.description,
                title = relationship.target.substringAfterLast('/'),
            ),
            sourceMapping = sourceMapping("p:pic#${frame.id}"),
            confidence = NATIVE_CONFIDENCE,
        )
        imageCount += 1
        parent?.childElementIds?.add(id)
    }

    private fun emitConnector(
        frame: ConnectorFrame,
        parent: GroupFrame?,
        chain: List<GroupFrame>,
    ) {
        shapeCount += 1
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
        parent?.childElementIds?.add(id)
    }

    private fun emitGraphicFrame(
        frame: GraphicFrame,
        parent: GroupFrame?,
        chain: List<GroupFrame>,
    ) {
        val bounds = transformBounds(frame.bounds, chain) ?: return
        frame.chartRelationshipId?.let { relationshipId ->
            val relationship = relationships[relationshipId] ?: return@let
            val payload = onChartNeeded(relationship.target) ?: return@let
            val id = nextElementId()
            elements += DocumentElement(
                id = id,
                type = ElementType.CHART,
                parentId = parent?.id,
                order = nextOrder(),
                layoutMode = LayoutMode.FIXED,
                bounds = bounds,
                chart = payload,
                sourceMapping = sourceMapping("p:graphicFrame#${frame.id}/c:chart"),
                confidence = NATIVE_CONFIDENCE,
            )
            chartCount += 1
            shapeCount += 1
            parent?.childElementIds?.add(id)
        }
    }

    private fun emitTable(bounds: Bounds, table: TableBuilder?) {
        if (table == null || table.rows.isEmpty()) return
        val rows = table.rows.mapIndexed { rowIndex, cells ->
            TableRow(
                cells = cells.mapIndexed { cellIndex, builder ->
                    TableCell(
                        id = "slide$slideNumber-table-${tableCount + 1}-$rowIndex-$cellIndex",
                        text = builder.toTextPayload(),
                        sourceMapping = sourceMapping(
                            "p:graphicFrame/a:tbl/tr[${rowIndex + 1}]/tc[${cellIndex + 1}]",
                        ),
                    )
                },
            )
        }
        val columnCount = rows.maxOfOrNull { it.cells.size } ?: 0
        val id = nextElementId()
        elements += DocumentElement(
            id = id,
            type = ElementType.TABLE,
            parentId = groups.lastOrNull()?.id,
            order = nextOrder(),
            layoutMode = LayoutMode.FIXED,
            bounds = transformBounds(bounds, groups.toList()),
            table = TablePayload(
                rows = rows,
                columnCount = columnCount,
                headerRowCount = 0,
                borderless = false,
            ),
            sourceMapping = sourceMapping("p:graphicFrame/a:tbl"),
            confidence = NATIVE_CONFIDENCE,
        )
        tableCount += 1
        shapeCount += 1
        groups.lastOrNull()?.childElementIds?.add(id)
    }

    private fun emitGroup(group: GroupFrame) {
        val parentChain = groups.toList()
        val bounds = transformBounds(group.bounds, parentChain)
        val id = group.id
        elements += DocumentElement(
            id = id,
            type = ElementType.GROUP,
            parentId = parentChain.lastOrNull()?.id,
            order = nextOrder(),
            layoutMode = LayoutMode.FIXED,
            bounds = bounds,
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
        var table: TableBuilder? = null
    }

    private class GroupFrame(id: String) : ShapeFrame(id) {
        val childElementIds = mutableListOf<String>()
        var childOffsetX = 0.0
        var childOffsetY = 0.0
        var childExtentX = 0.0
        var childExtentY = 0.0
    }

    private class TableBuilder {
        val rows = mutableListOf<MutableList<TableCellBuilder>>()
    }

    private class TableCellBuilder {
        val paragraphs = mutableListOf<TextPayload>()

        fun toTextPayload(): TextPayload = TextPayload(
            plainText = paragraphs.joinToString("\n") { it.plainText },
            runs = paragraphs.flatMap { it.runs },
            direction = TextDirection.AUTO,
        )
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

    private data class PendingRun(val text: String, val style: InlineStyle?)

    private class ParagraphBuilder {
        val runs = mutableListOf<PendingRun>()
        var level = 0
        var bullet = false
        var ordered = false
        var marker: String? = null
        var alignment: TextAlignment? = null

        fun toTextPayload(): TextPayload = TextPayload(
            plainText = runs.joinToString("") { it.text },
            runs = runs.map { run -> TextRun(text = run.text, style = run.style) },
            direction = TextDirection.AUTO,
            listInfo = if (bullet) {
                ListInfo(ordered = ordered, level = level, marker = marker)
            } else {
                null
            },
        )
    }

    private companion object {
        val NATIVE_CONFIDENCE = Confidence.Reported(
            value = 1.0,
            scale = ConfidenceScale.PROBABILITY_0_1,
            source = ConfidenceSource.NATIVE,
        )
    }
}
