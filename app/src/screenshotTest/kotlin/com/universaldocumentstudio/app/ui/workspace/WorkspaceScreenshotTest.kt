package com.universaldocumentstudio.app.ui.workspace

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

@PreviewTest
@Preview(name = "workspace no selection", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun WorkspaceNoSelectionPreview() {
    WorkspacePreview(DocumentWorkspaceState())
}

@PreviewTest
@Preview(name = "workspace text selected", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun WorkspaceTextSelectedPreview() {
    WorkspacePreview(DocumentWorkspaceState(WorkspaceSelection.Text(0, 5)))
}

@PreviewTest
@Preview(name = "workspace equation selected", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun WorkspaceEquationSelectedPreview() {
    WorkspacePreview(DocumentWorkspaceState(WorkspaceSelection.Equation))
}

@Composable
private fun WorkspacePreview(state: DocumentWorkspaceState) {
    UniversalDocumentStudioTheme(
        themeMode = ThemeMode.LIGHT,
        dynamicColor = false,
    ) {
        Surface(modifier = Modifier.fillMaxSize()) {
            DocumentWorkspaceScreen(state = state)
        }
    }
}
