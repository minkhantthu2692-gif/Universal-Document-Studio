package com.universaldocumentstudio.app.ui.editor

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.domain.editor.TableEditFailure
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

@PreviewTest
@Preview(name = "table editor compact", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun TableEditorCompactPreview() {
    Frame(error = null, canUndo = false)
}

@PreviewTest
@Preview(name = "table editor span error", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun TableEditorSpanErrorPreview() {
    Frame(error = TableEditFailure.SPAN_WOULD_BE_CUT, canUndo = true)
}

@Composable
private fun Frame(error: TableEditFailure?, canUndo: Boolean) {
    UniversalDocumentStudioTheme(
        themeMode = ThemeMode.LIGHT,
        dynamicColor = false,
    ) {
        TableEditorScreen(
            table = sampleEditableTable(),
            selectedRow = 0,
            selectedColumn = 0,
            canUndo = canUndo,
            canRedo = false,
            error = error,
            onSelect = { _, _ -> },
            onCellTextChange = { _, _, _ -> },
            onToggleHeader = {},
            onSetSpan = { _, _ -> null },
            onSplit = {},
            onInsertRowAbove = {},
            onInsertRowBelow = {},
            onDeleteRow = {},
            onInsertColumnLeft = {},
            onInsertColumnRight = {},
            onDeleteColumn = {},
            onUndo = {},
            onRedo = {},
            onLoadSample = {},
        )
    }
}
