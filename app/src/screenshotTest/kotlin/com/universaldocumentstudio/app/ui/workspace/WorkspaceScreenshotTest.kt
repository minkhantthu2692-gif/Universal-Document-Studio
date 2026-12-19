package com.universaldocumentstudio.app.ui.workspace

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.ui.theme.ShapeProfile
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

@PreviewTest
@Preview(name = "workspace no selection", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun WorkspaceNoSelectionPreview() {
    WorkspacePreview(state = rememberWorkspaceState())
}

@PreviewTest
@Preview(name = "workspace text selected", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun WorkspaceTextSelectedPreview() {
    val state = remember { DocumentWorkspaceState(WorkspaceSelection.Text(0, 5)) }
    WorkspacePreview(state = state)
}

@PreviewTest
@Preview(name = "workspace table panel", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun WorkspaceTablePanelPreview() {
    WorkspacePreview(
        state = rememberWorkspaceState(type = WorkspaceContentType.TABLE),
        initialPanelExpanded = true,
    )
}

@PreviewTest
@Preview(name = "workspace image panel", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun WorkspaceImagePanelPreview() {
    WorkspacePreview(
        state = rememberWorkspaceState(type = WorkspaceContentType.IMAGE),
        initialPanelExpanded = true,
    )
}

@PreviewTest
@Preview(name = "workspace equation selected", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun WorkspaceEquationSelectedPreview() {
    WorkspacePreview(state = rememberWorkspaceState(selection = WorkspaceSelection.Equation))
}

@PreviewTest
@Preview(
    name = "workspace image panel dark",
    showBackground = true,
    widthDp = 412,
    heightDp = 915,
    uiMode = 0x20,
)
@Composable
fun WorkspaceImagePanelDarkPreview() {
    WorkspacePreview(
        state = rememberWorkspaceState(type = WorkspaceContentType.IMAGE),
        themeMode = ThemeMode.DARK,
        initialPanelExpanded = true,
    )
}

@PreviewTest
@Preview(name = "workspace table expressive", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun WorkspaceTableExpressivePreview() {
    WorkspacePreview(
        state = rememberWorkspaceState(type = WorkspaceContentType.TABLE),
        shapeProfile = ShapeProfile.EXPRESSIVE,
        initialPanelExpanded = true,
    )
}

@PreviewTest
@Preview(
    name = "workspace image large text",
    showBackground = true,
    widthDp = 412,
    heightDp = 1100,
    fontScale = 1.3f,
)
@Composable
fun WorkspaceImageLargeTextPreview() {
    WorkspacePreview(
        state = rememberWorkspaceState(type = WorkspaceContentType.IMAGE),
        initialPanelExpanded = true,
    )
}

@Composable
private fun rememberWorkspaceState(
    type: WorkspaceContentType? = null,
    selection: WorkspaceSelection = WorkspaceSelection.None,
): DocumentWorkspaceState = remember {
    DocumentWorkspaceState(selection).also { state ->
        if (type != null) state.selectBlock(type)
    }
}

@Composable
private fun WorkspacePreview(
    state: DocumentWorkspaceState,
    themeMode: ThemeMode = ThemeMode.LIGHT,
    shapeProfile: ShapeProfile = ShapeProfile.BALANCED,
    initialPanelExpanded: Boolean = false,
) {
    UniversalDocumentStudioTheme(
        themeMode = themeMode,
        dynamicColor = false,
        shapeProfile = shapeProfile,
    ) {
        Surface(modifier = Modifier.fillMaxSize()) {
            DocumentWorkspaceContent(
                state = state,
                initialPanelExpanded = initialPanelExpanded,
            )
        }
    }
}
