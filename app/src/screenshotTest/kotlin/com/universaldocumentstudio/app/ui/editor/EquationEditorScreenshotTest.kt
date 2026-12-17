package com.universaldocumentstudio.app.ui.editor

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.domain.editor.EditableEquation
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

@PreviewTest
@Preview(name = "equation editor compact", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun EquationEditorCompactPreview() {
    Frame(
        equation = sampleEditableEquation(),
        canUndo = false,
        canRedo = false,
    )
}

@PreviewTest
@Preview(name = "equation editor cleared", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun EquationEditorClearedPreview() {
    val sample = sampleEditableEquation()
    Frame(
        equation = sample
            .withLatex("")
            .withMathMl("")
            .withPlainText(""),
        canUndo = true,
        canRedo = false,
    )
}

@Composable
private fun Frame(
    equation: EditableEquation,
    canUndo: Boolean,
    canRedo: Boolean,
) {
    UniversalDocumentStudioTheme(
        themeMode = ThemeMode.LIGHT,
        dynamicColor = false,
    ) {
        EquationEditorScreen(
            equation = equation,
            canUndo = canUndo,
            canRedo = canRedo,
            onLatexChange = {},
            onMathMlChange = {},
            onPlainTextChange = {},
            onUndo = {},
            onRedo = {},
            onLoadSample = {},
            onClear = {},
        )
    }
}
