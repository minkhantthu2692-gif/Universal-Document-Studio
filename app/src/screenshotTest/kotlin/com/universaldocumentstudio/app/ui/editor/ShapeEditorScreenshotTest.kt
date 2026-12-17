package com.universaldocumentstudio.app.ui.editor

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.domain.editor.EditableDiagram
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

@PreviewTest
@Preview(name = "shape editor shape selected", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun ShapeEditorShapeSelectedPreview() {
    val diagram = sampleEditableDiagram()
    Frame(diagram = diagram, selectedElementId = "shape-start")
}

@PreviewTest
@Preview(name = "shape editor group selected", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun ShapeEditorGroupSelectedPreview() {
    val diagram = sampleEditableDiagram()
    Frame(diagram = diagram, selectedElementId = "group-flow")
}

@PreviewTest
@Preview(name = "shape editor cleared", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun ShapeEditorClearedPreview() {
    Frame(diagram = EditableDiagram(), selectedElementId = null)
}

@Composable
private fun Frame(
    diagram: EditableDiagram,
    selectedElementId: String?,
) {
    UniversalDocumentStudioTheme(
        themeMode = ThemeMode.LIGHT,
        dynamicColor = false,
    ) {
        ShapeEditorScreen(
            diagram = diagram,
            selectedElementId = selectedElementId,
            canUndo = !diagram.isEmpty,
            canRedo = false,
            error = null,
            onSelectElement = {},
            onShapeKindChange = { _, _ -> },
            onShapeBoundsChange = { _, _, _, _, _ -> },
            onShapeFillChange = { _, _ -> },
            onShapeStrokeChange = { _, _ -> },
            onShapeStrokeWidthChange = { _, _ -> },
            onShapeRotationChange = { _, _ -> },
            onShapePathDataChange = { _, _ -> },
            onShapeZIndexChange = { _, _ -> },
            onConnectorKindChange = { _, _ -> },
            onConnectorStrokeColorChange = { _, _ -> },
            onConnectorStrokeWidthChange = { _, _ -> },
            onGroupExpandedChange = { _, _ -> },
            onUndo = {},
            onRedo = {},
            onLoadSample = {},
            onClear = {},
        )
    }
}
