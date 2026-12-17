package com.universaldocumentstudio.app.domain.editor

import com.universaldocumentstudio.app.domain.ir.ChartPayload
import com.universaldocumentstudio.app.domain.ir.ChartSeries
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.ElementType

/** Typed outcomes of mapping a Document IR chart element into the editable model. */
enum class ChartMappingFailure {
    UNSUPPORTED_ELEMENT_TYPE,
    MISSING_CHART_PAYLOAD,
    BLANK_ELEMENT_ID,
    ELEMENT_KIND_MISMATCH,
    ELEMENT_ID_MISMATCH,
    INVALID_NUMBER,
}

sealed interface ChartMappingOutcome {
    data class Success(val chart: EditableChart) : ChartMappingOutcome

    data class Failure(val reason: ChartMappingFailure) : ChartMappingOutcome
}

sealed interface ChartElementOutcome {
    data class Success(val element: DocumentElement) : ChartElementOutcome

    data class Failure(val reason: ChartMappingFailure) : ChartElementOutcome
}

/**
 * Maps Document IR `CHART` elements to the editable model and back without mutating the source.
 *
 * Mapping never invents chart kinds, titles, categories, units or values. The source payload and
 * each source series are retained so unedited fields round-trip exactly, including confidence,
 * extensions, source asset references and element metadata. Only changed fields are rewritten.
 * Missing (`null`) values stay missing and non-finite source or edited values return a typed
 * failure.
 */
object DocumentIrChartEditor {
    fun fromElement(element: DocumentElement): ChartMappingOutcome {
        if (element.id.isBlank()) {
            return ChartMappingOutcome.Failure(ChartMappingFailure.BLANK_ELEMENT_ID)
        }
        if (element.type != ElementType.CHART) {
            return ChartMappingOutcome.Failure(ChartMappingFailure.UNSUPPORTED_ELEMENT_TYPE)
        }
        val payload = element.chart
            ?: return ChartMappingOutcome.Failure(ChartMappingFailure.MISSING_CHART_PAYLOAD)
        if (!hasFiniteValues(payload.series)) {
            return ChartMappingOutcome.Failure(ChartMappingFailure.INVALID_NUMBER)
        }
        return ChartMappingOutcome.Success(
            EditableChart(
                elementId = element.id,
                kind = payload.kind,
                title = payload.title.orEmpty(),
                categories = payload.categories,
                series = payload.series.map { series ->
                    EditableChartSeries(
                        name = series.name,
                        values = series.values,
                        unit = series.unit.orEmpty(),
                        sourceSeries = series,
                    )
                },
                sourceChart = payload,
            ),
        )
    }

    fun toElement(
        element: DocumentElement,
        chart: EditableChart,
    ): ChartElementOutcome {
        if (element.id.isBlank()) {
            return ChartElementOutcome.Failure(ChartMappingFailure.BLANK_ELEMENT_ID)
        }
        if (element.type != ElementType.CHART) {
            return ChartElementOutcome.Failure(ChartMappingFailure.UNSUPPORTED_ELEMENT_TYPE)
        }
        val source = element.chart
            ?: return ChartElementOutcome.Failure(ChartMappingFailure.MISSING_CHART_PAYLOAD)
        if (chart.elementId != element.id) {
            return ChartElementOutcome.Failure(ChartMappingFailure.ELEMENT_ID_MISMATCH)
        }
        if (!chart.series.all { item -> item.values.all { it == null || it.isFinite() } }) {
            return ChartElementOutcome.Failure(ChartMappingFailure.INVALID_NUMBER)
        }
        val payload = source.copy(
            kind = chart.kind,
            title = rewriteText(chart.title, source.title),
            categories = chart.categories,
            series = chart.series.map(::toSeries),
        )
        return ChartElementOutcome.Success(element.copy(chart = payload))
    }

    /** Convenience mapping used by callers that already hold a payload. */
    fun fromChartPayload(payload: ChartPayload): ChartMappingOutcome =
        fromElement(
            DocumentElement(
                id = "chart",
                type = ElementType.CHART,
                chart = payload,
            ),
        )

    private fun toSeries(editable: EditableChartSeries): ChartSeries {
        val source = editable.sourceSeries
        return if (source != null) {
            source.copy(
                name = editable.name,
                values = editable.values,
                unit = rewriteText(editable.unit, source.unit),
            )
        } else {
            ChartSeries(
                name = editable.name,
                values = editable.values,
                unit = rewriteText(editable.unit, null),
            )
        }
    }

    private fun hasFiniteValues(series: List<ChartSeries>): Boolean =
        series.all { item -> item.values.all { it == null || it.isFinite() } }

    private fun rewriteText(edited: String, source: String?): String? = when {
        edited == source.orEmpty() -> source
        edited.isEmpty() -> null
        else -> edited
    }
}
