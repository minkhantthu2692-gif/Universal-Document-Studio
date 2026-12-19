package com.universaldocumentstudio.app.ui.extraction

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.domain.extraction.ExtractionFailureReason
import com.universaldocumentstudio.app.domain.extraction.ExtractionJobMessages
import com.universaldocumentstudio.app.domain.extraction.ExtractionStorageLayout
import com.universaldocumentstudio.app.domain.extraction.ExtractionSummary
import com.universaldocumentstudio.app.domain.intake.SourceFormat
import com.universaldocumentstudio.app.domain.intake.SourceRegistration
import com.universaldocumentstudio.app.domain.job.JobFailureReason
import com.universaldocumentstudio.app.domain.job.JobId
import com.universaldocumentstudio.app.domain.job.JobProgress
import com.universaldocumentstudio.app.domain.job.JobState
import com.universaldocumentstudio.app.domain.ocr.InstalledOcrLanguagePack
import com.universaldocumentstudio.app.domain.ocr.OcrEngineId
import com.universaldocumentstudio.app.domain.ocr.OcrLanguage
import com.universaldocumentstudio.app.domain.ocr.OcrLanguagePackManifest
import com.universaldocumentstudio.app.domain.ocr.OcrPackChecksum
import com.universaldocumentstudio.app.domain.ocr.OcrPackId
import com.universaldocumentstudio.app.domain.ocr.OcrPackSource
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

private val pdfSource = source("source-pdf", SourceFormat.PDF, "Quarterly report.pdf")
private val imageSource = source("source-image", SourceFormat.PNG, "Scanned receipt.png")
private val textSource = source("source-text", SourceFormat.TEXT, "Plain notes.txt")
private val docxSource = source("source-docx", SourceFormat.DOCX, "Meeting notes.docx")

private val installedPacks = listOf(
    installedPack("tesseract-mya", "my", "Mymr", "mya-v2"),
    installedPack("tesseract-eng", "en", "Latn", "eng-v2"),
    installedPack("tesseract-jpn", "ja", "Jpan", "jpn-v1"),
)

private val savedSummary = ExtractionSummary(
    documentId = "doc-extraction-preview",
    sourceId = pdfSource.id,
    displayName = pdfSource.displayName,
    sourceFormat = "PDF",
    pageCount = 4,
    elementCount = 27,
    extractionMethod = "NATIVE_TEXT",
    outputRelativePath = ExtractionStorageLayout.documentRelativePath("doc-extraction-preview"),
    noticeCount = 1,
    unsupportedFeatureCount = 0,
    completedAtEpochMillis = 1_700_000_000_000L,
)

@PreviewTest
@Preview(name = "extraction source", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun ExtractionSourcePreview() {
    Frame(
        ExtractionUiState(
            sources = listOf(pdfSource, docxSource, imageSource, textSource),
            isLoadingSources = false,
            isLoadingPacks = false,
            installedPacks = installedPacks,
            selectedSourceId = docxSource.id,
        ),
    )
}

@PreviewTest
@Preview(name = "extraction configure native", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun ExtractionConfigureNativePreview() {
    Frame(
        ExtractionUiState(
            step = ExtractionStep.CONFIGURE,
            sources = listOf(pdfSource, docxSource, imageSource, textSource),
            isLoadingSources = false,
            isLoadingPacks = false,
            installedPacks = installedPacks,
            selectedSourceId = pdfSource.id,
            latestSummary = savedSummary,
        ),
    )
}

@PreviewTest
@Preview(name = "extraction configure OCR", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun ExtractionConfigureOcrPreview() {
    Frame(
        ExtractionUiState(
            step = ExtractionStep.CONFIGURE,
            sources = listOf(pdfSource, docxSource, imageSource, textSource),
            isLoadingSources = false,
            isLoadingPacks = false,
            installedPacks = installedPacks,
            selectedSourceId = imageSource.id,
            primaryPackId = "tesseract-mya",
            companionPackIds = listOf("tesseract-eng"),
        ),
    )
}

@PreviewTest
@Preview(name = "extraction status running", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun ExtractionStatusRunningPreview() {
    Frame(
        ExtractionUiState(
            step = ExtractionStep.STATUS,
            sources = listOf(pdfSource, imageSource),
            isLoadingSources = false,
            isLoadingPacks = false,
            selectedSourceId = imageSource.id,
            activeJobId = JobId("job-preview"),
            jobState = JobState.Running(JobProgress(stage = "normalizing")),
        ),
    )
}

@PreviewTest
@Preview(name = "extraction status succeeded", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun ExtractionStatusSucceededPreview() {
    Frame(
        ExtractionUiState(
            step = ExtractionStep.STATUS,
            sources = listOf(pdfSource, imageSource),
            isLoadingSources = false,
            isLoadingPacks = false,
            selectedSourceId = pdfSource.id,
            activeJobId = JobId("job-preview"),
            jobState = JobState.Succeeded,
            latestSummary = savedSummary,
        ),
    )
}

@PreviewTest
@Preview(name = "extraction status failed", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun ExtractionStatusFailedPreview() {
    Frame(
        ExtractionUiState(
            step = ExtractionStep.STATUS,
            sources = listOf(pdfSource),
            isLoadingSources = false,
            isLoadingPacks = false,
            selectedSourceId = pdfSource.id,
            activeJobId = JobId("job-preview"),
            jobState = JobState.Failed(
                JobFailureReason.Permanent,
                ExtractionJobMessages.failure(ExtractionFailureReason.IO_ERROR),
            ),
        ),
    )
}

@PreviewTest
@Preview(name = "extraction latest result loading error", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun ExtractionLatestResultErrorPreview() {
    Frame(
        ExtractionUiState(
            step = ExtractionStep.CONFIGURE,
            sources = listOf(pdfSource),
            isLoadingSources = false,
            isLoadingPacks = false,
            selectedSourceId = pdfSource.id,
            resultLoadFailed = true,
        ),
    )
}

@Composable
private fun Frame(state: ExtractionUiState) {
    UniversalDocumentStudioTheme(
        themeMode = ThemeMode.LIGHT,
        dynamicColor = false,
    ) {
        ExtractionScreen(state = state, actions = ExtractionActions())
    }
}

private fun source(id: String, format: SourceFormat, name: String) = SourceRegistration(
    id = id,
    displayName = name,
    mimeType = "application/octet-stream",
    format = format,
    sizeBytes = 1_234_567L,
    sha256 = "0".repeat(64),
    importedAtEpochMillis = 10L,
    storageRelativePath = "sources/$id",
)

private fun installedPack(packId: String, languageTag: String, script: String, label: String) =
    InstalledOcrLanguagePack(
        manifest = OcrLanguagePackManifest(
            packId = OcrPackId(packId),
            language = OcrLanguage(languageTag = languageTag, script = script),
            engine = OcrEngineId("tesseract"),
            versionCode = 2L,
            versionLabel = label,
            byteSize = 10L,
            checksum = OcrPackChecksum.of("a".repeat(64)),
            source = OcrPackSource(origin = "test", licenseName = "MIT"),
            minAppVersionCode = 0L,
        ),
        fileName = "$packId.traineddata",
        installedAtEpochMillis = 20L,
    )
