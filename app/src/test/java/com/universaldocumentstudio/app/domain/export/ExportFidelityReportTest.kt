package com.universaldocumentstudio.app.domain.export

import com.universaldocumentstudio.app.data.export.HtmlExportEngine
import com.universaldocumentstudio.app.domain.ir.AssetKind
import com.universaldocumentstudio.app.domain.ir.Bounds
import com.universaldocumentstudio.app.domain.ir.DocumentAsset
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.ElementStyle
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.FigurePayload
import com.universaldocumentstudio.app.domain.ir.GroupPayload
import com.universaldocumentstudio.app.domain.ir.InlineStyle
import com.universaldocumentstudio.app.domain.ir.LayoutMode
import com.universaldocumentstudio.app.domain.ir.LengthUnit
import com.universaldocumentstudio.app.domain.ir.Page
import com.universaldocumentstudio.app.domain.ir.PageSize
import com.universaldocumentstudio.app.domain.ir.RevisionInfo
import com.universaldocumentstudio.app.domain.ir.Section
import com.universaldocumentstudio.app.domain.ir.SourceInfo
import com.universaldocumentstudio.app.domain.ir.SourceType
import com.universaldocumentstudio.app.domain.ir.TableCell
import com.universaldocumentstudio.app.domain.ir.TablePayload
import com.universaldocumentstudio.app.domain.ir.TableRow
import com.universaldocumentstudio.app.domain.ir.TextAlignment
import com.universaldocumentstudio.app.domain.ir.TextPayload
import com.universaldocumentstudio.app.domain.ir.TextRole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportFidelityReportTest {
    private fun document(
        pages: List<Page> = emptyList(),
        sections: List<Section> = emptyList(),
        assets: List<DocumentAsset> = emptyList(),
        title: String = "TOP SECRET TITLE",
    ): DocumentIr = DocumentIr(
        documentId = "doc",
        title = title,
        sourceInfo = SourceInfo(sourceType = SourceType.TEXT, displayName = "sample.txt"),
        sections = sections,
        pages = pages,
        assets = assets,
        revisionInfo = RevisionInfo(revisionId = "revision", createdAtEpochMillis = 0L),
    )

    private fun paragraph(id: String, text: String = "TOP SECRET BODY") = DocumentElement(
        id = id,
        type = ElementType.PARAGRAPH,
        text = TextPayload(plainText = text),
    )

    @Test
    fun `builds fidelity report for html export with converted approximated preserved and lost elements`() = runBlocking {
        val heading = DocumentElement(
            id = "heading",
            type = ElementType.HEADING,
            text = TextPayload(role = TextRole.HEADING, plainText = "Visible heading"),
        )
        val styled = DocumentElement(
            id = "styled",
            type = ElementType.PARAGRAPH,
            style = ElementStyle(inline = InlineStyle(alignment = TextAlignment.CENTER)),
            text = TextPayload(plainText = "TOP SECRET BODY"),
        )
        val group = DocumentElement(
            id = "group",
            type = ElementType.GROUP,
            group = GroupPayload(childElementIds = emptyList()),
        )
        val figure = DocumentElement(
            id = "figure",
            type = ElementType.FIGURE,
            layoutMode = LayoutMode.FIXED,
            bounds = Bounds(0.0, 0.0, 10.0, 10.0, LengthUnit.POINT),
            figure = FigurePayload(assetId = "missing-asset"),
        )
        val source = document(
            sections = listOf(Section(id = "section", elements = listOf(heading, styled, group, figure))),
            assets = listOf(DocumentAsset(id = "missing-asset", kind = AssetKind.EMBEDDED_IMAGE, storageRef = "images/missing")),
        )
        val result = HtmlExportEngine(workDispatcher = Dispatchers.Unconfined).export(HtmlExportRequest(source))

        assertTrue(result is HtmlExportResult.Success)
        val exportReport = (result as HtmlExportResult.Success).report
        val fidelity = exportReport.fidelityReport(source)

        assertEquals(ExportFidelityReporter.build(source, exportReport), fidelity)
        assertEquals(ExportFormat.HTML, fidelity.format)
        assertEquals(exportReport.pageCount, fidelity.pageCount)
        assertEquals(exportReport.outputByteCount, fidelity.outputByteCount)
        assertTrue(fidelity.outputValidated)
        assertEquals(4, fidelity.totalElementCount)
        assertEquals(2, fidelity.exportedElementCount)
        assertEquals(
            mapOf(
                ElementType.HEADING to 1,
                ElementType.PARAGRAPH to 1,
                ElementType.GROUP to 1,
                ElementType.FIGURE to 1,
            ),
            fidelity.sourceElementCounts,
        )
        assertEquals(
            listOf("heading", "styled", "group", "figure"),
            fidelity.elementStatuses.map { it.elementId },
        )
        assertEquals(
            ExportFidelityStatus.CONVERTED,
            fidelity.elementStatuses.first { it.elementId == "heading" }.status,
        )
        val styledStatus = fidelity.elementStatuses.first { it.elementId == "styled" }
        assertEquals(ExportFidelityStatus.APPROXIMATED, styledStatus.status)
        assertTrue(styledStatus.notices.any { it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION })
        val groupStatus = fidelity.elementStatuses.first { it.elementId == "group" }
        assertEquals(ExportFidelityStatus.PRESERVED_ONLY, groupStatus.status)
        assertTrue(groupStatus.notices.any { it.kind == ExportNoticeKind.UNSUPPORTED_SHAPE })
        val figureStatus = fidelity.elementStatuses.first { it.elementId == "figure" }
        assertEquals(ExportFidelityStatus.LOST, figureStatus.status)
        assertTrue(figureStatus.notices.any { it.kind == ExportNoticeKind.MISSING_ASSET })
        assertEquals(
            mapOf(
                ExportFidelityStatus.CONVERTED to 1,
                ExportFidelityStatus.APPROXIMATED to 1,
                ExportFidelityStatus.PRESERVED_ONLY to 1,
                ExportFidelityStatus.LOST to 1,
            ),
            fidelity.statusCounts,
        )
        assertEquals(2, fidelity.unsupportedElementCount)
        assertFalse(fidelity.isLossless)
        assertEquals(exportReport.notices, fidelity.notices)
        assertTrue(fidelity.documentNotices.any {
            it.kind == ExportNoticeKind.LAYOUT_APPROXIMATION &&
                it.elementId == null &&
                it.detail == "fixed layout and bounds flattened to flow"
        })
        assertEquals(
            fidelity.notices.groupingBy { it.kind }.eachCount(),
            fidelity.noticeCounts,
        )

        val formatted = ExportFidelityTextFormatter.format(fidelity)
        assertTrue(formatted.startsWith("Export fidelity report\n"))
        assertTrue(formatted.contains("Format: HTML\n"))
        assertTrue(formatted.contains("Output: ${exportReport.outputByteCount} bytes (verified)\n"))
        assertTrue(formatted.contains("Fidelity: conversion loss reported\n"))
        assertTrue(formatted.contains("Statuses: converted=1, approximated=1, preservedOnly=1, lost=1\n"))
        assertTrue(formatted.contains("- HEADING: 1\n"))
        assertTrue(formatted.contains("- GROUP: 1\n"))
        assertTrue(formatted.contains("- PARAGRAPH: 1\n"))
        assertTrue(formatted.contains("- FIGURE: 1\n"))
        assertTrue(formatted.contains("Notices: ${exportReport.notices.size}\n"))
        assertTrue(formatted.contains("- UNSUPPORTED_SHAPE: 1\n"))
        assertTrue(formatted.contains("- MISSING_ASSET: 1\n"))
        assertTrue(formatted.contains("- LAYOUT_APPROXIMATION: 2\n"))
        assertTrue(formatted.contains("- styled (PARAGRAPH): APPROXIMATED\n"))
        assertTrue(formatted.contains("  - LAYOUT_APPROXIMATION: font, size, color, alignment or style reference approximated\n"))
        assertTrue(formatted.contains("- group (GROUP): PRESERVED_ONLY\n"))
        assertTrue(formatted.contains("- figure (FIGURE): LOST\n"))
        assertTrue(formatted.contains("Document notices:\n"))
        assertTrue(formatted.contains("- LAYOUT_APPROXIMATION: fixed layout and bounds flattened to flow\n"))
        assertFalse(formatted.contains("TOP SECRET"))
    }

    @Test
    fun `reports lossless conversion only for verified output without notices`() = runBlocking {
        val source = document(sections = listOf(Section(id = "section", elements = listOf(paragraph("p1", "Plain body")))))
        val result = HtmlExportEngine(workDispatcher = Dispatchers.Unconfined).export(HtmlExportRequest(source))

        assertTrue(result is HtmlExportResult.Success)
        val exportReport = (result as HtmlExportResult.Success).report
        val fidelity = exportReport.fidelityReport(source)

        assertTrue(fidelity.outputValidated)
        assertTrue(fidelity.isLossless)
        assertEquals(1, fidelity.totalElementCount)
        assertEquals(1, fidelity.exportedElementCount)
        assertEquals(0, fidelity.unsupportedElementCount)
        assertEquals(ExportFidelityStatus.CONVERTED, fidelity.elementStatuses.single().status)
        assertTrue(fidelity.documentNotices.isEmpty())
        assertTrue(fidelity.notices.isEmpty())
        assertEquals(emptyMap<ExportNoticeKind, Int>(), fidelity.noticeCounts)
        assertEquals(
            mapOf(
                ExportFidelityStatus.CONVERTED to 1,
                ExportFidelityStatus.APPROXIMATED to 0,
                ExportFidelityStatus.PRESERVED_ONLY to 0,
                ExportFidelityStatus.LOST to 0,
            ),
            fidelity.statusCounts,
        )
        assertEquals(
            mapOf(ElementType.PARAGRAPH to mapOf(
                ExportFidelityStatus.CONVERTED to 1,
                ExportFidelityStatus.APPROXIMATED to 0,
                ExportFidelityStatus.PRESERVED_ONLY to 0,
                ExportFidelityStatus.LOST to 0,
            )),
            fidelity.statusCountsByType,
        )
        assertFalse(exportReport.copy(outputValidated = false).fidelityReport(source).isLossless)
        assertFalse(exportReport.copy(outputByteCount = 0).fidelityReport(source).isLossless)

        val formatted = ExportFidelityTextFormatter.format(fidelity)
        assertTrue(formatted.contains("Fidelity: lossless\n"))
        assertTrue(formatted.contains("Statuses: converted=1, approximated=0, preservedOnly=0, lost=0\n"))
        assertTrue(formatted.contains("Notices: 0\n"))
        assertFalse(formatted.contains("Document notices:"))
        assertFalse(formatted.contains("Notice kinds:"))
    }

    @Test
    fun `synthetic report handles mixed notices unlinked notices and type counts`() {
        val page = Page(
            id = "page",
            index = 0,
            size = PageSize(width = 100.0, height = 100.0),
            elements = listOf(
                paragraph("p1"),
                DocumentElement(id = "shape", type = ElementType.SHAPE),
                DocumentElement(id = "image", type = ElementType.IMAGE),
                DocumentElement(id = "chart", type = ElementType.CHART),
            ),
        )
        val section = Section(
            id = "section",
            elements = listOf(
                paragraph("p2"),
                DocumentElement(
                    id = "table",
                    type = ElementType.TABLE,
                    table = TablePayload(rows = listOf(TableRow(cells = listOf(TableCell(id = "cell", text = TextPayload(plainText = "x")))))),
                ),
            ),
        )
        val source = document(pages = listOf(page), sections = listOf(section))
        val notices = listOf(
            ExportNotice(ExportNoticeKind.LAYOUT_APPROXIMATION, "p1", "alignment approximated"),
            ExportNotice(ExportNoticeKind.UNSUPPORTED_HYPERLINK, "p1", "URL"),
            ExportNotice(ExportNoticeKind.UNSUPPORTED_SHAPE, "shape", "PATH"),
            ExportNotice(ExportNoticeKind.MISSING_ASSET, "image", "asset"),
            ExportNotice(ExportNoticeKind.LAYOUT_APPROXIMATION, "image", "placed as placeholder"),
            ExportNotice(ExportNoticeKind.LAYOUT_APPROXIMATION, "table", "merged cells flattened"),
            ExportNotice(ExportNoticeKind.LAYOUT_APPROXIMATION, null, "document level"),
            ExportNotice(ExportNoticeKind.UNSUPPORTED_ELEMENT, "ghost", "unknown element"),
        )
        val exportReport = ExportReport(
            format = ExportFormat.PDF,
            pageCount = 2,
            exportedElementCount = 3,
            exportedElementCounts = mapOf(ElementType.PARAGRAPH to 2, ElementType.TABLE to 1),
            notices = notices,
            outputByteCount = 512,
            outputValidated = true,
        )

        val fidelity = ExportFidelityReporter.build(source, exportReport)

        assertEquals(6, fidelity.totalElementCount)
        assertEquals(3, fidelity.exportedElementCount)
        assertEquals(
            mapOf(
                ElementType.PARAGRAPH to 2,
                ElementType.SHAPE to 1,
                ElementType.IMAGE to 1,
                ElementType.CHART to 1,
                ElementType.TABLE to 1,
            ),
            fidelity.sourceElementCounts,
        )
        assertEquals(
            listOf("p1", "shape", "image", "chart", "p2", "table"),
            fidelity.elementStatuses.map { it.elementId },
        )
        assertEquals(
            mapOf(
                "p1" to ExportFidelityStatus.APPROXIMATED,
                "shape" to ExportFidelityStatus.PRESERVED_ONLY,
                "image" to ExportFidelityStatus.LOST,
                "chart" to ExportFidelityStatus.LOST,
                "p2" to ExportFidelityStatus.CONVERTED,
                "table" to ExportFidelityStatus.APPROXIMATED,
            ),
            fidelity.elementStatuses.associate { it.elementId to it.status },
        )
        assertEquals(2, fidelity.elementStatuses.first { it.elementId == "p1" }.notices.size)
        assertEquals(2, fidelity.elementStatuses.first { it.elementId == "image" }.notices.size)
        assertTrue(fidelity.elementStatuses.first { it.elementId == "chart" }.notices.isEmpty())
        assertEquals(
            mapOf(
                ExportFidelityStatus.CONVERTED to 1,
                ExportFidelityStatus.APPROXIMATED to 2,
                ExportFidelityStatus.PRESERVED_ONLY to 1,
                ExportFidelityStatus.LOST to 2,
            ),
            fidelity.statusCounts,
        )
        assertEquals(
            mapOf(
                ElementType.PARAGRAPH to mapOf(
                    ExportFidelityStatus.CONVERTED to 1,
                    ExportFidelityStatus.APPROXIMATED to 1,
                    ExportFidelityStatus.PRESERVED_ONLY to 0,
                    ExportFidelityStatus.LOST to 0,
                ),
                ElementType.SHAPE to mapOf(
                    ExportFidelityStatus.CONVERTED to 0,
                    ExportFidelityStatus.APPROXIMATED to 0,
                    ExportFidelityStatus.PRESERVED_ONLY to 1,
                    ExportFidelityStatus.LOST to 0,
                ),
                ElementType.IMAGE to mapOf(
                    ExportFidelityStatus.CONVERTED to 0,
                    ExportFidelityStatus.APPROXIMATED to 0,
                    ExportFidelityStatus.PRESERVED_ONLY to 0,
                    ExportFidelityStatus.LOST to 1,
                ),
                ElementType.CHART to mapOf(
                    ExportFidelityStatus.CONVERTED to 0,
                    ExportFidelityStatus.APPROXIMATED to 0,
                    ExportFidelityStatus.PRESERVED_ONLY to 0,
                    ExportFidelityStatus.LOST to 1,
                ),
                ElementType.TABLE to mapOf(
                    ExportFidelityStatus.CONVERTED to 0,
                    ExportFidelityStatus.APPROXIMATED to 1,
                    ExportFidelityStatus.PRESERVED_ONLY to 0,
                    ExportFidelityStatus.LOST to 0,
                ),
            ),
            fidelity.statusCountsByType,
        )
        assertEquals(3, fidelity.unsupportedElementCount)
        assertFalse(fidelity.isLossless)
        assertEquals(notices, fidelity.notices)
        assertEquals(listOf(notices[6], notices[7]), fidelity.documentNotices)
        assertEquals(
            mapOf(
                ExportNoticeKind.LAYOUT_APPROXIMATION to 4,
                ExportNoticeKind.UNSUPPORTED_HYPERLINK to 1,
                ExportNoticeKind.UNSUPPORTED_SHAPE to 1,
                ExportNoticeKind.MISSING_ASSET to 1,
                ExportNoticeKind.UNSUPPORTED_ELEMENT to 1,
            ),
            fidelity.noticeCounts,
        )

        val formatted = ExportFidelityTextFormatter.format(fidelity)
        assertTrue(formatted.contains("Format: PDF\n"))
        assertTrue(formatted.contains("Statuses: converted=1, approximated=2, preservedOnly=1, lost=2\n"))
        assertTrue(formatted.contains("- p1 (PARAGRAPH): APPROXIMATED\n"))
        assertTrue(formatted.contains("  - UNSUPPORTED_HYPERLINK: URL\n"))
        assertTrue(formatted.contains("- image (IMAGE): LOST\n"))
        assertTrue(formatted.contains("- chart (CHART): LOST\n"))
        assertTrue(formatted.contains("- UNSUPPORTED_ELEMENT [element=ghost]: unknown element\n"))
        assertTrue(formatted.contains("- LAYOUT_APPROXIMATION: document level\n"))
        assertFalse(formatted.contains("TOP SECRET"))
    }
}
