package com.universaldocumentstudio.app.domain.editor

import com.universaldocumentstudio.app.domain.ir.ChartKind

/**
 * Compose-free preview value for one chart cell.
 *
 * [valueFraction] is the position in the value domain (`0.0` = domain minimum, `1.0` = domain
 * maximum). [pieFraction] is the share of positive values in the first series when the kind is
 * [ChartKind.PIE]; it is null for other kinds, other series and non-positive values.
 */
data class ChartPreviewValue(
    val categoryIndex: Int,
    val category: String,
    val value: Double,
    val valueFraction: Float,
    val pieFraction: Float?,
)

/** Compose-free preview series. Missing (`null`) cells are listed, never turned into zero. */
data class ChartPreviewSeries(
    val seriesIndex: Int,
    val name: String,
    val unit: String?,
    val values: List<ChartPreviewValue>,
    val missingCategoryIndices: List<Int>,
)

/**
 * Compose-free preview data for a chart.
 *
 * The value domain always includes zero so bars and areas have an honest baseline. Kinds
 * [ChartKind.OTHER] and [ChartKind.UNKNOWN] and charts without numeric values are not drawable.
 * Pie shares use positive values of the first series only; other series and non-positive values
 * are not drawn as slices.
 */
data class ChartPreview(
    val kind: ChartKind,
    val title: String?,
    val categories: List<String>,
    val categoryCount: Int,
    val series: List<ChartPreviewSeries>,
    val minValue: Double?,
    val maxValue: Double?,
    val baselineFraction: Float?,
    val drawable: Boolean,
)

fun chartPreview(chart: EditableChart): ChartPreview {
    val categoryCount = chart.rowCount
    val title = chart.title.takeIf { it.isNotEmpty() }
    val supported = chart.kind == ChartKind.BAR ||
        chart.kind == ChartKind.LINE ||
        chart.kind == ChartKind.PIE ||
        chart.kind == ChartKind.SCATTER ||
        chart.kind == ChartKind.AREA
    if (!supported) {
        return ChartPreview(
            kind = chart.kind,
            title = title,
            categories = chart.categories,
            categoryCount = categoryCount,
            series = emptyList(),
            minValue = null,
            maxValue = null,
            baselineFraction = null,
            drawable = false,
        )
    }

    val numericValues = chart.series.flatMap { item -> item.values.filterNotNull() }
    val dataMin = numericValues.minOrNull()
    val dataMax = numericValues.maxOrNull()
    val minValue = dataMin?.let { minOf(0.0, it) }
    val maxValue = dataMax?.let { maxOf(0.0, it) }
    val span = if (minValue != null && maxValue != null) maxValue - minValue else 0.0
    val baselineFraction = minValue?.let { min ->
        if (span > 0.0) ((0.0 - min) / span).toFloat() else 0f
    }

    val firstSeriesPositiveTotal = if (chart.kind == ChartKind.PIE) {
        chart.series.firstOrNull()?.values
            ?.filterNotNull()
            ?.filter { it > 0.0 }
            ?.sum()
            ?: 0.0
    } else {
        0.0
    }

    val previewSeries = chart.series.mapIndexed { seriesIndex, item ->
        val missing = mutableListOf<Int>()
        val values = mutableListOf<ChartPreviewValue>()
        item.values.forEachIndexed { categoryIndex, value ->
            if (value == null) {
                missing += categoryIndex
                return@forEachIndexed
            }
            val valueFraction = if (minValue != null && span > 0.0) {
                ((value - minValue) / span).toFloat()
            } else {
                0f
            }
            val pieFraction = if (
                chart.kind == ChartKind.PIE &&
                seriesIndex == 0 &&
                value > 0.0 &&
                firstSeriesPositiveTotal > 0.0
            ) {
                (value / firstSeriesPositiveTotal).toFloat()
            } else {
                null
            }
            values += ChartPreviewValue(
                categoryIndex = categoryIndex,
                category = chart.categories.getOrElse(categoryIndex) { "" },
                value = value,
                valueFraction = valueFraction,
                pieFraction = pieFraction,
            )
        }
        ChartPreviewSeries(
            seriesIndex = seriesIndex,
            name = item.name,
            unit = item.unit.takeIf { it.isNotEmpty() },
            values = values,
            missingCategoryIndices = missing,
        )
    }

    return ChartPreview(
        kind = chart.kind,
        title = title,
        categories = chart.categories,
        categoryCount = categoryCount,
        series = previewSeries,
        minValue = minValue,
        maxValue = maxValue,
        baselineFraction = baselineFraction,
        drawable = numericValues.isNotEmpty() &&
            (chart.kind != ChartKind.PIE || firstSeriesPositiveTotal > 0.0),
    )
}
