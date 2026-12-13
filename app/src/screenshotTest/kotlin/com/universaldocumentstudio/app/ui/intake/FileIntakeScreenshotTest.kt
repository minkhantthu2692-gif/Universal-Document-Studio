package com.universaldocumentstudio.app.ui.intake

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.domain.intake.IntakeRejection
import com.universaldocumentstudio.app.domain.intake.SourceFormat
import com.universaldocumentstudio.app.domain.intake.SourceRegistration
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

private val sampleSource = SourceRegistration(
    id = "sample",
    displayName = "Quarterly report.pdf",
    mimeType = "application/pdf",
    declaredMimeType = "application/pdf",
    declaredMimeMatched = true,
    format = SourceFormat.PDF,
    sizeBytes = 1_234_567,
    sha256 = "6b86b273ff34fce19d6b804eff5a3f5747ada4eaa22f1d49c01e52ddb7875b4b",
    importedAtEpochMillis = 1_700_000_000_000,
    storageRelativePath = "sample/original.pdf",
)

@PreviewTest
@Preview(name = "empty", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun IntakeEmptyPreview() {
    Frame(FileIntakeUiState())
}

@PreviewTest
@Preview(name = "registered", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun IntakeRegisteredPreview() {
    Frame(
        FileIntakeUiState(
            registrations = listOf(sampleSource),
            outcome = IntakeOutcome.Registered(sampleSource),
        ),
    )
}

@PreviewTest
@Preview(name = "library", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun IntakeLibraryPreview() {
    Frame(
        FileIntakeUiState(
            registrations = listOf(sampleSource),
        ),
    )
}

@PreviewTest
@Preview(name = "rejected", showBackground = true, widthDp = 412, heightDp = 760)
@Composable
fun IntakeRejectedPreview() {
    Frame(
        FileIntakeUiState(
            outcome = IntakeOutcome.Rejected(IntakeRejection.SIGNATURE_MISMATCH),
        ),
    )
}

@Composable
private fun Frame(state: FileIntakeUiState) {
    UniversalDocumentStudioTheme(
        themeMode = ThemeMode.LIGHT,
        dynamicColor = false,
    ) {
        FileIntakeScreen(
            state = state,
            onChooseFile = {},
            onRefresh = {},
        )
    }
}
