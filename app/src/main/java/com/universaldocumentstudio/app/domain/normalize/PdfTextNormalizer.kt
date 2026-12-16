package com.universaldocumentstudio.app.domain.normalize

import com.universaldocumentstudio.app.domain.ir.Confidence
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
import com.universaldocumentstudio.app.domain.pdf.PdfTextDocument
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import com.universaldocumentstudio.app.domain.ir.Bounds

/**
 * Converts native PDF text extraction into fixed-layout Document IR.
 *
 * Each extracted run becomes one paragraph with the same raw text, point bounds (when the platform
 * returned geometry), page part and extraction method evidence. Hidden platform methods are kept in
 * source-mapping extensions. Missing geometry stays null and is counted in the report; it is never
 * synthesized. Pages omitted by the extraction cap are not invented as empty pages.
 */
object PdfTextNormalizer {

    fun normalize(document: PdfTextDocument, identity: DocumentIdentity): NormalizationOutcome {
        val diagnostics = mutableListOf<NormalizationDiagnostic>()
        if (document.pages.size < document.pageCount) {
            diagnostics += NormalizationDiagnostic(
                code = NormalizationDiagnosticCode.PDF_PAGES_NOT_EXTRACTED,
                message = "Extraction returned ${document.pages.size} of ${document.pageCount} pages",
            )
        }
        val pages = document.pages
            .sortedBy { it.pageIndex }
            .map { page ->
                if (page.truncated) {
                    diagnostics += NormalizationDiagnostic(
                        code = NormalizationDiagnosticCode.PDF_PAGE_TRUNCATED,
                        message = "Source page extraction stopped at its line limit",
                        pageIndex = page.pageIndex,
                    )
                }
                val pageSize = pageSizeOf(
                    width = page.size.widthPoints.toDouble(),
                    height = page.size.heightPoints.toDouble(),
                    unit = LengthUnit.POINT,
                )
                val pageBounds = Bounds(
                    x = 0.0,
                    y = 0.0,
                    width = page.size.widthPoints.toDouble(),
                    height = page.size.heightPoints.toDouble(),
                    unit = LengthUnit.POINT,
                )
                val pageParts = page.runs.map { it.mapping.pagePart }.distinct()
                val pageMapping = SourceMapping(
                    sourceKind = SourceKind.PDF,
                    pageIndex = page.pageIndex,
                    bounds = pageBounds,
                    packagePart = pageParts.singleOrNull(),
                    elementRef = "page-${page.pageIndex}",
                    extractionMethod = ExtractionMethod.NATIVE_TEXT,
                    extensions = buildJsonObject {
                        put("rotationDegrees", page.rotationDegrees)
                        put("truncated", page.truncated)
                        put("pdfPage", page.pageIndex + 1)
                        if (pageParts.size > 1) {
                            put(
                                "pageParts",
                                buildJsonArray { pageParts.forEach { add(JsonPrimitive(it)) } },
                            )
                        }
                    },
                )
                val elements = page.runs.mapIndexed { runIndex, run ->
                    val bounds = run.bounds?.toIrBounds()
                    val mapping = SourceMapping(
                        sourceKind = SourceKind.PDF,
                        pageIndex = page.pageIndex,
                        bounds = bounds,
                        packagePart = run.mapping.pagePart,
                        elementRef = "page-${page.pageIndex}/run-$runIndex",
                        extractionMethod = ExtractionMethod.NATIVE_TEXT,
                        rawText = run.text,
                        extensions = buildJsonObject {
                            put("pdfMethod", run.mapping.method.name)
                        },
                    )
                    DocumentElement(
                        id = "page-${page.pageIndex}-run-$runIndex",
                        type = ElementType.PARAGRAPH,
                        order = runIndex,
                        layoutMode = LayoutMode.FIXED,
                        bounds = bounds,
                        sourceMapping = mapping,
                        confidence = Confidence.Unknown,
                        provenance = ProvenanceState.DETECTED,
                        engine = EngineProvenance(extractionMethod = ExtractionMethod.NATIVE_TEXT),
                        editability = Editability.RECONSTRUCTED,
                        text = TextPayload(
                            plainText = run.text,
                            rawText = run.text,
                        ),
                    )
                }
                Page(
                    id = "page-${page.pageIndex}",
                    index = page.pageIndex,
                    size = pageSize,
                    elements = elements,
                    sourceMapping = pageMapping,
                    extensions = buildJsonObject {
                        put("rotationDegrees", page.rotationDegrees)
                        put("truncated", page.truncated)
                    },
                )
            }

        val documentIr = DocumentIr(
            documentId = identity.documentId,
            title = identity.title,
            sourceInfo = identity.sourceInfo.copy(
                pageCount = identity.sourceInfo.pageCount ?: document.pageCount,
            ),
            documentSettings = DocumentSettings(defaultLayoutMode = LayoutMode.FIXED),
            pages = pages,
            metadata = DocumentMetadata(
                extensions = buildJsonObject {
                    put("sourcePageCount", document.pageCount)
                    put("sourceTruncated", document.truncated)
                },
            ),
            revisionInfo = identity.revisionInfo,
        )
        return IrNormalizer.normalize(documentIr, NormalizationSourceKind.PDF_TEXT, diagnostics)
    }
}
