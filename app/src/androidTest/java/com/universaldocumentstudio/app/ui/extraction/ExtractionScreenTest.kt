package com.universaldocumentstudio.app.ui.extraction

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.domain.extraction.ExtractionFailureReason
import com.universaldocumentstudio.app.domain.extraction.ExtractionJobMessages
import com.universaldocumentstudio.app.domain.extraction.ExtractionStorageLayout
import com.universaldocumentstudio.app.domain.extraction.ExtractionSummary
import com.universaldocumentstudio.app.domain.extraction.ExtractionUnsupportedReason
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExtractionScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val pdfSource = source("source-pdf", SourceFormat.PDF, "report.pdf")
    private val imageSource = source("source-image", SourceFormat.PNG, "scan.png")
    private val textSource = source("source-text", SourceFormat.TEXT, "notes.txt")

    @Test
    fun sourceStepShowsSelectionUnsupportedNoteAndContinueRules() {
        var selectedSource: String? = null
        var continued = 0
        val update = setScreen(
            ExtractionUiState(
                sources = listOf(pdfSource, textSource),
                isLoadingSources = false,
                isLoadingPacks = false,
                selectedSourceId = textSource.id,
            ),
            ExtractionActions(
                onSelectSource = { selectedSource = it },
                onContinueToConfigure = { continued++ },
            ),
        )

        composeRule.onNodeWithTag(ExtractionTestTags.source(pdfSource.id)).assertIsDisplayed()
        composeRule.onNodeWithTag(ExtractionTestTags.source(textSource.id)).assertIsDisplayed()
        composeRule.onNodeWithTag(ExtractionTestTags.source(textSource.id)).assertIsSelected()
        composeRule.onNodeWithTag(ExtractionTestTags.SOURCE_UNSUPPORTED_NOTE).assertIsDisplayed()
        composeRule.onNodeWithTag(ExtractionTestTags.CONTINUE_TO_CONFIGURE).assertIsNotEnabled()

        composeRule.onNodeWithTag(ExtractionTestTags.source(pdfSource.id)).performClick()
        assertEquals(pdfSource.id, selectedSource)

        update(
            ExtractionUiState(
                sources = listOf(pdfSource, textSource),
                isLoadingSources = false,
                isLoadingPacks = false,
                selectedSourceId = pdfSource.id,
            ),
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ExtractionTestTags.source(pdfSource.id)).assertIsSelected()
        composeRule.onAllNodesWithTag(ExtractionTestTags.SOURCE_UNSUPPORTED_NOTE).assertCountEquals(0)
        composeRule.onNodeWithTag(ExtractionTestTags.CONTINUE_TO_CONFIGURE).assertIsEnabled()
        composeRule.onNodeWithTag(ExtractionTestTags.CONTINUE_TO_CONFIGURE).performClick()
        assertEquals(1, continued)
    }

    @Test
    fun sourceStepShowsLoadingErrorEmptyStatesAndRetries() {
        var retried = 0
        val update = setScreen(
            ExtractionUiState(isLoadingSources = true, isLoadingPacks = false),
            ExtractionActions(onRetryLoadSources = { retried++ }),
        )

        composeRule.onNodeWithTag(ExtractionTestTags.SOURCES_LOADING).assertIsDisplayed()

        update(
            ExtractionUiState(
                isLoadingSources = false,
                loadSourcesFailed = true,
                isLoadingPacks = false,
            ),
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ExtractionTestTags.SOURCES_ERROR).assertIsDisplayed()
        scrollTo(ExtractionTestTags.SOURCES_RETRY)
        composeRule.onNodeWithTag(ExtractionTestTags.SOURCES_RETRY).performClick()
        assertEquals(1, retried)

        update(
            ExtractionUiState(
                isLoadingSources = false,
                isLoadingPacks = false,
                sources = emptyList(),
            ),
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ExtractionTestTags.SOURCES_EMPTY).assertIsDisplayed()
    }

    @Test
    fun configuringNativeSourceShowsStartProgressAndActions() {
        var backed = 0
        var started = 0
        val configure = ExtractionUiState(
            step = ExtractionStep.CONFIGURE,
            sources = listOf(pdfSource),
            isLoadingSources = false,
            isLoadingPacks = false,
            selectedSourceId = pdfSource.id,
        )
        val update = setScreen(
            configure,
            ExtractionActions(
                onBackToSource = { backed++ },
                onStartExtraction = { started++ },
            ),
        )

        composeRule.onNodeWithTag(ExtractionTestTags.CONFIGURE_BACK).assertIsDisplayed().performClick()
        assertEquals(1, backed)
        scrollTo(ExtractionTestTags.START)
        composeRule.onNodeWithTag(ExtractionTestTags.START).assertIsEnabled().performClick()
        assertEquals(1, started)

        update(configure.copy(isStarting = true))
        composeRule.waitForIdle()
        scrollTo(ExtractionTestTags.CONFIGURE_BACK)
        composeRule.onNodeWithTag(ExtractionTestTags.CONFIGURE_BACK).assertIsNotEnabled()
        composeRule.onNodeWithTag(ExtractionTestTags.ENQUEUE_PROGRESS).assertIsDisplayed()
        scrollTo(ExtractionTestTags.START)
        composeRule.onNodeWithTag(ExtractionTestTags.START).assertIsNotEnabled()

        update(configure.copy(enqueueFailed = true))
        composeRule.waitForIdle()
        scrollTo(ExtractionTestTags.ENQUEUE_ERROR)
        composeRule.onNodeWithTag(ExtractionTestTags.ENQUEUE_ERROR).assertIsDisplayed()
        composeRule.onNodeWithTag(ExtractionTestTags.START).assertIsEnabled()
    }

    @Test
    fun configuringOcrRequiresPrimaryPackAndTogglesCompanionsWithinLimit() {
        var selectedPrimary: String? = null
        var toggledCompanion: String? = null
        var started = 0
        val packs = listOf(
            installedPack("tesseract-mya"),
            installedPack("tesseract-eng"),
            installedPack("tesseract-jpn"),
            installedPack("tesseract-fra"),
            installedPack("tesseract-deu"),
        )
        val base = ExtractionUiState(
            step = ExtractionStep.CONFIGURE,
            sources = listOf(imageSource),
            isLoadingSources = false,
            installedPacks = packs,
            isLoadingPacks = false,
            selectedSourceId = imageSource.id,
            configurationError = ExtractionConfigError.OCR_PACK_REQUIRED,
        )
        val update = setScreen(
            base,
            ExtractionActions(
                onSelectPrimaryPack = { selectedPrimary = it },
                onToggleCompanionPack = { toggledCompanion = it },
                onStartExtraction = { started++ },
            ),
        )

        composeRule.onNodeWithTag(ExtractionTestTags.CONFIG_ERROR).assertIsDisplayed()
        composeRule.onNodeWithTag(ExtractionTestTags.primaryPack("tesseract-mya")).assertIsDisplayed().performClick()
        assertEquals("tesseract-mya", selectedPrimary)
        scrollTo(ExtractionTestTags.START)
        composeRule.onNodeWithTag(ExtractionTestTags.START).assertIsNotEnabled()

        update(
            base.copy(
                primaryPackId = "tesseract-mya",
                configurationError = null,
            ),
        )
        composeRule.waitForIdle()
        scrollTo(ExtractionTestTags.companionPack("tesseract-eng"))
        composeRule.onNodeWithTag(ExtractionTestTags.companionPack("tesseract-mya")).assertDoesNotExist()
        composeRule.onNodeWithTag(ExtractionTestTags.companionPack("tesseract-eng")).performClick()
        assertEquals("tesseract-eng", toggledCompanion)

        update(
            base.copy(
                primaryPackId = "tesseract-mya",
                companionPackIds = listOf("tesseract-eng", "tesseract-jpn", "tesseract-fra"),
                configurationError = null,
            ),
        )
        composeRule.waitForIdle()
        scrollTo(ExtractionTestTags.companionPack("tesseract-eng"))
        composeRule.onNodeWithTag(ExtractionTestTags.companionPack("tesseract-eng")).assertIsSelected().performClick()
        assertEquals("tesseract-eng", toggledCompanion)
        scrollTo(ExtractionTestTags.companionPack("tesseract-deu"))
        composeRule.onNodeWithTag(ExtractionTestTags.companionPack("tesseract-deu")).assertIsNotEnabled()
        scrollTo(ExtractionTestTags.START)
        composeRule.onNodeWithTag(ExtractionTestTags.START).assertIsEnabled().performClick()
        assertEquals(1, started)

        update(
            base.copy(
                installedPacks = listOf(installedPack("tesseract-eng")),
                primaryPackId = null,
                companionPackIds = emptyList(),
                configurationError = null,
            ),
        )
        composeRule.waitForIdle()
        scrollTo(ExtractionTestTags.primaryPack("tesseract-eng"))
        composeRule.onNodeWithTag(ExtractionTestTags.primaryPack("tesseract-mya")).assertDoesNotExist()
        scrollTo(ExtractionTestTags.START)
        composeRule.onNodeWithTag(ExtractionTestTags.START).assertIsNotEnabled()
    }

    @Test
    fun configuringOcrShowsPackLoadingErrorEmptyStatesAndRetries() {
        var retried = 0
        val base = ExtractionUiState(
            step = ExtractionStep.CONFIGURE,
            sources = listOf(imageSource),
            isLoadingSources = false,
            selectedSourceId = imageSource.id,
            isLoadingPacks = true,
        )
        val update = setScreen(base, ExtractionActions(onRetryLoadPacks = { retried++ }))

        composeRule.onNodeWithTag(ExtractionTestTags.PACKS_LOADING).assertIsDisplayed()

        update(base.copy(isLoadingPacks = false, packsLoadFailed = true))
        composeRule.waitForIdle()
        scrollTo(ExtractionTestTags.PACKS_ERROR)
        composeRule.onNodeWithTag(ExtractionTestTags.PACKS_ERROR).assertIsDisplayed()
        scrollTo(ExtractionTestTags.PACKS_RETRY)
        composeRule.onNodeWithTag(ExtractionTestTags.PACKS_RETRY).performClick()
        assertEquals(1, retried)

        update(base.copy(isLoadingPacks = false, installedPacks = emptyList()))
        composeRule.waitForIdle()
        scrollTo(ExtractionTestTags.OCR_NO_PACKS)
        composeRule.onNodeWithTag(ExtractionTestTags.OCR_NO_PACKS).assertIsDisplayed()
        scrollTo(ExtractionTestTags.START)
        composeRule.onNodeWithTag(ExtractionTestTags.START).assertIsNotEnabled()
    }

    @Test
    fun configuringShowsLatestSummaryOrResultLoadErrorAndRetry() {
        var viewed = 0
        var retried = 0
        val base = ExtractionUiState(
            step = ExtractionStep.CONFIGURE,
            sources = listOf(pdfSource),
            isLoadingSources = false,
            isLoadingPacks = false,
            selectedSourceId = pdfSource.id,
            latestSummary = summary("doc-saved", pdfSource.id),
        )
        val update = setScreen(
            base,
            ExtractionActions(
                onViewLatestResult = { viewed++ },
                onRetryLoadResult = { retried++ },
            ),
        )

        composeRule.onNodeWithTag(ExtractionTestTags.LATEST_RESULT_CARD).assertIsDisplayed()
        scrollTo(ExtractionTestTags.VIEW_LATEST)
        composeRule.onNodeWithTag(ExtractionTestTags.VIEW_LATEST).performClick()
        assertEquals(1, viewed)

        update(base.copy(latestSummary = null, resultLoadFailed = true))
        composeRule.waitForIdle()
        scrollTo(ExtractionTestTags.LATEST_RESULT_RETRY)
        composeRule.onNodeWithTag(ExtractionTestTags.RESULT_ERROR).assertIsDisplayed()
        composeRule.onNodeWithTag(ExtractionTestTags.LATEST_RESULT_RETRY).performClick()
        assertEquals(1, retried)
    }

    @Test
    fun statusShowsQueuedAndRunningProgressAndHandlesCancelStates() {
        var cancelled = 0
        val base = ExtractionUiState(
            step = ExtractionStep.STATUS,
            sources = listOf(pdfSource),
            isLoadingSources = false,
            isLoadingPacks = false,
            selectedSourceId = pdfSource.id,
            activeJobId = JobId("job-1"),
            jobState = JobState.Queued,
        )
        val update = setScreen(base, ExtractionActions(onCancelExtraction = { cancelled++ }))

        composeRule.onNodeWithTag(ExtractionTestTags.STATUS_QUEUED).assertIsDisplayed()
        composeRule.onNodeWithTag(ExtractionTestTags.STATUS_PROGRESS).assertIsDisplayed()
        scrollTo(ExtractionTestTags.CANCEL)
        composeRule.onNodeWithTag(ExtractionTestTags.CANCEL).assertIsEnabled().performClick()
        assertEquals(1, cancelled)

        val running = base.copy(
            jobState = JobState.Running(JobProgress(stage = "extracting")),
            isCancelling = true,
            cancelFailed = true,
        )
        update(running)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ExtractionTestTags.STATUS_RUNNING)
            .assertIsDisplayed()
            .assertTextEquals(context.getString(R.string.extraction_status_stage_extracting))
        scrollTo(ExtractionTestTags.CANCEL)
        composeRule.onNodeWithTag(ExtractionTestTags.CANCEL).assertIsNotEnabled()
        composeRule.onNodeWithTag(ExtractionTestTags.CANCEL_ERROR).assertIsDisplayed()

        update(running.copy(isCancelling = false, cancelFailed = false))
        composeRule.waitForIdle()
        scrollTo(ExtractionTestTags.CANCEL)
        composeRule.onNodeWithTag(ExtractionTestTags.CANCEL).assertIsEnabled()
        composeRule.onAllNodesWithTag(ExtractionTestTags.CANCEL_ERROR).assertCountEquals(0)
    }

    @Test
    fun failedStatusAllowsRetryOnlyForRetryableFailures() {
        var retried = 0
        var configured = 0
        var another = 0
        val base = ExtractionUiState(
            step = ExtractionStep.STATUS,
            sources = listOf(pdfSource),
            isLoadingSources = false,
            isLoadingPacks = false,
            selectedSourceId = pdfSource.id,
            activeJobId = JobId("job-1"),
            jobState = JobState.Failed(
                JobFailureReason.Permanent,
                ExtractionJobMessages.failure(ExtractionFailureReason.IO_ERROR),
            ),
        )
        val update = setScreen(
            base,
            ExtractionActions(
                onRetryExtraction = { retried++ },
                onReturnToConfigure = { configured++ },
                onChooseAnotherSource = { another++ },
            ),
        )

        composeRule.onNodeWithTag(ExtractionTestTags.STATUS_FAILED).assertIsDisplayed()
        scrollTo(ExtractionTestTags.RETRY)
        composeRule.onNodeWithTag(ExtractionTestTags.RETRY).performClick()
        assertEquals(1, retried)
        scrollTo(ExtractionTestTags.STATUS_BACK_TO_CONFIGURE)
        composeRule.onNodeWithTag(ExtractionTestTags.STATUS_BACK_TO_CONFIGURE).performClick()
        scrollTo(ExtractionTestTags.CHOOSE_ANOTHER)
        composeRule.onNodeWithTag(ExtractionTestTags.CHOOSE_ANOTHER).performClick()
        assertEquals(1, configured)
        assertEquals(1, another)

        update(
            base.copy(
                jobState = JobState.Failed(
                    JobFailureReason.Permanent,
                    ExtractionJobMessages.failure(ExtractionFailureReason.PASSWORD_REQUIRED),
                ),
            ),
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ExtractionTestTags.STATUS_FAILED).assertIsDisplayed()
        composeRule.onAllNodesWithTag(ExtractionTestTags.RETRY).assertCountEquals(0)

        update(
            base.copy(
                jobState = JobState.Failed(
                    JobFailureReason.Permanent,
                    ExtractionJobMessages.unsupported(ExtractionUnsupportedReason.OCR_PACK_NOT_INSTALLED),
                ),
            ),
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ExtractionTestTags.STATUS_FAILED).assertIsDisplayed()
        composeRule.onAllNodesWithTag(ExtractionTestTags.RETRY).assertCountEquals(0)
    }

    @Test
    fun succeededStatusShowsLoadingResultErrorRetryAndSummary() {
        var retried = 0
        var another = 0
        var reviewed: String? = null
        val saved = summary("doc-1", pdfSource.id)
        val base = ExtractionUiState(
            step = ExtractionStep.STATUS,
            sources = listOf(pdfSource),
            isLoadingSources = false,
            isLoadingPacks = false,
            selectedSourceId = pdfSource.id,
            activeJobId = JobId("job-1"),
            jobState = JobState.Succeeded,
            isLoadingResult = true,
        )
        val update = setScreen(
            base,
            ExtractionActions(
                onRetryLoadResult = { retried++ },
                onChooseAnotherSource = { another++ },
                onReviewResult = { reviewed = it },
            ),
        )

        composeRule.onNodeWithTag(ExtractionTestTags.RESULT_LOADING).assertIsDisplayed()
        composeRule.onAllNodesWithTag(ExtractionTestTags.CHOOSE_ANOTHER).assertCountEquals(0)

        update(base.copy(isLoadingResult = false, resultLoadFailed = true))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ExtractionTestTags.RESULT_ERROR).assertIsDisplayed()
        scrollTo(ExtractionTestTags.RESULT_RETRY)
        composeRule.onNodeWithTag(ExtractionTestTags.RESULT_RETRY).performClick()
        assertEquals(1, retried)
        scrollTo(ExtractionTestTags.CHOOSE_ANOTHER)
        composeRule.onNodeWithTag(ExtractionTestTags.CHOOSE_ANOTHER).performClick()
        assertEquals(1, another)

        update(base.copy(isLoadingResult = false, latestSummary = saved))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ExtractionTestTags.RESULT_SUMMARY).assertIsDisplayed()
        composeRule.onAllNodesWithTag(ExtractionTestTags.RESULT_ERROR).assertCountEquals(0)
        scrollTo(ExtractionTestTags.REVIEW_RESULT)
        composeRule.onNodeWithTag(ExtractionTestTags.REVIEW_RESULT).assertIsDisplayed().performClick()
        assertEquals("doc-1", reviewed)
        scrollTo(ExtractionTestTags.CHOOSE_ANOTHER)
        composeRule.onNodeWithTag(ExtractionTestTags.CHOOSE_ANOTHER).performClick()
        assertEquals(2, another)
    }

    @Test
    fun cancelledSavedAndUnavailableStatusesKeepExpectedActions() {
        var retried = 0
        var configured = 0
        var another = 0
        val saved = summary("doc-1", pdfSource.id)
        val base = ExtractionUiState(
            step = ExtractionStep.STATUS,
            sources = listOf(pdfSource),
            isLoadingSources = false,
            isLoadingPacks = false,
            selectedSourceId = pdfSource.id,
            latestSummary = saved,
        )
        val update = setScreen(
            base,
            ExtractionActions(
                onRetryExtraction = { retried++ },
                onReturnToConfigure = { configured++ },
                onChooseAnotherSource = { another++ },
            ),
        )

        composeRule.onNodeWithTag(ExtractionTestTags.RESULT_SUMMARY).assertIsDisplayed()
        scrollTo(ExtractionTestTags.STATUS_BACK_TO_CONFIGURE)
        composeRule.onNodeWithTag(ExtractionTestTags.STATUS_BACK_TO_CONFIGURE).performClick()
        scrollTo(ExtractionTestTags.CHOOSE_ANOTHER)
        composeRule.onNodeWithTag(ExtractionTestTags.CHOOSE_ANOTHER).performClick()
        assertEquals(1, configured)
        assertEquals(1, another)

        update(base.copy(jobState = JobState.Cancelled, activeJobId = JobId("job-1")))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ExtractionTestTags.STATUS_CANCELLED).assertIsDisplayed()
        scrollTo(ExtractionTestTags.RETRY)
        composeRule.onNodeWithTag(ExtractionTestTags.RETRY).performClick()
        assertEquals(1, retried)

        update(base.copy(jobStatusUnavailable = true, latestSummary = null))
        composeRule.waitForIdle()
        scrollTo(ExtractionTestTags.STATUS_UNAVAILABLE)
        composeRule.onNodeWithTag(ExtractionTestTags.STATUS_UNAVAILABLE).assertIsDisplayed()
        scrollTo(ExtractionTestTags.STATUS_BACK_TO_CONFIGURE)
        composeRule.onNodeWithTag(ExtractionTestTags.STATUS_BACK_TO_CONFIGURE).performClick()
        assertEquals(2, configured)
        scrollTo(ExtractionTestTags.CHOOSE_ANOTHER)
        composeRule.onNodeWithTag(ExtractionTestTags.CHOOSE_ANOTHER).performClick()
        assertEquals(2, another)
    }

    @Test
    fun resultSummaryCardShowsCountsNoticesAndHidesZeroPageCount() {
        setScreen(
            ExtractionUiState(
                step = ExtractionStep.STATUS,
                sources = listOf(pdfSource),
                isLoadingSources = false,
                isLoadingPacks = false,
                selectedSourceId = pdfSource.id,
                latestSummary = ExtractionSummary(
                    documentId = "doc-1",
                    sourceId = pdfSource.id,
                    displayName = "report.pdf",
                    sourceFormat = "PDF",
                    pageCount = 0,
                    elementCount = 4,
                    extractionMethod = "UNLISTED_METHOD",
                    outputRelativePath = ExtractionStorageLayout.documentRelativePath("doc-1"),
                    noticeCount = 2,
                    unsupportedFeatureCount = 3,
                    completedAtEpochMillis = 100L,
                ),
                jobState = null,
            ),
        )

        composeRule.onNodeWithTag(ExtractionTestTags.RESULT_SUMMARY).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.extraction_result_heading_saved)).assertExists()
        composeRule.onNodeWithText("report.pdf").assertExists()
        composeRule.onNodeWithText(
            context.getString(
                R.string.extraction_result_method,
                context.getString(R.string.extraction_method_unknown),
            ),
        ).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.extraction_result_elements, 4)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.extraction_result_notices, 2)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.extraction_result_unsupported, 3)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.extraction_result_note)).assertExists()
        composeRule.onAllNodesWithText(context.getString(R.string.extraction_result_pages, 0)).assertCountEquals(0)
    }

    private fun scrollTo(tag: String) {
        composeRule.onNodeWithTag(ExtractionTestTags.SURFACE).performScrollToNode(hasTestTag(tag))
    }

    private fun setScreen(
        initial: ExtractionUiState,
        actions: ExtractionActions = ExtractionActions(),
    ): (ExtractionUiState) -> Unit {
        var state by mutableStateOf(initial)
        composeRule.setContent {
            UniversalDocumentStudioTheme(
                themeMode = ThemeMode.LIGHT,
                dynamicColor = false,
            ) {
                ExtractionScreen(state = state, actions = actions)
            }
        }
        return { updated -> state = updated }
    }

    private companion object {
        fun source(id: String, format: SourceFormat, name: String) = SourceRegistration(
            id = id,
            displayName = name,
            mimeType = "application/octet-stream",
            format = format,
            sizeBytes = 100L,
            sha256 = "0".repeat(64),
            importedAtEpochMillis = 10L,
            storageRelativePath = "sources/$id",
        )

        fun installedPack(packId: String) = InstalledOcrLanguagePack(
            manifest = OcrLanguagePackManifest(
                packId = OcrPackId(packId),
                language = OcrLanguage(languageTag = "my", script = "Mymr"),
                engine = OcrEngineId("tesseract"),
                versionCode = 1L,
                versionLabel = "v1",
                byteSize = 10L,
                checksum = OcrPackChecksum.of("a".repeat(64)),
                source = OcrPackSource(origin = "test", licenseName = "MIT"),
                minAppVersionCode = 0L,
            ),
            fileName = "$packId.traineddata",
            installedAtEpochMillis = 20L,
        )

        fun summary(documentId: String, sourceId: String) = ExtractionSummary(
            documentId = documentId,
            sourceId = sourceId,
            displayName = "report.pdf",
            sourceFormat = "PDF",
            pageCount = 2,
            elementCount = 3,
            extractionMethod = "NATIVE_TEXT",
            outputRelativePath = ExtractionStorageLayout.documentRelativePath(documentId),
            noticeCount = 1,
            unsupportedFeatureCount = 0,
            completedAtEpochMillis = 100L,
        )
    }
}
