package com.universaldocumentstudio.app.ui.projects

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.domain.project.Project
import com.universaldocumentstudio.app.ui.dashboard.DashboardScreen
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

private val sampleProjects = listOf(
    Project(
        id = "sample-1",
        name = "Quarterly report",
        createdAtEpochMillis = 1_700_000_000_000,
        updatedAtEpochMillis = 1_700_100_000_000,
    ),
    Project(
        id = "sample-2",
        name = "မြန်မာ စာတမ်း",
        createdAtEpochMillis = 1_700_050_000_000,
        updatedAtEpochMillis = 1_700_050_000_000,
    ),
)

@PreviewTest
@Preview(name = "projects empty", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun ProjectsEmptyPreview() {
    Frame(ProjectsUiState(isLoading = false))
}

@PreviewTest
@Preview(name = "projects list", showBackground = true, widthDp = 412, heightDp = 1215)
@Composable
fun ProjectsListPreview() {
    Frame(ProjectsUiState(isLoading = false, projects = sampleProjects))
}

@Composable
private fun Frame(state: ProjectsUiState) {
    UniversalDocumentStudioTheme(
        themeMode = ThemeMode.LIGHT,
        dynamicColor = false,
    ) {
        DashboardScreen(
            onImportDocument = {},
            projectsState = state,
            projectsActions = ProjectsActions(),
        )
    }
}
