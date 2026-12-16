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
import com.universaldocumentstudio.app.domain.layout.LayoutPage
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Converts one layout-analysis page into a fixed-layout image page in Document IR.
 *
 * Layout analysis detects regions and lines but does not recognize text. Regions therefore become
 * source-mapped `UNKNOWN` elements with no payload and no invented content. Region role, reading
 * order, parent hierarchy, line geometry, engine identity, diagnostics and unsupported features are
 * retained in typed fields or extensions for later reconstruction and review.
 */
object LayoutNormalizer {

    fun normalize(page: LayoutPage, identity: DocumentIdentity): NormalizationOutcome {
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
            extractionMethod = ExtractionMethod.LAYOUT_ANALYSIS,
        )
        val linesByRegion = page.lines.groupBy { it.regionId }
        val orderedRegions = page.regions.sortedWith(
            compareBy({ it.readingOrder }, { it.id }),
        )
        val elements = orderedRegions.mapIndexed { order, region ->
            val bounds = region.bounds.toIrBounds()
            val regionLines = linesByRegion[region.id].orEmpty().sortedWith(
                compareBy({ it.readingOrder }, { it.bounds.top }, { it.bounds.left }),
            )
            val extensions = buildJsonObject {
                put("regionKind", region.kind.name)
                put("readingOrder", region.readingOrder)
                put("lineCount", region.lineCount)
                put("lines", buildJsonArray {
                    regionLines.forEach { line ->
                        add(
                            buildJsonObject {
                                put("readingOrder", line.readingOrder)
                                put("bounds", boundsArray(line.bounds))
                            },
                        )
                    }
                })
            }
            DocumentElement(
                id = "layout-region-${region.id}",
                type = ElementType.UNKNOWN,
                parentId = region.parentId?.let { "layout-region-$it" },
                order = order,
                layoutMode = LayoutMode.FIXED,
                bounds = bounds,
                sourceMapping = SourceMapping(
                    sourceKind = SourceKind.IMAGE,
                    pageIndex = 0,
                    bounds = bounds,
                    packagePart = null,
                    elementRef = "region-${region.id}",
                    extractionMethod = ExtractionMethod.LAYOUT_ANALYSIS,
                ),
                confidence = region.confidence.toIrConfidence(),
                provenance = ProvenanceState.RECONSTRUCTED,
                engine = engineProvenance,
                editability = Editability.RASTER_FALLBACK,
                extensions = extensions,
            )
        }

        val pageIr = Page(
            id = "page-0",
            index = 0,
            size = pageSizeOf(
                width = page.imageWidthPx.toDouble(),
                height = page.imageHeightPx.toDouble(),
                unit = LengthUnit.PIXEL,
            ),
            elements = elements,
            sourceMapping = SourceMapping(
                sourceKind = SourceKind.IMAGE,
                pageIndex = 0,
                bounds = pageBounds,
                extractionMethod = ExtractionMethod.LAYOUT_ANALYSIS,
                elementRef = "page-0",
            ),
            extensions = buildJsonObject {
                put("layoutEngine", page.engine.value)
                page.engineVersion?.let { put("layoutEngineVersion", it) }
                put("imageWidthPx", page.imageWidthPx)
                put("imageHeightPx", page.imageHeightPx)
                put("unsupportedFeatures", buildJsonArray {
                    page.unsupportedFeatures.map { it.name }.sorted().forEach { add(JsonPrimitive(it)) }
                })
                put("diagnostics", buildJsonArray {
                    page.diagnostics.forEach { diagnostic ->
                        add(
                            buildJsonObject {
                                put("code", diagnostic.code.name)
                                put("regionIds", buildJsonArray {
                                    diagnostic.regionIds.forEach { add(JsonPrimitive(it)) }
                                })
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
        return IrNormalizer.normalize(documentIr, NormalizationSourceKind.LAYOUT_ANALYSIS)
    }
}
