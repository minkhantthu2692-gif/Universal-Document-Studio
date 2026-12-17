package com.universaldocumentstudio.app.domain.editor

import com.universaldocumentstudio.app.domain.ir.Bounds
import com.universaldocumentstudio.app.domain.ir.ChartKind
import com.universaldocumentstudio.app.domain.ir.ChartPayload
import com.universaldocumentstudio.app.domain.ir.ChartSeries
import com.universaldocumentstudio.app.domain.ir.Confidence
import com.universaldocumentstudio.app.domain.ir.ConfidenceScale
import com.universaldocumentstudio.app.domain.ir.ConfidenceSource
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.Editability
import com.universaldocumentstudio.app.domain.ir.ElementStyle
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.EngineProvenance
import com.universaldocumentstudio.app.domain.ir.LayoutMode
import com.universaldocumentstudio.app.domain.ir.LengthUnit
import com.universaldocumentstudio.app.domain.ir.ProvenanceState
import com.universaldocumentstudio.app.domain.ir.SourceKind
import com.universaldocumentstudio.app.domain.ir.SourceMapping
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartEditorTest {
    private fun baseElement(
        id: String,
        type: ElementType,
    ) = DocumentElement(
        id = id,
        type = type,
        parentId = "section-1",
        order = 3,
        layoutMode = LayoutMode.FIXED,
        bounds = Bounds(20.0, 30.0, 400.0, 240.0, LengthUnit.POINT),
        style = ElementStyle(reference = "ChartBlock"),
        sourceMapping = SourceMapping(
            sourceKind = SourceKind.PPTX,
            pageIndex = 2,
            packagePart = "ppt/charts/chart1.xml",
        ),
        confidence = Confidence.Reported(
            value = 0.9,
            scale = ConfidenceScale.PROBABILITY_0_1,
            source = ConfidenceSource.NATIVE,
        ),
        provenance = ProvenanceState.DETECTED,
        engine = EngineProvenance(engineId = "test-pptx-engine"),
        editability = Editability.NATIVE,
        extensions = mapOf("keepElement" to JsonPrimitive("yes")),
    )

    private fun chartPayload() = ChartPayload(
        kind = ChartKind.BAR,
        title = "Quarterly sales",
        categories = listOf("Q1", "Q2", "Q3"),
        series = listOf(
            ChartSeries(
                name = "Online",
                values = listOf(12.0, 18.0, null),
                unit = "k",
                sourceAssetId = "asset-online",
                extensions = mapOf("keepSeries" to JsonPrimitive("yes")),
            ),
            ChartSeries(
                name = "Retail",
                values = listOf(9.0, 14.0, 19.0),
                unit = null,
            ),
        ),
        confidence = Confidence.Reported(
            value = 0.75,
            scale = ConfidenceScale.PROBABILITY_0_1,
            source = ConfidenceSource.NATIVE,
        ),
        extensions = mapOf("keepChart" to JsonPrimitive("yes")),
    )

    private fun chartElement(
        id: String = "chart-1",
        chart: ChartPayload? = chartPayload(),
    ) = baseElement(id, ElementType.CHART).copy(chart = chart)

    private fun mapped(element: DocumentElement = chartElement()): EditableChart =
        when (val outcome = DocumentIrChartEditor.fromElement(element)) {
            is ChartMappingOutcome.Success -> outcome.chart
            is ChartMappingOutcome.Failure -> error("Expected success but got ${outcome.reason}")
        }

    private fun successElement(result: ChartElementOutcome): DocumentElement =
        when (result) {
            is ChartElementOutcome.Success -> result.element
            is ChartElementOutcome.Failure -> error("Expected success but got ${result.reason}")
        }

    private fun successChart(result: ChartEditResult): EditableChart =
        when (result) {
            is ChartEditResult.Success -> result.chart
            is ChartEditResult.Failure -> error("Expected success but got ${result.reason}")
        }

    @Test
    fun `chart element maps to editable model and round trips unchanged`() {
        val element = chartElement()
        val chart = mapped(element)

        assertEquals("chart-1", chart.elementId)
        assertEquals(ChartKind.BAR, chart.kind)
        assertEquals("Quarterly sales", chart.title)
        assertEquals(listOf("Q1", "Q2", "Q3"), chart.categories)
        assertEquals(2, chart.series.size)
        assertEquals("Online", chart.series[0].name)
        assertEquals(listOf(12.0, 18.0, null), chart.series[0].values)
        assertEquals("k", chart.series[0].unit)
        assertEquals("", chart.series[1].unit)
        assertFalse(chart.series[0].isEdited)
        assertFalse(chart.series[1].isEdited)
        assertFalse(chart.isEdited)
        assertFalse(chart.isEmpty)
        assertSame(element.chart, chart.sourceChart)
        assertSame(element.chart?.series?.get(0), chart.series[0].sourceSeries)
        assertEquals(element, successElement(DocumentIrChartEditor.toElement(element, chart)))
    }

    @Test
    fun `mapping returns typed failures for unsupported types missing payloads and blank ids`() {
        val paragraph = DocumentElement(id = "p", type = ElementType.PARAGRAPH)

        assertEquals(
            ChartMappingOutcome.Failure(ChartMappingFailure.UNSUPPORTED_ELEMENT_TYPE),
            DocumentIrChartEditor.fromElement(paragraph),
        )
        assertEquals(
            ChartMappingOutcome.Failure(ChartMappingFailure.MISSING_CHART_PAYLOAD),
            DocumentIrChartEditor.fromElement(chartElement(chart = null)),
        )
        assertEquals(
            ChartMappingOutcome.Failure(ChartMappingFailure.BLANK_ELEMENT_ID),
            DocumentIrChartEditor.fromElement(DocumentElement(id = " ", type = ElementType.CHART)),
        )
        assertEquals(
            ChartElementOutcome.Failure(ChartMappingFailure.UNSUPPORTED_ELEMENT_TYPE),
            DocumentIrChartEditor.toElement(paragraph, mapped()),
        )
        assertEquals(
            ChartElementOutcome.Failure(ChartMappingFailure.MISSING_CHART_PAYLOAD),
            DocumentIrChartEditor.toElement(chartElement(chart = null), mapped()),
        )
        assertEquals(
            ChartElementOutcome.Failure(ChartMappingFailure.BLANK_ELEMENT_ID),
            DocumentIrChartEditor.toElement(
                DocumentElement(id = " ", type = ElementType.CHART),
                mapped(),
            ),
        )
        assertEquals(
            ChartElementOutcome.Failure(ChartMappingFailure.ELEMENT_ID_MISMATCH),
            DocumentIrChartEditor.toElement(chartElement(id = "other-chart"), mapped()),
        )
    }

    @Test
    fun `mapping rejects non-finite source values and keeps missing values missing`() {
        val nanSeries = chartPayload().copy(
            series = listOf(
                ChartSeries(name = "Bad", values = listOf(1.0, Double.NaN)),
            ),
        )
        assertEquals(
            ChartMappingOutcome.Failure(ChartMappingFailure.INVALID_NUMBER),
            DocumentIrChartEditor.fromElement(chartElement(chart = nanSeries)),
        )
        val infiniteSeries = chartPayload().copy(
            series = listOf(
                ChartSeries(name = "Bad", values = listOf(Double.POSITIVE_INFINITY)),
            ),
        )
        assertEquals(
            ChartMappingOutcome.Failure(ChartMappingFailure.INVALID_NUMBER),
            DocumentIrChartEditor.fromChartPayload(infiniteSeries),
        )
        val missing = chartPayload().copy(
            series = listOf(ChartSeries(name = "Empty", values = listOf(null, null))),
        )
        val mappedMissing = when (val outcome = DocumentIrChartEditor.fromChartPayload(missing)) {
            is ChartMappingOutcome.Success -> outcome.chart
            is ChartMappingOutcome.Failure -> error("Expected success but got ${outcome.reason}")
        }
        assertEquals(listOf(null, null), mappedMissing.series.single().values)
    }

    @Test
    fun `title and unit keep null versus empty and rewrite only edited text`() {
        val nullTitleElement = chartElement(
            chart = chartPayload().copy(
                title = null,
                series = listOf(
                    ChartSeries(name = "A", values = listOf(1.0), unit = null),
                ),
            ),
        )
        val nullTitle = mapped(nullTitleElement)
        assertEquals("", nullTitle.title)
        assertEquals("", nullTitle.series.single().unit)
        assertFalse(nullTitle.isEdited)
        assertEquals(nullTitleElement, successElement(DocumentIrChartEditor.toElement(nullTitleElement, nullTitle)))

        val titled = successChart(nullTitle.withTitle("Sales"))
        assertTrue(titled.isEdited)
        assertEquals("Sales", successElement(DocumentIrChartEditor.toElement(nullTitleElement, titled)).chart?.title)
        val cleared = successChart(titled.withTitle(""))
        assertNull(successElement(DocumentIrChartEditor.toElement(nullTitleElement, cleared)).chart?.title)
        assertEquals(nullTitleElement, successElement(DocumentIrChartEditor.toElement(nullTitleElement, cleared)))

        val emptySourceElement = chartElement(
            chart = chartPayload().copy(
                title = "",
                series = listOf(ChartSeries(name = "A", values = listOf(1.0), unit = "")),
            ),
        )
        val emptySource = mapped(emptySourceElement)
        val clearedEmpty = successChart(successChart(emptySource.withTitle("X")).withTitle(""))
        assertEquals(
            "",
            successElement(DocumentIrChartEditor.toElement(emptySourceElement, clearedEmpty)).chart?.title,
        )
        val unitEdited = successChart(emptySource.withSeriesUnit(0, "k"))
        assertEquals(
            "k",
            successElement(DocumentIrChartEditor.toElement(emptySourceElement, unitEdited)).chart?.series?.single()?.unit,
        )
        val unitCleared = successChart(unitEdited.withSeriesUnit(0, ""))
        assertEquals(
            "",
            successElement(DocumentIrChartEditor.toElement(emptySourceElement, unitCleared)).chart?.series?.single()?.unit,
        )
        assertEquals(
            emptySourceElement,
            successElement(DocumentIrChartEditor.toElement(emptySourceElement, unitCleared)),
        )
    }

    @Test
    fun `kind and category edits rewrite payload and validate indices`() {
        val element = chartElement()
        val chart = mapped(element)

        assertSame(chart, successChart(chart.withKind(ChartKind.BAR)))
        val line = successChart(chart.withKind(ChartKind.LINE))
        assertTrue(line.isEdited)
        assertEquals(ChartKind.LINE, successElement(DocumentIrChartEditor.toElement(element, line)).chart?.kind)

        assertSame(chart, successChart(chart.withCategory(0, "Q1")))
        val renamed = successChart(chart.withCategory(1, "Second quarter"))
        assertEquals(
            listOf("Q1", "Second quarter", "Q3"),
            successElement(DocumentIrChartEditor.toElement(element, renamed)).chart?.categories,
        )
        assertEquals(
            ChartEditResult.Failure(ChartEditFailure.CATEGORY_OUT_OF_RANGE),
            chart.withCategory(3, "Q4"),
        )
        assertEquals(
            ChartEditResult.Failure(ChartEditFailure.CATEGORY_OUT_OF_RANGE),
            chart.withCategory(-1, "Q0"),
        )
    }

    @Test
    fun `value edits validate numbers and ranges and preserve metadata`() {
        val element = chartElement()
        val chart = mapped(element)

        assertSame(chart, successChart(chart.withValue(0, 0, 12.0)))
        val edited = successChart(successChart(chart.withValue(0, 1, 20.0)).withValue(1, 2, null))
        assertEquals(listOf(12.0, 20.0, null), edited.series[0].values)
        assertEquals(listOf(9.0, 14.0, null), edited.series[1].values)
        assertTrue(edited.series[0].isEdited)
        assertTrue(edited.series[1].isEdited)
        assertTrue(edited.isEdited)

        val result = successElement(DocumentIrChartEditor.toElement(element, edited))
        assertEquals(listOf(12.0, 20.0, null), result.chart?.series?.get(0)?.values)
        assertEquals(listOf(9.0, 14.0, null), result.chart?.series?.get(1)?.values)
        assertEquals(element.chart?.extensions, result.chart?.extensions)
        assertEquals(element.chart?.confidence, result.chart?.confidence)
        assertEquals(element.chart?.series?.get(0)?.sourceAssetId, result.chart?.series?.get(0)?.sourceAssetId)
        assertEquals(element.chart?.series?.get(0)?.extensions, result.chart?.series?.get(0)?.extensions)
        assertEquals(element.bounds, result.bounds)
        assertEquals(element.style, result.style)
        assertEquals(element.sourceMapping, result.sourceMapping)
        assertEquals(element.confidence, result.confidence)
        assertEquals(element.provenance, result.provenance)
        assertEquals(element.engine, result.engine)
        assertEquals(element.extensions, result.extensions)
        assertEquals("Quarterly sales", element.chart?.title)

        assertEquals(
            ChartEditResult.Failure(ChartEditFailure.SERIES_OUT_OF_RANGE),
            chart.withValue(2, 0, 1.0),
        )
        assertEquals(
            ChartEditResult.Failure(ChartEditFailure.VALUE_OUT_OF_RANGE),
            chart.withValue(0, 3, 1.0),
        )
        assertEquals(
            ChartEditResult.Failure(ChartEditFailure.VALUE_OUT_OF_RANGE),
            chart.withValue(0, -1, 1.0),
        )
        assertEquals(
            ChartEditResult.Failure(ChartEditFailure.INVALID_NUMBER),
            chart.withValue(0, 0, Double.NaN),
        )
        assertEquals(
            ChartEditResult.Failure(ChartEditFailure.INVALID_NUMBER),
            chart.withValue(0, 0, Double.NEGATIVE_INFINITY),
        )
    }

    @Test
    fun `value edit pads missing rows from the categories and keeps them null`() {
        val element = chartElement(
            chart = chartPayload().copy(
                categories = listOf("Q1", "Q2", "Q3"),
                series = listOf(
                    ChartSeries(name = "Short", values = listOf(5.0)),
                ),
            ),
        )
        val chart = mapped(element)

        val extended = successChart(chart.withValue(0, 2, 7.0))
        assertEquals(listOf(5.0, null, 7.0), extended.series.single().values)
        val result = successElement(DocumentIrChartEditor.toElement(element, extended))
        assertEquals(listOf(5.0, null, 7.0), result.chart?.series?.single()?.values)
    }

    @Test
    fun `adding and removing categories keeps every series aligned`() {
        val element = chartElement(
            chart = chartPayload().copy(
                categories = listOf("Q1", "Q2"),
                series = listOf(
                    ChartSeries(name = "A", values = listOf(1.0, 2.0)),
                    ChartSeries(name = "B", values = listOf(3.0)),
                ),
            ),
        )
        val chart = mapped(element)

        val added = successChart(chart.withCategoryAdded("Q3"))
        assertEquals(listOf("Q1", "Q2", "Q3"), added.categories)
        assertEquals(listOf(1.0, 2.0, null), added.series[0].values)
        assertEquals(listOf(3.0, null), added.series[1].values)
        val addedPayload = successElement(DocumentIrChartEditor.toElement(element, added)).chart
        assertEquals(listOf("Q1", "Q2", "Q3"), addedPayload?.categories)
        assertEquals(listOf(1.0, 2.0, null), addedPayload?.series?.get(0)?.values)

        val removed = successChart(chart.withCategoryRemoved(0))
        assertEquals(listOf("Q2"), removed.categories)
        assertEquals(listOf(2.0), removed.series[0].values)
        assertTrue(removed.series[1].values.isEmpty())
        val removedPayload = successElement(DocumentIrChartEditor.toElement(element, removed)).chart
        assertEquals(listOf("Q2"), removedPayload?.categories)
        assertEquals(listOf(2.0), removedPayload?.series?.get(0)?.values)

        assertEquals(
            ChartEditResult.Failure(ChartEditFailure.CATEGORY_OUT_OF_RANGE),
            chart.withCategoryRemoved(2),
        )
        assertEquals(
            ChartEditResult.Failure(ChartEditFailure.CATEGORY_OUT_OF_RANGE),
            chart.withCategoryRemoved(-1),
        )
    }

    @Test
    fun `adding and removing series uses missing values and never invents data`() {
        val element = chartElement()
        val chart = mapped(element)

        val added = successChart(chart.withSeriesAdded("Wholesale", unit = "k"))
        assertEquals(3, added.series.size)
        val newSeries = added.series.last()
        assertEquals("Wholesale", newSeries.name)
        assertEquals("k", newSeries.unit)
        assertEquals(listOf(null, null, null), newSeries.values)
        assertNull(newSeries.sourceSeries)
        assertTrue(newSeries.isEdited)

        val filled = successChart(successChart(added.withSeriesName(2, "Wholesale")).withValue(2, 0, 4.0))
        val payload = successElement(DocumentIrChartEditor.toElement(element, filled)).chart
        assertEquals(3, payload?.series?.size)
        assertEquals("Wholesale", payload?.series?.get(2)?.name)
        assertEquals("k", payload?.series?.get(2)?.unit)
        assertEquals(listOf(4.0, null, null), payload?.series?.get(2)?.values)
        assertNull(payload?.series?.get(2)?.sourceAssetId)
        assertTrue(payload?.series?.get(2)?.extensions?.isEmpty() == true)
        assertEquals("asset-online", payload?.series?.get(0)?.sourceAssetId)
        assertEquals(element.chart?.series?.get(0)?.extensions, payload?.series?.get(0)?.extensions)

        val removed = successChart(chart.withSeriesRemoved(0))
        assertEquals(1, removed.series.size)
        assertEquals("Retail", removed.series.single().name)
        val removedPayload = successElement(DocumentIrChartEditor.toElement(element, removed)).chart
        assertEquals(listOf("Retail"), removedPayload?.series?.map { it.name })

        assertEquals(
            ChartEditResult.Failure(ChartEditFailure.SERIES_OUT_OF_RANGE),
            chart.withSeriesRemoved(2),
        )
        assertEquals(
            ChartEditResult.Failure(ChartEditFailure.SERIES_OUT_OF_RANGE),
            chart.withSeriesName(2, "x"),
        )
        assertEquals(
            ChartEditResult.Failure(ChartEditFailure.SERIES_OUT_OF_RANGE),
            chart.withSeriesUnit(2, "k"),
        )
        assertSame(chart, successChart(chart.withSeriesName(0, "Online")))
        assertSame(chart, successChart(chart.withSeriesUnit(0, "k")))
    }

    @Test
    fun `chart reports empty and edited state and bounded history`() {
        val emptySource = ChartPayload(kind = ChartKind.BAR)
        val empty = EditableChart(elementId = "chart-empty", sourceChart = emptySource)
        assertTrue(empty.isEmpty)
        assertFalse(empty.isEdited)
        assertFalse(empty.series.any { it.isEdited })
        assertEquals(0, empty.rowCount)

        val chart = mapped()
        assertTrue(successChart(chart.withTitle("New")).isEdited)
        val history = ChartEditorHistory(chart, limit = 2)
        val first = successChart(chart.withTitle("First"))
        val second = successChart(chart.withTitle("Second"))
        val third = successChart(chart.withTitle("Third"))

        history.record(first)
        history.record(second)
        history.record(third)
        history.record(third)
        assertTrue(history.canUndo)
        assertFalse(history.canRedo)
        assertEquals(second, history.undo())
        assertEquals(first, history.undo())
        assertNull(history.undo())
        assertTrue(history.canRedo)
        assertEquals(second, history.redo())
        assertEquals(third, history.redo())
        assertNull(history.redo())

        history.reset(chart)
        assertFalse(history.canUndo)
        assertFalse(history.canRedo)
        assertEquals(chart, history.current)
    }

    @Test
    fun `chart preview computes value fractions baseline and missing cells`() {
        val chart = mapped(
            chartElement(
                chart = ChartPayload(
                    kind = ChartKind.BAR,
                    categories = listOf("Q1", "Q2", "Q3"),
                    series = listOf(
                        ChartSeries(name = "A", values = listOf(10.0, null, -5.0)),
                        ChartSeries(name = "B", values = listOf(5.0, 15.0, 0.0)),
                    ),
                ),
            ),
        )
        val preview = chartPreview(chart)

        assertTrue(preview.drawable)
        assertEquals(ChartKind.BAR, preview.kind)
        assertNull(preview.title)
        assertEquals(3, preview.categoryCount)
        assertEquals(-5.0, preview.minValue!!, 0.0)
        assertEquals(15.0, preview.maxValue!!, 0.0)
        assertEquals(0.25f, preview.baselineFraction!!, 0.001f)

        val first = preview.series[0]
        assertEquals(listOf(1), first.missingCategoryIndices)
        assertEquals(2, first.values.size)
        assertEquals(0, first.values[0].categoryIndex)
        assertEquals("Q1", first.values[0].category)
        assertEquals(0.75f, first.values[0].valueFraction, 0.001f)
        assertEquals(0f, first.values[1].valueFraction, 0.001f)
        assertNull(first.values[0].pieFraction)

        val second = preview.series[1]
        assertTrue(second.missingCategoryIndices.isEmpty())
        assertEquals(0.5f, second.values[0].valueFraction, 0.001f)
        assertEquals(1f, second.values[1].valueFraction, 0.001f)
        assertEquals(0.25f, second.values[2].valueFraction, 0.001f)
    }

    @Test
    fun `chart preview pie shares use only positive values of first series`() {
        val chart = mapped(
            chartElement(
                chart = ChartPayload(
                    kind = ChartKind.PIE,
                    categories = listOf("A", "B", "C", "D"),
                    series = listOf(
                        ChartSeries(name = "First", values = listOf(1.0, 1.0, 2.0, 0.0)),
                        ChartSeries(name = "Second", values = listOf(5.0, 5.0, 5.0, 5.0)),
                    ),
                ),
            ),
        )
        val preview = chartPreview(chart)

        assertTrue(preview.drawable)
        val first = preview.series[0].values
        assertEquals(4, first.size)
        assertEquals(0.25f, first[0].pieFraction!!, 0.001f)
        assertEquals(0.25f, first[1].pieFraction!!, 0.001f)
        assertEquals(0.5f, first[2].pieFraction!!, 0.001f)
        assertNull(first[3].pieFraction)
        assertNull(preview.series[1].values[0].pieFraction)

        val nonPositive = chartPreview(
            mapped(
                chartElement(
                    chart = ChartPayload(
                        kind = ChartKind.PIE,
                        categories = listOf("A", "B"),
                        series = listOf(ChartSeries(name = "First", values = listOf(-2.0, 0.0))),
                    ),
                ),
            ),
        )
        assertFalse(nonPositive.drawable)
        assertTrue(nonPositive.series.single().values.all { it.pieFraction == null })
    }

    @Test
    fun `chart preview reports unsupported kinds and empty data as not drawable`() {
        val unsupported = chartPreview(
            mapped(
                chartElement(
                    chart = ChartPayload(
                        kind = ChartKind.OTHER,
                        categories = listOf("A"),
                        series = listOf(ChartSeries(name = "A", values = listOf(1.0))),
                    ),
                ),
            ),
        )
        assertFalse(unsupported.drawable)
        assertTrue(unsupported.series.isEmpty())
        assertNull(unsupported.minValue)
        assertNull(unsupported.maxValue)

        val unknown = chartPreview(
            mapped(
                chartElement(
                    chart = ChartPayload(
                        kind = ChartKind.UNKNOWN,
                        categories = listOf("A"),
                        series = listOf(ChartSeries(name = "A", values = listOf(1.0))),
                    ),
                ),
            ),
        )
        assertFalse(unknown.drawable)

        val allMissing = chartPreview(
            mapped(
                chartElement(
                    chart = ChartPayload(
                        kind = ChartKind.LINE,
                        categories = listOf("A", "B"),
                        series = listOf(ChartSeries(name = "A", values = listOf(null, null))),
                    ),
                ),
            ),
        )
        assertFalse(allMissing.drawable)
        assertEquals(listOf(0, 1), allMissing.series.single().missingCategoryIndices)

        val empty = chartPreview(
            EditableChart(elementId = "chart-empty", kind = ChartKind.BAR, sourceChart = ChartPayload()),
        )
        assertFalse(empty.drawable)
        assertTrue(empty.series.isEmpty())
        assertEquals(0, empty.categoryCount)
    }

    @Test
    fun `chart preview includes trailing series values beyond the categories`() {
        val chart = mapped(
            chartElement(
                chart = ChartPayload(
                    kind = ChartKind.LINE,
                    categories = listOf("Only"),
                    series = listOf(ChartSeries(name = "A", values = listOf(1.0, 2.0, 3.0))),
                ),
            ),
        )
        assertEquals(3, chart.rowCount)
        val preview = chartPreview(chart)
        assertEquals(3, preview.categoryCount)
        assertEquals(3, preview.series.single().values.size)
        assertEquals("", preview.series.single().values[1].category)
        assertEquals(1f, preview.series.single().values[2].valueFraction, 0.001f)
        assertEquals(1f / 3f, preview.series.single().values[0].valueFraction, 0.001f)
    }
}
