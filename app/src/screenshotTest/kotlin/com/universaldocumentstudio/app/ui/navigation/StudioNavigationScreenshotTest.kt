package com.universaldocumentstudio.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.domain.editor.RichTextDocument
import com.universaldocumentstudio.app.ui.dashboard.DashboardActions
import com.universaldocumentstudio.app.ui.dashboard.DashboardScreen
import com.universaldocumentstudio.app.ui.dashboard.DashboardUiState
import com.universaldocumentstudio.app.ui.editor.ImageEditorScreen
import com.universaldocumentstudio.app.ui.editor.RichTextEditorScreen
import com.universaldocumentstudio.app.ui.editor.SAMPLE_IMAGE_ASSETS
import com.universaldocumentstudio.app.ui.editor.TableEditorScreen
import com.universaldocumentstudio.app.ui.editor.sampleEditableImage
import com.universaldocumentstudio.app.ui.editor.sampleEditableTable
import com.universaldocumentstudio.app.ui.intake.FileIntakeScreen
import com.universaldocumentstudio.app.ui.intake.FileIntakeUiState
import com.universaldocumentstudio.app.ui.projects.ProjectsActions
import com.universaldocumentstudio.app.ui.projects.ProjectsScreen
import com.universaldocumentstudio.app.ui.projects.ProjectsUiState
import com.universaldocumentstudio.app.ui.settings.AppearancePreferencesActions
import com.universaldocumentstudio.app.ui.settings.AppearancePreferencesScreen
import com.universaldocumentstudio.app.ui.settings.AppearancePreferencesUiState
import com.universaldocumentstudio.app.ui.settings.AppearanceSelection
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

@PreviewTest
@Preview(name = "home compact", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun NavigationHomeCompactPreview() {
    ShellPreview(StudioNavigationState(current = StudioDestination.HOME))
}

@PreviewTest
@Preview(name = "documents compact", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun NavigationDocumentsCompactPreview() {
    ShellPreview(StudioNavigationState(current = StudioDestination.DOCUMENTS))
}

@PreviewTest
@Preview(name = "projects compact", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun NavigationProjectsCompactPreview() {
    ShellPreview(StudioNavigationState(current = StudioDestination.PROJECTS))
}

@PreviewTest
@Preview(name = "settings compact", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun NavigationSettingsCompactPreview() {
    ShellPreview(StudioNavigationState(current = StudioDestination.SETTINGS))
}

@PreviewTest
@Preview(name = "sample text compact", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun NavigationSampleTextCompactPreview() {
    ShellPreview(
        StudioNavigationState(
            current = StudioDestination.DOCUMENTS,
            documentsRoute = DocumentsRoute.SampleEditor(SampleEditorKind.TEXT),
        ),
    )
}

@PreviewTest
@Preview(name = "home wide", showBackground = true, widthDp = 840, heightDp = 800)
@Composable
fun NavigationHomeWidePreview() {
    ShellPreview(StudioNavigationState(current = StudioDestination.HOME))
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
        ) { destinationState ->
            when (destinationState.current) {
                StudioDestination.HOME -> DashboardScreen(
                    state = DashboardUiState(
                        isLoadingDocuments = false,
                        isLoadingProjects = false,
                    ),
                    actions = DashboardActions(),
                )

                StudioDestination.DOCUMENTS -> when (val route = destinationState.documentsRoute) {
                    DocumentsRoute.Library -> FileIntakeScreen(
                        state = FileIntakeUiState(),
                        onChooseFile = {},
                        onRefresh = {},
                    )

                    is DocumentsRoute.SampleEditor -> when (route.kind) {
                        SampleEditorKind.TEXT -> RichTextEditorScreen(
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

                        SampleEditorKind.TABLE -> TableEditorScreen(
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

                        SampleEditorKind.IMAGE -> ImageEditorScreen(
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

                StudioDestination.PROJECTS -> ProjectsScreen(
                    state = ProjectsUiState(isLoading = false),
                    actions = ProjectsActions(),
                )

                StudioDestination.SETTINGS -> AppearancePreferencesScreen(
                    state = AppearancePreferencesUiState(
                        isLoading = false,
                        committed = AppearanceSelection.Default,
                        draft = AppearanceSelection.Default,
                    ),
                    actions = AppearancePreferencesActions(
                        onIconSelect = {},
                        onShapeSelect = {},
                        onMotionSelect = {},
                        onReset = {},
                        onCancel = {},
                        onApply = {},
                        onRetryIconSwitch = {},
                        onRetryLoad = {},
                    ),
                )
            }
        }
    }
}
