package com.universaldocumentstudio.app.ui.dashboard

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.domain.intake.SourceFormat
import com.universaldocumentstudio.app.domain.intake.SourceRegistration
import com.universaldocumentstudio.app.domain.project.Project
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

private val previewDocuments = listOf(
    SourceRegistration(
        id = "doc-1",
        displayName = "Quarterly report.pdf",
        mimeType = "application/pdf",
        declaredMimeType = "application/pdf",
        declaredMimeMatched = true,
        format = SourceFormat.PDF,
        sizeBytes = 1_234_567,
        sha256 = "6b86b273ff34fce19d6b804eff5a3f5747ada4eaa22f1d49c01e52ddb7875b4b",
        importedAtEpochMillis = 1_700_100_000_000,
        storageRelativePath = "doc-1/original.pdf",
    ),
    SourceRegistration(
        id = "doc-2",
        displayName = "မြန်မာ စာတမ်း.docx",
        mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        declaredMimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        declaredMimeMatched = true,
        format = SourceFormat.DOCX,
        sizeBytes = 98_304,
        sha256 = "3c9909afec25354d551dae21590bb26e38d53f2173b8d3dc3eee4c047e7ab1c1",
        importedAtEpochMillis = 1_700_050_000_000,
        storageRelativePath = "doc-2/original.docx",
    ),
)

private val previewProjects = listOf(
    Project(
        id = "project-1",
        name = "Quarterly report",
        createdAtEpochMillis = 1_700_000_000_000,
        updatedAtEpochMillis = 1_700_100_000_000,
    ),
    Project(
        id = "project-2",
        name = "မြန်မာ စာတမ်း",
        createdAtEpochMillis = 1_700_050_000_000,
        updatedAtEpochMillis = 1_700_050_000_000,
    ),
)

@PreviewTest
@Preview(name = "home content", showBackground = true, widthDp = 412, heightDp = 1100)
@Composable
fun DashboardContentPreview() {
    DashboardFrame(
        DashboardUiState(
            recentDocuments = previewDocuments,
            isLoadingDocuments = false,
            recentProjects = previewProjects,
            isLoadingProjects = false,
        ),
    )
}

@PreviewTest
@Preview(name = "home empty", showBackground = true, widthDp = 412, heightDp = 800)
@Composable
fun DashboardEmptyPreview() {
    DashboardFrame(
        DashboardUiState(
            isLoadingDocuments = false,
            isLoadingProjects = false,
        ),
    )
}

@PreviewTest
@Preview(name = "home error", showBackground = true, widthDp = 412, heightDp = 800)
@Composable
fun DashboardErrorPreview() {
    DashboardFrame(
        DashboardUiState(
            isLoadingDocuments = false,
            documentsLoadFailed = true,
            isLoadingProjects = false,
            projectsLoadFailed = true,
        ),
    )
}

@PreviewTest
@Preview(name = "home loading", showBackground = true, widthDp = 412, heightDp = 800)
@Composable
fun DashboardLoadingPreview() {
    DashboardFrame(DashboardUiState())
}

@Composable
private fun DashboardFrame(state: DashboardUiState) {
    UniversalDocumentStudioTheme(
        themeMode = ThemeMode.LIGHT,
        dynamicColor = false,
    ) {
        DashboardScreen(
            state = state,
            actions = DashboardActions(),
        )
    }
}
