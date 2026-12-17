package com.universaldocumentstudio.app.domain.editor

import com.universaldocumentstudio.app.domain.ir.ChartKind
import com.universaldocumentstudio.app.domain.ir.ChartPayload
import com.universaldocumentstudio.app.domain.ir.ChartSeries

/** Typed failures for editable chart operations. */
enum class ChartEditFailure {
    INVALID_NUMBER,
    CATEGORY_OUT_OF_RANGE,
    SERIES_OUT_OF_RANGE,
    VALUE_OUT_OF_RANGE,
}

sealed interface ChartEditResult {
    data class Success(val chart: EditableChart) : ChartEditResult

    data class Failure(val reason: ChartEditFailure) : ChartEditResult
}

/**
 * Compose-free editable chart series mapped from a Document IR [ChartSeries].
 *
 * Empty [unit] means no unit. [sourceSeries] is retained so unedited values, units, source asset
 * references and extensions round-trip exactly. A new series added by the user has a null source.
 */
data class EditableChartSeries(
    val name: String,
    val values: List<Double?> = emptyList(),
    val unit: String = "",
    val sourceSeries: ChartSeries? = null,
) {
    init {
        require(values.all { it == null || it.isFinite() }) {
            "series values must be null or finite"
        }
    }

    val isEdited: Boolean
        get() {
            val source = sourceSeries ?: return true
            return name != source.name ||
                values != source.values ||
                unit != source.unit.orEmpty()
        }
}

/**
 * Compose-free editable chart mapped from a Document IR `CHART` element.
 *
 * The model is in-memory only. It retains [sourceChart] so unedited kind, title, categories,
 * series, confidence, extensions and element metadata round-trip unchanged. A null title or unit
 * is represented as an empty string for editing and restored to its source null/empty form when
 * unchanged. Missing cell values stay `null` and are never turned into zero. The model does not
 * invent labels, legends or formatting that the IR does not carry.
 */
data class EditableChart(
    val elementId: String,
    val kind: ChartKind = ChartKind.BAR,
    val title: String = "",
    val categories: List<String> = emptyList(),
    val series: List<EditableChartSeries> = emptyList(),
    val sourceChart: ChartPayload = ChartPayload(),
) {
    init {
        require(elementId.isNotBlank()) { "elementId must not be blank" }
    }

    val isEdited: Boolean
        get() = kind != sourceChart.kind ||
            title != sourceChart.title.orEmpty() ||
            categories != sourceChart.categories ||
            series.size != sourceChart.series.size ||
            series.any { it.isEdited }

    val isEmpty: Boolean
        get() = title.isEmpty() && categories.isEmpty() && series.isEmpty()

    /** Number of data rows: categories plus any trailing series values without a category. */
    val rowCount: Int
        get() = maxOf(categories.size, series.maxOfOrNull { it.values.size } ?: 0)

    fun withKind(kind: ChartKind): ChartEditResult {
        if (kind == this.kind) return ChartEditResult.Success(this)
        return ChartEditResult.Success(copy(kind = kind))
    }

    fun withTitle(title: String): ChartEditResult {
        if (title == this.title) return ChartEditResult.Success(this)
        return ChartEditResult.Success(copy(title = title))
    }

    fun withCategory(index: Int, value: String): ChartEditResult {
        if (index !in categories.indices) {
            return ChartEditResult.Failure(ChartEditFailure.CATEGORY_OUT_OF_RANGE)
        }
        if (value == categories[index]) return ChartEditResult.Success(this)
        val next = categories.toMutableList().also { it[index] = value }
        return ChartEditResult.Success(copy(categories = next))
    }

    /**
     * Appends a category. Every series gains a trailing missing (`null`) value, so no number is
     * invented for the new row.
     */
    fun withCategoryAdded(name: String): ChartEditResult {
        val nextCategories = categories + name
        val nextSeries = series.map { it.copy(values = it.values + null) }
        return ChartEditResult.Success(copy(categories = nextCategories, series = nextSeries))
    }

    /** Removes the category and the value at the same row index from every series. */
    fun withCategoryRemoved(index: Int): ChartEditResult {
        if (index !in categories.indices) {
            return ChartEditResult.Failure(ChartEditFailure.CATEGORY_OUT_OF_RANGE)
        }
        val nextCategories = categories.toMutableList().also { it.removeAt(index) }
        val nextSeries = series.map { item ->
            if (index < item.values.size) {
                item.copy(values = item.values.toMutableList().also { it.removeAt(index) })
            } else {
                item
            }
        }
        return ChartEditResult.Success(copy(categories = nextCategories, series = nextSeries))
    }

    fun withSeriesName(seriesIndex: Int, name: String): ChartEditResult {
        val current = series.getOrNull(seriesIndex)
            ?: return ChartEditResult.Failure(ChartEditFailure.SERIES_OUT_OF_RANGE)
        if (name == current.name) return ChartEditResult.Success(this)
        return ChartEditResult.Success(replaceSeries(seriesIndex, current.copy(name = name)))
    }

    fun withSeriesUnit(seriesIndex: Int, unit: String): ChartEditResult {
        val current = series.getOrNull(seriesIndex)
            ?: return ChartEditResult.Failure(ChartEditFailure.SERIES_OUT_OF_RANGE)
        if (unit == current.unit) return ChartEditResult.Success(this)
        return ChartEditResult.Success(replaceSeries(seriesIndex, current.copy(unit = unit)))
    }

    /**
     * Appends a new series whose values are all missing (`null`) for the current categories and
     * any trailing rows of other series. No value is invented.
     */
    fun withSeriesAdded(name: String, unit: String = ""): ChartEditResult {
        val newSeries = EditableChartSeries(
            name = name,
            values = List(rowCount) { null },
            unit = unit,
            sourceSeries = null,
        )
        return ChartEditResult.Success(copy(series = series + newSeries))
    }

    fun withSeriesRemoved(seriesIndex: Int): ChartEditResult {
        if (seriesIndex !in series.indices) {
            return ChartEditResult.Failure(ChartEditFailure.SERIES_OUT_OF_RANGE)
        }
        val next = series.toMutableList().also { it.removeAt(seriesIndex) }
        return ChartEditResult.Success(copy(series = next))
    }

    /**
     * Replaces one value. The row must exist in the categories or in the series values. Reading
     * beyond the current stored values pads the series with `null` up to that row, then sets the
     * user-entered value. Non-finite numbers are rejected.
     */
    fun withValue(seriesIndex: Int, valueIndex: Int, value: Double?): ChartEditResult {
        val current = series.getOrNull(seriesIndex)
            ?: return ChartEditResult.Failure(ChartEditFailure.SERIES_OUT_OF_RANGE)
        if (value != null && !value.isFinite()) {
            return ChartEditResult.Failure(ChartEditFailure.INVALID_NUMBER)
        }
        if (valueIndex < 0 || valueIndex >= maxOf(current.values.size, categories.size)) {
            return ChartEditResult.Failure(ChartEditFailure.VALUE_OUT_OF_RANGE)
        }
        if (valueIndex < current.values.size && current.values[valueIndex] == value) {
            return ChartEditResult.Success(this)
        }
        val nextValues = MutableList(maxOf(current.values.size, valueIndex + 1)) { position ->
            current.values.getOrNull(position)
        }
        nextValues[valueIndex] = value
        return ChartEditResult.Success(
            replaceSeries(seriesIndex, current.copy(values = nextValues)),
        )
    }

    private fun replaceSeries(index: Int, next: EditableChartSeries): EditableChart =
        copy(series = series.toMutableList().also { it[index] = next })
}

/** Bounded in-memory snapshot history for chart edits. P3.9 replaces this with commands. */
class ChartEditorHistory(initial: EditableChart, limit: Int = 100) {
    init { require(limit > 0) { "history limit must be positive" } }
    private val limit = limit
    private val undoStack = ArrayDeque<EditableChart>()
    private val redoStack = ArrayDeque<EditableChart>()

    var current: EditableChart = initial
        private set

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun record(next: EditableChart): EditableChart {
        if (next == current) return current
        undoStack.addLast(current)
        while (undoStack.size > limit) undoStack.removeFirst()
        redoStack.clear()
        current = next
        return current
    }

    fun undo(): EditableChart? {
        val previous = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(current)
        current = previous
        return current
    }

    fun redo(): EditableChart? {
        val next = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(current)
        current = next
        return current
    }

    fun reset(chart: EditableChart): EditableChart {
        undoStack.clear()
        redoStack.clear()
        current = chart
        return current
    }
}
