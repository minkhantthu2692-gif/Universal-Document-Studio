package com.universaldocumentstudio.app.ui.editor

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.domain.editor.ChartEditFailure
import com.universaldocumentstudio.app.domain.editor.ChartEditResult
import com.universaldocumentstudio.app.domain.editor.ChartEditorHistory
import com.universaldocumentstudio.app.domain.editor.ChartMappingOutcome
import com.universaldocumentstudio.app.domain.editor.ChartPreview
import com.universaldocumentstudio.app.domain.editor.ChartPreviewValue
import com.universaldocumentstudio.app.domain.editor.DocumentIrChartEditor
import com.universaldocumentstudio.app.domain.editor.EditableChart
import com.universaldocumentstudio.app.domain.editor.chartPreview
import com.universaldocumentstudio.app.domain.ir.ChartKind
import com.universaldocumentstudio.app.domain.ir.ChartPayload
import com.universaldocumentstudio.app.domain.ir.ChartSeries
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.ui.theme.StudioSpacing
import kotlin.math.abs

object ChartEditorTestTags {
    const val SURFACE = "production-chart-editor"
    const val PREVIEW = "production-chart-preview"
    const val TITLE = "production-chart-title"
    const val ADD_CATEGORY = "production-chart-add-category"
    const val ADD_SERIES = "production-chart-add-series"
    const val UNDO = "production-chart-undo"
    const val REDO = "production-chart-redo"
    const val LOAD_SAMPLE = "production-chart-load-sample"
    const val CLEAR = "production-chart-clear"
    const val ERROR = "production-chart-error"

    fun kind(kind: ChartKind): String = "production-chart-kind-${kind.name.lowercase()}"

    fun category(index: Int): String = "production-chart-category-$index"

    fun categoryRemove(index: Int): String = "production-chart-category-remove-$index"

    fun seriesName(index: Int): String = "production-chart-series-name-$index"

    fun seriesUnit(index: Int): String = "production-chart-series-unit-$index"

    fun seriesRemove(index: Int): String = "production-chart-series-remove-$index"

    fun value(seriesIndex: Int, valueIndex: Int): String =
        "production-chart-value-$seriesIndex-$valueIndex"
}

private val chartSeriesPalette = listOf(
    ShapePaletteColor.BLUE,
    ShapePaletteColor.TEAL,
    ShapePaletteColor.AMBER,
    ShapePaletteColor.RED,
    ShapePaletteColor.INK,
)

@StringRes
private fun ChartKind.labelRes(): Int = when (this) {
    ChartKind.BAR -> R.string.chart_editor_kind_bar
    ChartKind.LINE -> R.string.chart_editor_kind_line
    ChartKind.PIE -> R.string.chart_editor_kind_pie
    ChartKind.SCATTER -> R.string.chart_editor_kind_scatter
    ChartKind.AREA -> R.string.chart_editor_kind_area
    ChartKind.OTHER -> R.string.chart_editor_kind_other
    ChartKind.UNKNOWN -> R.string.chart_editor_kind_unknown
}

@StringRes
private fun ChartEditFailure.messageRes(): Int = when (this) {
    ChartEditFailure.INVALID_NUMBER -> R.string.chart_error_invalid_number
    ChartEditFailure.CATEGORY_OUT_OF_RANGE -> R.string.chart_error_category_out_of_range
    ChartEditFailure.SERIES_OUT_OF_RANGE -> R.string.chart_error_series_out_of_range
    ChartEditFailure.VALUE_OUT_OF_RANGE -> R.string.chart_error_value_out_of_range
}

/** Synthetic in-memory chart sample: two series over four categories with one missing value. */
fun sampleEditableChart(): EditableChart {
    val element = DocumentElement(
        id = "chart-quarterly",
        type = ElementType.CHART,
        chart = ChartPayload(
            kind = ChartKind.BAR,
            title = "Quarterly sales",
            categories = listOf("Q1", "Q2", "Q3", "Q4"),
            series = listOf(
                ChartSeries(
                    name = "Online",
                    values = listOf(12.0, 18.0, 15.0, 22.0),
                    unit = "k",
                ),
                ChartSeries(
                    name = "Retail",
                    values = listOf(9.0, 14.0, null, 19.0),
                    unit = "k",
                ),
            ),
        ),
    )
    return when (val outcome = DocumentIrChartEditor.fromElement(element)) {
        is ChartMappingOutcome.Success -> outcome.chart
        is ChartMappingOutcome.Failure -> error("Sample chart must map: ${outcome.reason}")
    }
}

private fun emptyEditableChart(): EditableChart = EditableChart(
    elementId = "chart-empty",
    kind = ChartKind.BAR,
    title = "",
    categories = emptyList(),
    series = emptyList(),
    sourceChart = ChartPayload(kind = ChartKind.BAR),
)

private class ChartEditorState(initial: EditableChart) {
    var chart by mutableStateOf(initial)
        private set
    var error by mutableStateOf<ChartEditFailure?>(null)
        private set
    private val history = ChartEditorHistory(initial)

    val canUndo: Boolean get() = history.canUndo
    val canRedo: Boolean get() = history.canRedo

    fun edit(block: EditableChart.() -> ChartEditResult) {
        when (val result = chart.block()) {
            is ChartEditResult.Success -> {
                error = null
                chart = history.record(result.chart)
            }

            is ChartEditResult.Failure -> error = result.reason
        }
    }

    fun undo() {
        history.undo()?.let {
            error = null
            chart = it
        }
    }

    fun redo() {
        history.redo()?.let {
            error = null
            chart = it
        }
    }

    fun loadSample() {
        val next = sampleEditableChart()
        error = null
        chart = history.reset(next)
    }

    fun clear() {
        error = null
        chart = history.record(emptyEditableChart())
    }
}

@Composable
fun ChartEditorRoute(modifier: Modifier = Modifier) {
    val state = remember { ChartEditorState(sampleEditableChart()) }
    ChartEditorScreen(
        chart = state.chart,
        canUndo = state.canUndo,
        canRedo = state.canRedo,
        error = state.error,
        onKindChange = { kind -> state.edit { withKind(kind) } },
        onTitleChange = { title -> state.edit { withTitle(title) } },
        onCategoryChange = { index, value -> state.edit { withCategory(index, value) } },
        onCategoryAdded = { name -> state.edit { withCategoryAdded(name) } },
        onCategoryRemoved = { index -> state.edit { withCategoryRemoved(index) } },
        onSeriesNameChange = { index, name -> state.edit { withSeriesName(index, name) } },
        onSeriesUnitChange = { index, unit -> state.edit { withSeriesUnit(index, unit) } },
        onSeriesAdded = { name -> state.edit { withSeriesAdded(name) } },
        onSeriesRemoved = { index -> state.edit { withSeriesRemoved(index) } },
        onValueChange = { seriesIndex, valueIndex, value ->
            state.edit { withValue(seriesIndex, valueIndex, value) }
        },
        onUndo = state::undo,
        onRedo = state::redo,
        onLoadSample = state::loadSample,
        onClear = state::clear,
        modifier = modifier,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChartEditorScreen(
    chart: EditableChart,
    canUndo: Boolean,
    canRedo: Boolean,
    error: ChartEditFailure?,
    onKindChange: (ChartKind) -> Unit,
    onTitleChange: (String) -> Unit,
    onCategoryChange: (Int, String) -> Unit,
    onCategoryAdded: (String) -> Unit,
    onCategoryRemoved: (Int) -> Unit,
    onSeriesNameChange: (Int, String) -> Unit,
    onSeriesUnitChange: (Int, String) -> Unit,
    onSeriesAdded: (String) -> Unit,
    onSeriesRemoved: (Int) -> Unit,
    onValueChange: (Int, Int, Double?) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onLoadSample: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val preview = remember(chart) { chartPreview(chart) }
    val editableKinds = listOf(
        ChartKind.BAR,
        ChartKind.LINE,
        ChartKind.PIE,
        ChartKind.SCATTER,
        ChartKind.AREA,
    )
    val unsupportedKind = chart.kind == ChartKind.OTHER || chart.kind == ChartKind.UNKNOWN
    val newCategoryName = stringResource(R.string.chart_editor_new_category, chart.categories.size + 1)
    val newSeriesName = stringResource(R.string.chart_editor_new_series, chart.series.size + 1)
    val hasMissingValues = preview.series.any { it.missingCategoryIndices.isNotEmpty() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = StudioSpacing.content, vertical = StudioSpacing.large)
            .testTag(ChartEditorTestTags.SURFACE),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        Text(
            text = stringResource(R.string.chart_editor_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ChartPreviewSurface(preview = preview)
        if (hasMissingValues) {
            Text(
                text = stringResource(R.string.chart_editor_preview_missing_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        preview.title?.let { title ->
            Text(
                text = stringResource(R.string.chart_editor_title_value, title),
                style = MaterialTheme.typography.titleSmall,
            )
        }
        if (preview.series.isNotEmpty()) {
            val legend = preview.series.joinToString(" · ") { series ->
                if (series.unit != null) "${series.name} (${series.unit})" else series.name
            }
            Text(
                text = stringResource(R.string.chart_editor_series_legend, legend),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (preview.categories.isNotEmpty()) {
            Text(
                text = stringResource(
                    R.string.chart_editor_category_legend,
                    preview.categories.joinToString(" · "),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = stringResource(R.string.chart_editor_kind_heading),
            style = MaterialTheme.typography.labelLarge,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
            editableKinds.forEach { kind ->
                FilterChip(
                    selected = chart.kind == kind,
                    onClick = { onKindChange(kind) },
                    label = { Text(stringResource(kind.labelRes())) },
                    modifier = Modifier.testTag(ChartEditorTestTags.kind(kind)),
                )
            }
        }
        if (unsupportedKind) {
            Text(
                text = stringResource(R.string.chart_editor_kind_unknown_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedTextField(
            value = chart.title,
            onValueChange = onTitleChange,
            label = { Text(stringResource(R.string.chart_editor_title)) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(ChartEditorTestTags.TITLE),
        )
        Text(
            text = stringResource(R.string.chart_editor_categories_heading),
            style = MaterialTheme.typography.labelLarge,
        )
        if (chart.categories.isEmpty()) {
            Text(
                text = stringResource(R.string.chart_editor_no_categories),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        chart.categories.forEachIndexed { index, category ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = category,
                    onValueChange = { onCategoryChange(index, it) },
                    label = {
                        Text(stringResource(R.string.chart_editor_category_label, index + 1))
                    },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag(ChartEditorTestTags.category(index)),
                )
                TextButton(
                    onClick = { onCategoryRemoved(index) },
                    modifier = Modifier.testTag(ChartEditorTestTags.categoryRemove(index)),
                ) {
                    Text(stringResource(R.string.chart_editor_category_remove, index + 1))
                }
            }
        }
        TextButton(
            onClick = { onCategoryAdded(newCategoryName) },
            modifier = Modifier.testTag(ChartEditorTestTags.ADD_CATEGORY),
        ) {
            Text(stringResource(R.string.chart_editor_category_add))
        }
        Text(
            text = stringResource(R.string.chart_editor_series_heading),
            style = MaterialTheme.typography.labelLarge,
        )
        if (chart.series.isEmpty()) {
            Text(
                text = stringResource(R.string.chart_editor_no_series),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        chart.series.forEachIndexed { seriesIndex, series ->
            Text(
                text = stringResource(R.string.chart_editor_series_label, seriesIndex + 1),
                style = MaterialTheme.typography.titleSmall,
            )
            OutlinedTextField(
                value = series.name,
                onValueChange = { onSeriesNameChange(seriesIndex, it) },
                label = { Text(stringResource(R.string.chart_editor_series_name)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ChartEditorTestTags.seriesName(seriesIndex)),
            )
            OutlinedTextField(
                value = series.unit,
                onValueChange = { onSeriesUnitChange(seriesIndex, it) },
                label = { Text(stringResource(R.string.chart_editor_series_unit)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ChartEditorTestTags.seriesUnit(seriesIndex)),
            )
            val rowCount = maxOf(chart.categories.size, series.values.size)
            for (rowIndex in 0 until rowCount) {
                val categoryLabel = chart.categories.getOrNull(rowIndex)?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.chart_editor_row_label, rowIndex + 1)
                ChartNumberField(
                    label = stringResource(R.string.chart_editor_value_label, categoryLabel),
                    value = series.values.getOrNull(rowIndex),
                    onValueChange = { value -> onValueChange(seriesIndex, rowIndex, value) },
                    testTag = ChartEditorTestTags.value(seriesIndex, rowIndex),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            TextButton(
                onClick = { onSeriesRemoved(seriesIndex) },
                modifier = Modifier.testTag(ChartEditorTestTags.seriesRemove(seriesIndex)),
            ) {
                Text(stringResource(R.string.chart_editor_series_remove, seriesIndex + 1))
            }
        }
        TextButton(
            onClick = { onSeriesAdded(newSeriesName) },
            modifier = Modifier.testTag(ChartEditorTestTags.ADD_SERIES),
        ) {
            Text(stringResource(R.string.chart_editor_series_add))
        }
        error?.let { failure ->
            Text(
                text = stringResource(failure.messageRes()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag(ChartEditorTestTags.ERROR),
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
            TextButton(
                onClick = onUndo,
                enabled = canUndo,
                modifier = Modifier.testTag(ChartEditorTestTags.UNDO),
            ) {
                Text(stringResource(R.string.editor_undo))
            }
            TextButton(
                onClick = onRedo,
                enabled = canRedo,
                modifier = Modifier.testTag(ChartEditorTestTags.REDO),
            ) {
                Text(stringResource(R.string.editor_redo))
            }
            TextButton(
                onClick = onLoadSample,
                modifier = Modifier.testTag(ChartEditorTestTags.LOAD_SAMPLE),
            ) {
                Text(stringResource(R.string.chart_editor_load_sample))
            }
            TextButton(
                onClick = onClear,
                enabled = !chart.isEmpty,
                modifier = Modifier.testTag(ChartEditorTestTags.CLEAR),
            ) {
                Text(stringResource(R.string.editor_clear))
            }
        }
    }
}

@Composable
private fun ChartPreviewSurface(preview: ChartPreview) {
    val description = stringResource(R.string.chart_editor_preview_description)
    val outline = MaterialTheme.colorScheme.outline
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = MaterialTheme.shapes.large,
        color = surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 10f)
            .testTag(ChartEditorTestTags.PREVIEW),
    ) {
        if (!preview.drawable) {
            val unsupported = preview.kind == ChartKind.OTHER || preview.kind == ChartKind.UNKNOWN
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(StudioSpacing.large),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(
                        if (unsupported) {
                            R.string.chart_editor_preview_unsupported
                        } else {
                            R.string.chart_editor_preview_empty
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(StudioSpacing.large)
                    .semantics { contentDescription = description },
            ) {
                val palette = chartSeriesPalette.map { option ->
                    Color(option.argb ?: 0xFF1C1B1FFFL)
                }
                val categoryCount = preview.categoryCount.coerceAtLeast(1)
                val baselineY = (1f - (preview.baselineFraction ?: 0f)) * size.height
                when (preview.kind) {
                    ChartKind.BAR -> {
                        drawLine(
                            color = outline,
                            start = Offset(0f, baselineY),
                            end = Offset(size.width, baselineY),
                            strokeWidth = 2f,
                        )
                        val groupWidth = size.width / categoryCount
                        val seriesCount = preview.series.size.coerceAtLeast(1)
                        val slotWidth = groupWidth * 0.72f / seriesCount
                        preview.series.forEach { series ->
                            val color = palette[series.seriesIndex % palette.size]
                            series.values.forEach { value ->
                                val left = value.categoryIndex * groupWidth +
                                    groupWidth * 0.14f +
                                    series.seriesIndex * slotWidth
                                val y = (1f - value.valueFraction) * size.height
                                drawRect(
                                    color = color,
                                    topLeft = Offset(left + 1f, minOf(y, baselineY)),
                                    size = Size(
                                        width = (slotWidth - 2f).coerceAtLeast(1f),
                                        height = abs(y - baselineY),
                                    ),
                                )
                            }
                        }
                    }

                    ChartKind.LINE, ChartKind.AREA, ChartKind.SCATTER -> {
                        drawLine(
                            color = outline,
                            start = Offset(0f, baselineY),
                            end = Offset(size.width, baselineY),
                            strokeWidth = 2f,
                        )
                        preview.series.forEach { series ->
                            val color = palette[series.seriesIndex % palette.size]
                            val runs = runsOfPresentValues(series.values)
                            if (preview.kind == ChartKind.SCATTER) {
                                series.values.forEach { value ->
                                    drawCircle(
                                        color = color,
                                        radius = 5f,
                                        center = Offset(
                                            x = ((value.categoryIndex + 0.5f) / categoryCount) * size.width,
                                            y = (1f - value.valueFraction) * size.height,
                                        ),
                                    )
                                }
                            } else {
                                runs.forEach { run ->
                                    val points = run.map { value ->
                                        Offset(
                                            x = ((value.categoryIndex + 0.5f) / categoryCount) * size.width,
                                            y = (1f - value.valueFraction) * size.height,
                                        )
                                    }
                                    if (preview.kind == ChartKind.AREA && points.isNotEmpty()) {
                                        val area = Path().apply {
                                            moveTo(points.first().x, baselineY)
                                            points.forEach { lineTo(it.x, it.y) }
                                            lineTo(points.last().x, baselineY)
                                            close()
                                        }
                                        drawPath(area, color = color.copy(alpha = 0.35f))
                                    }
                                    if (points.size > 1) {
                                        val line = Path().apply {
                                            moveTo(points.first().x, points.first().y)
                                            points.drop(1).forEach { lineTo(it.x, it.y) }
                                        }
                                        drawPath(
                                            path = line,
                                            color = color,
                                            style = Stroke(width = 4f),
                                        )
                                    }
                                    points.forEach { point ->
                                        drawCircle(color = color, radius = 4f, center = point)
                                    }
                                }
                            }
                        }
                    }

                    ChartKind.PIE -> {
                        val first = preview.series.firstOrNull()
                        val diameter = minOf(size.width, size.height)
                        val topLeft = Offset(
                            x = (size.width - diameter) / 2f,
                            y = (size.height - diameter) / 2f,
                        )
                        var startAngle = -90f
                        first?.values?.forEach { value ->
                            val share = value.pieFraction ?: return@forEach
                            val sweep = share * 360f
                            val color = palette[value.categoryIndex % palette.size]
                            drawArc(
                                color = color,
                                startAngle = startAngle,
                                sweepAngle = sweep,
                                useCenter = true,
                                topLeft = topLeft,
                                size = Size(diameter, diameter),
                            )
                            drawArc(
                                color = outline,
                                startAngle = startAngle,
                                sweepAngle = sweep,
                                useCenter = true,
                                topLeft = topLeft,
                                size = Size(diameter, diameter),
                                style = Stroke(width = 2f),
                            )
                            startAngle += sweep
                        }
                    }

                    ChartKind.OTHER, ChartKind.UNKNOWN -> Unit
                }
            }
        }
    }
}

private fun runsOfPresentValues(values: List<ChartPreviewValue>): List<List<ChartPreviewValue>> {
    val runs = mutableListOf<MutableList<ChartPreviewValue>>()
    values.forEach { value ->
        val current = runs.lastOrNull()
        if (current == null || value.categoryIndex != current.last().categoryIndex + 1) {
            runs += mutableListOf(value)
        } else {
            current += value
        }
    }
    return runs
}

@Composable
private fun ChartNumberField(
    label: String,
    value: Double?,
    onValueChange: (Double?) -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    var text by remember(value) { mutableStateOf(value?.let(::formatChartNumber).orEmpty()) }
    val trimmed = text.trim()
    val invalid = trimmed.isNotEmpty() &&
        (trimmed.toDoubleOrNull()?.isFinite() != true)
    OutlinedTextField(
        value = text,
        onValueChange = { input ->
            text = input
            val next = input.trim()
            if (next.isEmpty()) {
                onValueChange(null)
            } else {
                val number = next.toDoubleOrNull()
                if (number != null && number.isFinite()) onValueChange(number)
            }
        },
        label = { Text(label) },
        isError = invalid,
        supportingText = if (invalid) {
            { Text(stringResource(R.string.chart_editor_invalid_number)) }
        } else {
            null
        },
        singleLine = true,
        modifier = modifier.testTag(testTag),
    )
}

private fun formatChartNumber(value: Double): String =
    if (abs(value) < 1e15 && value % 1.0 == 0.0) {
        value.toLong().toString()
    } else {
        value.toString()
    }
