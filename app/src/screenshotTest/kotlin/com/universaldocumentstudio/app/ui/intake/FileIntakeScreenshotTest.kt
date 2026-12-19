package com.universaldocumentstudio.app.ui.intake

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.domain.intake.IntakeRejection
import com.universaldocumentstudio.app.domain.intake.SourceFormat
import com.universaldocumentstudio.app.domain.intake.SourceRegistration
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

private val samplePdf = document(
    id = "sample-pdf",
    name = "Quarterly report.pdf",
    format = SourceFormat.PDF,
    sizeBytes = 1_234_567,
    importedAt = 1_700_000_000_000,
)

private val sampleDocx = document(
    id = "sample-docx",
    name = "Meeting notes.docx",
    format = SourceFormat.DOCX,
    sizeBytes = 48_000,
    importedAt = 1_700_100_000_000,
)

private val samplePng = document(
    id = "sample-png",
    name = "Scanned receipt.png",
    format = SourceFormat.PNG,
    sizeBytes = 2_400_000,
    importedAt = 1_700_200_000_000,
)

private val sampleText = document(
    id = "sample-text",
    name = "Plain notes.txt",
    format = SourceFormat.TEXT,
    sizeBytes = 1_200,
    importedAt = 1_700_050_000_000,
)

private val sampleLibrary = listOf(samplePdf, sampleDocx, samplePng, sampleText)

@PreviewTest
@Preview(name = "empty", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun IntakeEmptyPreview() {
    Frame(FileIntakeUiState())
}

@PreviewTest
@Preview(name = "loading", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun IntakeLoadingPreview() {
    Frame(FileIntakeUiState(isRefreshing = true))
}

@PreviewTest
@Preview(name = "registered", showBackground = true, widthDp = 412, heightDp = 1000)
@Composable
fun IntakeRegisteredPreview() {
    Frame(
        FileIntakeUiState(
            registrations = listOf(samplePdf),
            outcome = IntakeOutcome.Registered(samplePdf),
        ),
    )
}

@PreviewTest
@Preview(name = "library", showBackground = true, widthDp = 412, heightDp = 1100)
@Composable
fun IntakeLibraryPreview() {
    Frame(
        FileIntakeUiState(
            registrations = sampleLibrary,
        ),
    )
}

@PreviewTest
@Preview(name = "search", showBackground = true, widthDp = 412, heightDp = 1100)
@Composable
fun IntakeSearchPreview() {
    Frame(
        FileIntakeUiState(
            registrations = sampleLibrary,
            query = "report",
        ),
    )
}

@PreviewTest
@Preview(name = "image filter", showBackground = true, widthDp = 412, heightDp = 1100)
@Composable
fun IntakeFormatFilterPreview() {
    Frame(
        FileIntakeUiState(
            registrations = sampleLibrary,
            formatFilter = DocumentFormatFilter.IMAGE,
            sort = DocumentSort.SIZE,
        ),
    )
}

@PreviewTest
@Preview(name = "no matches", showBackground = true, widthDp = 412, heightDp = 1000)
@Composable
fun IntakeFilteredEmptyPreview() {
    Frame(
        FileIntakeUiState(
            registrations = sampleLibrary,
            query = "invoice",
            formatFilter = DocumentFormatFilter.PDF,
        ),
    )
}

@PreviewTest
@Preview(name = "load error", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun IntakeLoadErrorPreview() {
    Frame(
        FileIntakeUiState(
            registrations = sampleLibrary,
            showLoadError = true,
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

@PreviewTest
@Preview(name = "document details", showBackground = true, widthDp = 412, heightDp = 620)
@Composable
fun IntakeDetailsPreview() {
    UniversalDocumentStudioTheme(
        themeMode = ThemeMode.LIGHT,
        dynamicColor = false,
    ) {
        Surface {
            SourceDetailsContent(source = samplePdf)
        }
    }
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
            onQueryChange = {},
            onSortChange = {},
            onFormatFilterChange = {},
            onClearFilters = {},
        )
    }
}

private fun document(
    id: String,
    name: String,
    format: SourceFormat,
    sizeBytes: Long,
    importedAt: Long,
): SourceRegistration = SourceRegistration(
    id = id,
    displayName = name,
    mimeType = format.canonicalMimeType,
    declaredMimeType = format.canonicalMimeType,
    declaredMimeMatched = true,
    format = format,
    sizeBytes = sizeBytes,
    sha256 = "6b86b273ff34fce19d6b804eff5a3f5747ada4eaa22f1d49c01e52ddb7875b4b",
    importedAtEpochMillis = importedAt,
    storageRelativePath = "$id/original.${format.extension}",
)
