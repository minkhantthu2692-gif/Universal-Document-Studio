package com.universaldocumentstudio.app.domain.normalize

import com.universaldocumentstudio.app.domain.ir.Bounds
import com.universaldocumentstudio.app.domain.ir.Confidence
import com.universaldocumentstudio.app.domain.ir.ConfidenceScale
import com.universaldocumentstudio.app.domain.ir.ConfidenceSource
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.DocumentIrCodec
import com.universaldocumentstudio.app.domain.ir.DocumentMetadata
import com.universaldocumentstudio.app.domain.ir.DocumentSettings
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.ExtractionMethod
import com.universaldocumentstudio.app.domain.ir.LengthUnit
import com.universaldocumentstudio.app.domain.ir.Page
import com.universaldocumentstudio.app.domain.ir.PageOrientation
import com.universaldocumentstudio.app.domain.ir.PageSize
import com.universaldocumentstudio.app.domain.ir.ProvenanceState
import com.universaldocumentstudio.app.domain.ir.RevisionInfo
import com.universaldocumentstudio.app.domain.ir.Section
import com.universaldocumentstudio.app.domain.ir.SourceInfo
import com.universaldocumentstudio.app.domain.ir.SourceKind
import com.universaldocumentstudio.app.domain.ir.SourceMapping
import com.universaldocumentstudio.app.domain.ir.SourceType
import com.universaldocumentstudio.app.domain.ir.TextPayload
import com.universaldocumentstudio.app.domain.ir.UncertaintyRegion
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IrNormalizerTest {

    private fun document(): DocumentIr = DocumentIr(
        documentId = "doc-ir",
        title = "Existing IR",
        sourceInfo = SourceInfo(sourceType = SourceType.DOCX),
        documentSettings = DocumentSettings(),
        sections = listOf(
            Section(
                id = "sec-b",
                order = 3,
                elements = listOf(
                    DocumentElement(
                        id = "el-3",
                        type = ElementType.PARAGRAPH,
                        order = 2,
                        sourceMapping = SourceMapping(
                            sourceKind = SourceKind.DOCX,
                            packagePart = "word/document.xml",
                            elementRef = "p[3]",
                            extractionMethod = ExtractionMethod.NATIVE_STRUCTURE,
                        ),
                        text = TextPayload(plainText = "three", rawText = "three"),
                    ),
                    DocumentElement(
                        id = "el-1",
                        type = ElementType.PARAGRAPH,
                        order = 0,
                        confidence = Confidence.Reported(0.8, ConfidenceScale.PROBABILITY_0_1, ConfidenceSource.NATIVE),
                        sourceMapping = SourceMapping(
                            sourceKind = SourceKind.DOCX,
                            packagePart = "word/document.xml",
                            elementRef = "p[1]",
                            extractionMethod = ExtractionMethod.NATIVE_STRUCTURE,
                        ),
                        text = TextPayload(plainText = "one", rawText = "one"),
                    ),
                    DocumentElement(
                        id = "el-2",
                        type = ElementType.PARAGRAPH,
                        order = 0,
                        sourceMapping = SourceMapping(
                            sourceKind = SourceKind.DOCX,
                            packagePart = "word/document.xml",
                            elementRef = "p[2]",
                            extractionMethod = ExtractionMethod.NATIVE_STRUCTURE,
                        ),
                        text = TextPayload(plainText = "two", rawText = "two"),
                        extensions = buildJsonObject { put("futureField", "kept") },
                    ),
                ),
            ),
            Section(
                id = "sec-a",
                order = 1,
                elements = listOf(
                    DocumentElement(
                        id = "el-unmapped",
                        type = ElementType.PARAGRAPH,
                        order = 0,
                        text = TextPayload(plainText = "unmapped"),
                    ),
                ),
            ),
        ),
        pages = listOf(
            Page(
                id = "page-1",
                index = 1,
                size = PageSize(595.0, 842.0, orientation = PageOrientation.PORTRAIT),
            ),
            Page(
                id = "page-0",
                index = 0,
                size = PageSize(595.0, 842.0, orientation = PageOrientation.PORTRAIT),
                elements = listOf(
                    DocumentElement(
                        id = "page-el",
                        type = ElementType.PARAGRAPH,
                        order = 5,
                        bounds = Bounds(0.0, 0.0, 10.0, 10.0, LengthUnit.POINT),
                        sourceMapping = SourceMapping(
                            sourceKind = SourceKind.PDF,
                            pageIndex = 0,
                            bounds = Bounds(0.0, 0.0, 10.0, 10.0, LengthUnit.POINT),
                            extractionMethod = ExtractionMethod.NATIVE_TEXT,
                        ),
                        text = TextPayload(plainText = "page text"),
                    ),
                ),
            ),
        ),
        uncertaintyRegions = listOf(
            UncertaintyRegion(
                id = "ur-1",
                provenance = ProvenanceState.UNCERTAIN,
                sourceMapping = SourceMapping(
                    sourceKind = SourceKind.OCR,
                    pageIndex = 0,
                    elementRef = "block-1",
                    extractionMethod = ExtractionMethod.OCR,
                ),
            ),
        ),
        metadata = DocumentMetadata(author = "tester"),
        revisionInfo = RevisionInfo(
            revisionId = "rev-1",
            createdAtEpochMillis = 10L,
            note = "preserved",
        ),
    )

    @Test
    fun `canonicalizes section and element order without changing content`() {
        val original = document()

        val result = NormalizationTestSupport.success(IrNormalizer.normalize(original))

        val normalized = result.document
        assertEquals(listOf("sec-a", "sec-b"), normalized.sections.map { it.id })
        assertEquals(listOf(0, 1), normalized.sections.map { it.order })
        val secB = normalized.sections.single { it.id == "sec-b" }
        assertEquals(listOf("el-1", "el-2", "el-3"), secB.elements.map { it.id })
        assertEquals(listOf(0, 1, 2), secB.elements.map { it.order })

        assertEquals("three", secB.elements.single { it.id == "el-3" }.text?.plainText)
        assertEquals("three", secB.elements.single { it.id == "el-3" }.text?.rawText)
        assertEquals("kept", secB.elements.single { it.id == "el-2" }.extensions.getValue("futureField").toString().trim('"'))
        assertEquals(
            Confidence.Reported(0.8, ConfidenceScale.PROBABILITY_0_1, ConfidenceSource.NATIVE),
            secB.elements.single { it.id == "el-1" }.confidence,
        )
        assertEquals(original.uncertaintyRegions, normalized.uncertaintyRegions)
        assertEquals(original.revisionInfo, normalized.revisionInfo)
        assertEquals(original.metadata, normalized.metadata)
        assertEquals(
            original.sections.flatMap { it.elements }.associate { it.id to it.text },
            normalized.sections.flatMap { it.elements }.associate { it.id to it.text },
        )
        assertEquals(listOf("page-0", "page-1"), normalized.pages.map { it.id })
        assertEquals(0, normalized.pages[0].elements.single().order)
    }

    @Test
    fun `reports adjustments, unmapped elements, bounds and confidence evidence`() {
        val result = NormalizationTestSupport.success(IrNormalizer.normalize(document()))

        val report = result.report
        assertEquals(NormalizationSourceKind.DOCUMENT_IR, report.sourceKind)
        assertEquals(2, report.sectionCount)
        assertEquals(2, report.pageCount)
        assertEquals(5, report.elementCount)
        assertEquals(4, report.mappedElementCount)
        assertEquals(listOf("el-unmapped"), report.unmappedElementIds)
        assertEquals(4, report.elementsWithoutBounds)
        assertEquals(4, report.elementsWithoutKnownConfidence)
        assertTrue(report.adjustments.isNotEmpty())
        assertTrue(report.diagnostics.isEmpty())
        assertEquals(4, report.sourceMappingIndex.entries.count { it.ownerKind == MappingOwnerKind.ELEMENT })
        assertEquals(1, report.sourceMappingIndex.entries.count { it.ownerKind == MappingOwnerKind.UNCERTAINTY_REGION })
    }

    @Test
    fun `source mapping index preserves and finds original coordinates and methods`() {
        val result = NormalizationTestSupport.success(IrNormalizer.normalize(document()))

        val index = result.report.sourceMappingIndex
        val docxEntry = index.byPackagePart("word/document.xml").single { it.ownerId == "el-2" }
        assertEquals("p[2]", docxEntry.mapping.elementRef)
        assertEquals(ExtractionMethod.NATIVE_STRUCTURE, docxEntry.mapping.extractionMethod)
        assertEquals(1, index.byMethod(ExtractionMethod.OCR).size)
        assertEquals(1, index.bySourceKind(SourceKind.PDF).size)
        assertEquals(2, index.onPage(0).size)
        assertEquals(1, index.byOwner("ur-1").size)
        assertEquals(MappingOwnerKind.UNCERTAINTY_REGION, index.byOwner("ur-1").single().ownerKind)
    }

    @Test
    fun `normalization is idempotent and JSON round-trip preserves it`() {
        val first = NormalizationTestSupport.success(IrNormalizer.normalize(document()))

        val second = NormalizationTestSupport.success(IrNormalizer.normalize(first.document))

        assertEquals(first.document, second.document)
        assertTrue(second.report.adjustments.isEmpty())
        assertEquals(
            first.document,
            DocumentIrCodec.decode(DocumentIrCodec.encode(second.document)),
        )
    }

    @Test
    fun `invalid input fails closed with validator issues`() {
        val invalid = document().copy(
            sections = listOf(
                Section(
                    id = "dup",
                    elements = listOf(
                        DocumentElement(id = "same", type = ElementType.PARAGRAPH, text = TextPayload(plainText = "a")),
                    ),
                ),
                Section(
                    id = "dup2",
                    elements = listOf(
                        DocumentElement(id = "same", type = ElementType.PARAGRAPH, text = TextPayload(plainText = "b")),
                    ),
                ),
            ),
        )

        val outcome = IrNormalizer.normalize(invalid)

        assertTrue(outcome is NormalizationOutcome.Failure)
        val failure = outcome as NormalizationOutcome.Failure
        assertEquals(NormalizationFailureReason.INVALID_INPUT, failure.reason)
        assertTrue(failure.issues.isNotEmpty())
    }

    @Test
    fun `duplicate page indices fail closed`() {
        val invalid = document().copy(
            pages = listOf(
                Page(id = "p-a", index = 0, size = PageSize(1.0, 1.0)),
                Page(id = "p-b", index = 0, size = PageSize(1.0, 1.0)),
            ),
        )

        val outcome = IrNormalizer.normalize(invalid)

        assertTrue(outcome is NormalizationOutcome.Failure)
        val failure = outcome as NormalizationOutcome.Failure
        assertEquals(NormalizationFailureReason.INVALID_INPUT, failure.reason)
        assertTrue(failure.issues.any { it.path == "pages" })
    }
}
