package com.universaldocumentstudio.app.domain.normalize

import com.universaldocumentstudio.app.domain.ir.Bounds
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.DocumentMetadata
import com.universaldocumentstudio.app.domain.ir.DocumentSettings
import com.universaldocumentstudio.app.domain.ir.Editability
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.EngineProvenance
import com.universaldocumentstudio.app.domain.ir.ExtractionMethod
import com.universaldocumentstudio.app.domain.ir.LayoutMode
import com.universaldocumentstudio.app.domain.ir.LengthUnit
import com.universaldocumentstudio.app.domain.ir.Page
import com.universaldocumentstudio.app.domain.ir.ProvenanceState
import com.universaldocumentstudio.app.domain.ir.SourceKind
import com.universaldocumentstudio.app.domain.ir.SourceMapping
import com.universaldocumentstudio.app.domain.ir.TextPayload
import com.universaldocumentstudio.app.domain.ocr.PrintedOcrPage
import com.universaldocumentstudio.app.domain.ocr.normalizeOcrText
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Converts one printed OCR page into a fixed-layout image page in Document IR.
 *
 * Raw and line-ending-normalized page text are retained. When structured text blocks exist, each
 * block becomes one recognized paragraph with its own bounds and confidence; otherwise the page
 * text becomes one paragraph and the engine's reported page mean confidence is retained only for
 * that single element. Missing boxes or confidence stay null/[OcrConfidence.Unknown]. Image size,
 * engine, language packs and preprocessing provenance are retained without change.
 */
object PrintedOcrNormalizer {

    fun normalize(page: PrintedOcrPage, identity: DocumentIdentity): NormalizationOutcome {
        val pageSize = pageSizeOf(
            width = page.imageWidthPx.toDouble(),
            height = page.imageHeightPx.toDouble(),
            unit = LengthUnit.PIXEL,
        )
        val pageBounds = Bounds(
            x = 0.0,
            y = 0.0,
            width = page.imageWidthPx.toDouble(),
            height = page.imageHeightPx.toDouble(),
            unit = LengthUnit.PIXEL,
        )
        val engineProvenance = EngineProvenance(
            engineId = page.engine.value,
            engineVersion = page.engineVersion,
            packId = page.packId.value,
            packVersion = page.packVersionLabel,
            preprocessingVariant = page.preprocessing.name,
            extractionMethod = ExtractionMethod.OCR,
            extensions = buildJsonObject {
                put("packVersionCode", page.packVersionCode)
                put("imageWidthPx", page.imageWidthPx)
                put("imageHeightPx", page.imageHeightPx)
                put("companionPacks", buildJsonArray {
                    page.companionPacks.forEach { companion ->
                        add(
                            buildJsonObject {
                                put("packId", companion.packId.value)
                                put("versionCode", companion.versionCode)
                                put("versionLabel", companion.versionLabel)
                            },
                        )
                    }
                })
            },
        )

        val elements: List<DocumentElement> = when {
            page.blocks.isNotEmpty() -> page.blocks.mapIndexed { index, block ->
                val raw = block.text
                val normalized = normalizeOcrText(block.text)
                val bounds = block.boundingBox?.toIrBounds()
                val mapping = SourceMapping(
                    sourceKind = SourceKind.OCR,
                    pageIndex = 0,
                    bounds = bounds,
                    packagePart = null,
                    elementRef = "block-$index",
                    extractionMethod = ExtractionMethod.OCR,
                    rawText = raw,
                )
                DocumentElement(
                    id = "ocr-block-$index",
                    type = ElementType.PARAGRAPH,
                    order = index,
                    layoutMode = LayoutMode.FIXED,
                    bounds = bounds,
                    sourceMapping = mapping,
                    confidence = block.confidence.toIrConfidence(),
                    provenance = ProvenanceState.RECOGNIZED,
                    engine = engineProvenance,
                    editability = Editability.RECONSTRUCTED,
                    text = TextPayload(plainText = normalized, rawText = raw),
                )
            }

            page.rawText.isNotEmpty() -> listOf(
                DocumentElement(
                    id = "ocr-page-0",
                    type = ElementType.PARAGRAPH,
                    order = 0,
                    layoutMode = LayoutMode.FIXED,
                    bounds = null,
                    sourceMapping = SourceMapping(
                        sourceKind = SourceKind.OCR,
                        pageIndex = 0,
                        bounds = null,
                        packagePart = null,
                        elementRef = "page-0",
                        extractionMethod = ExtractionMethod.OCR,
                        rawText = page.rawText,
                    ),
                    confidence = page.meanConfidence.toIrConfidence(),
                    provenance = ProvenanceState.RECOGNIZED,
                    engine = engineProvenance,
                    editability = Editability.RECONSTRUCTED,
                    text = TextPayload(
                        plainText = page.normalizedText,
                        rawText = page.rawText,
                    ),
                ),
            )

            else -> emptyList()
        }

        val pageMapping = SourceMapping(
            sourceKind = SourceKind.OCR,
            pageIndex = 0,
            bounds = pageBounds,
            packagePart = null,
            elementRef = "page-0",
            extractionMethod = ExtractionMethod.OCR,
            rawText = page.rawText,
        )
        val pageIr = Page(
            id = "page-0",
            index = 0,
            size = pageSize,
            elements = elements,
            sourceMapping = pageMapping,
            extensions = buildJsonObject {
                put("preprocessing", page.preprocessing.name)
                put("ocrRawText", page.rawText)
                put("ocrNormalizedText", page.normalizedText)
                put("meanConfidence", page.meanConfidence.toJson())
                put("companionPackCount", page.companionPacks.size)
                put("ocrWords", buildJsonArray {
                    page.words.forEach { word ->
                        add(
                            buildJsonObject {
                                put("text", word.text)
                                word.boundingBox?.let { put("bounds", boundsArray(it)) }
                                put("confidence", word.confidence.toJson())
                            },
                        )
                    }
                })
            },
        )
        val documentIr = DocumentIr(
            documentId = identity.documentId,
            title = identity.title,
            sourceInfo = identity.sourceInfo.copy(
                pageCount = identity.sourceInfo.pageCount ?: 1,
            ),
            documentSettings = DocumentSettings(defaultLayoutMode = LayoutMode.FIXED),
            pages = listOf(pageIr),
            metadata = DocumentMetadata(),
            revisionInfo = identity.revisionInfo,
        )
        return IrNormalizer.normalize(documentIr, NormalizationSourceKind.PRINTED_OCR)
    }
}
