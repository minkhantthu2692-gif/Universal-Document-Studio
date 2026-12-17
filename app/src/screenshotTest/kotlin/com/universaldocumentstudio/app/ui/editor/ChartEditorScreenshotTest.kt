package com.universaldocumentstudio.app.ui.editor

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.domain.editor.ChartEditResult
import com.universaldocumentstudio.app.domain.editor.EditableChart
import com.universaldocumentstudio.app.domain.ir.ChartKind
import com.universaldocumentstudio.app.domain.ir.ChartPayload
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

@PreviewTest
@Preview(name = "chart editor bar sample", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun ChartEditorBarSamplePreview() {
    Frame(chart = sampleEditableChart())
}

@PreviewTest
@Preview(name = "chart editor pie sample", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun ChartEditorPieSamplePreview() {
    val bar = sampleEditableChart()
    val pie = when (val result = bar.withKind(ChartKind.PIE)) {
        is ChartEditResult.Success -> result.chart
        is ChartEditResult.Failure -> bar
    }
    Frame(chart = pie)
}

@PreviewTest
@Preview(name = "chart editor cleared", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun ChartEditorClearedPreview() {
    Frame(
        chart = EditableChart(
            elementId = "chart-empty",
            kind = ChartKind.BAR,
            title = "",
            categories = emptyList(),
            series = emptyList(),
            sourceChart = ChartPayload(kind = ChartKind.BAR),
        ),
    )
}

@Composable
private fun Frame(chart: EditableChart) {
    UniversalDocumentStudioTheme(
        themeMode = ThemeMode.LIGHT,
        dynamicColor = false,
    ) {
        ChartEditorScreen(
            chart = chart,
            canUndo = !chart.isEmpty,
            canRedo = false,
            error = null,
            onKindChange = {},
            onTitleChange = {},
            onCategoryChange = { _, _ -> },
            onCategoryAdded = {},
            onCategoryRemoved = {},
            onSeriesNameChange = { _, _ -> },
            onSeriesUnitChange = { _, _ -> },
            onSeriesAdded = {},
            onSeriesRemoved = {},
            onValueChange = { _, _, _ -> },
            onUndo = {},
            onRedo = {},
            onLoadSample = {},
            onClear = {},
        )
    }
}
