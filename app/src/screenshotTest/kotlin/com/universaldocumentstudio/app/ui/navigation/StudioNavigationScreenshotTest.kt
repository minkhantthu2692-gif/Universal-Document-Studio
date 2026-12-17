package com.universaldocumentstudio.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.ui.dashboard.DashboardScreen
import com.universaldocumentstudio.app.ui.editor.ImageEditorScreen
import com.universaldocumentstudio.app.ui.editor.RichTextEditorScreen
import com.universaldocumentstudio.app.ui.editor.SAMPLE_IMAGE_ASSETS
import com.universaldocumentstudio.app.ui.editor.TableEditorScreen
import com.universaldocumentstudio.app.ui.editor.sampleEditableImage
import com.universaldocumentstudio.app.ui.editor.sampleEditableTable
import com.universaldocumentstudio.app.domain.editor.RichTextDocument
import com.universaldocumentstudio.app.ui.intake.FileIntakeScreen
import com.universaldocumentstudio.app.ui.intake.FileIntakeUiState
import com.universaldocumentstudio.app.ui.projects.ProjectsActions
import com.universaldocumentstudio.app.ui.projects.ProjectsUiState
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

@PreviewTest
@Preview(name = "home compact", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun NavigationHomeCompactPreview() {
    ShellPreview(StudioNavigationState(StudioDestination.HOME))
}

@PreviewTest
@Preview(name = "documents compact", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun NavigationDocumentsCompactPreview() {
    ShellPreview(StudioNavigationState(StudioDestination.DOCUMENTS))
}

@PreviewTest
@Preview(name = "editor compact", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun NavigationEditorCompactPreview() {
    ShellPreview(StudioNavigationState(StudioDestination.EDITOR))
}

@PreviewTest
@Preview(name = "table compact", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun NavigationTableCompactPreview() {
    ShellPreview(StudioNavigationState(StudioDestination.TABLE))
}

@PreviewTest
@Preview(name = "image compact", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun NavigationImageCompactPreview() {
    ShellPreview(StudioNavigationState(StudioDestination.IMAGE))
}

@PreviewTest
@Preview(name = "home wide", showBackground = true, widthDp = 840, heightDp = 800)
@Composable
fun NavigationHomeWidePreview() {
    ShellPreview(StudioNavigationState(StudioDestination.HOME))
}

@Composable
private fun ShellPreview(state: StudioNavigationState) {
    UniversalDocumentStudioTheme(
        themeMode = ThemeMode.LIGHT,
        dynamicColor = false,
    ) {
        StudioNavigationShell(
            state = state,
            onSelectDestination = {},
        ) { destination ->
            when (destination) {
                StudioDestination.HOME -> DashboardScreen(
                    onImportDocument = {},
                    projectsState = ProjectsUiState(isLoading = false),
                    projectsActions = ProjectsActions(),
                )
                StudioDestination.DOCUMENTS -> FileIntakeScreen(
                    state = FileIntakeUiState(),
                    onChooseFile = {},
                    onRefresh = {},
                )
                StudioDestination.EDITOR -> RichTextEditorScreen(
                    value = androidx.compose.ui.text.input.TextFieldValue("Myanmar and English"),
                    document = RichTextDocument.of("Myanmar and English"),
                    canUndo = false,
                    canRedo = false,
                    onValueChange = {},
                    onToggle = {},
                    onUndo = {},
                    onRedo = {},
                    onLoadSample = {},
                    onClear = {},
                )
                StudioDestination.TABLE -> TableEditorScreen(
                    table = sampleEditableTable(),
                    selectedRow = 0,
                    selectedColumn = 0,
                    canUndo = false,
                    canRedo = false,
                    error = null,
                    onSelect = { _, _ -> },
                    onCellTextChange = { _, _, _ -> },
                    onToggleHeader = {},
                    onSetSpan = { _, _ -> },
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
                StudioDestination.IMAGE -> ImageEditorScreen(
                    image = sampleEditableImage(),
                    assets = SAMPLE_IMAGE_ASSETS,
                    canUndo = false,
                    canRedo = false,
                    error = null,
                    onAltTextChange = {},
                    onTitleChange = {},
                    onCaptionChange = {},
                    onFitChange = {},
                    onRotationChange = {},
                    onRotateLeft = {},
                    onRotateRight = {},
                    onResetRotation = {},
                    onSelectAsset = {},
                    onUndo = {},
                    onRedo = {},
                    onLoadImageSample = {},
                    onLoadFigureSample = {},
                )
            }
        }
    }
}
