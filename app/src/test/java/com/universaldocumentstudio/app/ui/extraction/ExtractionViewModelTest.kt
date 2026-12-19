package com.universaldocumentstudio.app.ui.extraction

import com.universaldocumentstudio.app.domain.extraction.ExtractionConfiguration
import com.universaldocumentstudio.app.domain.extraction.ExtractionFailureReason
import com.universaldocumentstudio.app.domain.extraction.ExtractionJobMessages
import com.universaldocumentstudio.app.domain.extraction.ExtractionJobType
import com.universaldocumentstudio.app.domain.extraction.ExtractionResultStore
import com.universaldocumentstudio.app.domain.extraction.ExtractionStorageLayout
import com.universaldocumentstudio.app.domain.extraction.ExtractionSummary
import com.universaldocumentstudio.app.domain.intake.SourceFormat
import com.universaldocumentstudio.app.domain.intake.SourceRegistration
import com.universaldocumentstudio.app.domain.intake.SourceStore
import com.universaldocumentstudio.app.domain.job.JobFailureReason
import com.universaldocumentstudio.app.domain.job.JobId
import com.universaldocumentstudio.app.domain.job.JobProgress
import com.universaldocumentstudio.app.domain.job.JobRepository
import com.universaldocumentstudio.app.domain.job.JobSnapshot
import com.universaldocumentstudio.app.domain.job.JobSpec
import com.universaldocumentstudio.app.domain.job.JobState
import com.universaldocumentstudio.app.domain.ocr.InstalledOcrLanguagePack
import com.universaldocumentstudio.app.domain.ocr.OcrEngineId
import com.universaldocumentstudio.app.domain.ocr.OcrLanguage
import com.universaldocumentstudio.app.domain.ocr.OcrLanguagePackManifest
import com.universaldocumentstudio.app.domain.ocr.OcrLanguagePackRepository
import com.universaldocumentstudio.app.domain.ocr.OcrPackChecksum
import com.universaldocumentstudio.app.domain.ocr.OcrPackId
import com.universaldocumentstudio.app.domain.ocr.OcrPackInstallProgress
import com.universaldocumentstudio.app.domain.ocr.OcrPackInstallRequest
import com.universaldocumentstudio.app.domain.ocr.OcrPackInstallResult
import com.universaldocumentstudio.app.domain.ocr.OcrPackRemoveRequest
import com.universaldocumentstudio.app.domain.ocr.OcrPackRemoveResult
import com.universaldocumentstudio.app.domain.ocr.OcrPackSource
import com.universaldocumentstudio.app.domain.ocr.OcrPackUpdateStatus
import com.universaldocumentstudio.app.domain.ocr.OcrPackVerification
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ExtractionViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var sources: FakeSources
    private lateinit var packs: FakePacks
    private lateinit var jobs: FakeJobs
    private lateinit var results: FakeResults

    private val pdfSource = source("source-pdf", SourceFormat.PDF, "report.pdf")
    private val docxSource = source("source-docx", SourceFormat.DOCX, "notes.docx")
    private val imageSource = source("source-image", SourceFormat.PNG, "scan.png")
    private val textSource = source("source-text", SourceFormat.TEXT, "notes.txt")

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        sources = FakeSources(listOf(pdfSource, docxSource, imageSource, textSource))
        packs = FakePacks(
            listOf(
                installedPack("tesseract-mya"),
                installedPack("tesseract-eng"),
                installedPack("tesseract-jpn"),
                installedPack("tesseract-fra"),
                installedPack("tesseract-deu"),
            ),
        )
        jobs = FakeJobs()
        results = FakeResults()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = ExtractionViewModel(sources, packs, jobs, results)

    @Test
    fun `loads sources and packs and enforces selection and capability rules`() {
        val viewModel = viewModel()
        val initial = viewModel.state.value
        assertFalse(initial.isLoadingSources)
        assertFalse(initial.loadSourcesFailed)
        assertFalse(initial.isLoadingPacks)
        assertFalse(initial.packsLoadFailed)
        assertEquals(4, initial.sources.size)
        assertEquals(5, initial.installedPacks.size)
        assertEquals(ExtractionStep.SOURCE, initial.step)
        assertNull(initial.selectedSourceId)
        assertFalse(initial.canContinueToConfigure)
        assertFalse(initial.canStartExtraction)

        viewModel.selectSource("missing")
        assertNull(viewModel.state.value.selectedSourceId)
        assertFalse(viewModel.state.value.canContinueToConfigure)

        viewModel.selectSource(pdfSource.id)
        val native = viewModel.state.value
        assertEquals(pdfSource, native.selectedSource)
        assertEquals(com.universaldocumentstudio.app.domain.extraction.ExtractionCapability.NATIVE_TEXT, native.selectedCapabilities?.capability)
        assertTrue(native.canContinueToConfigure)
        assertTrue(native.canStartExtraction)

        viewModel.continueToConfigure()
        assertEquals(ExtractionStep.CONFIGURE, viewModel.state.value.step)
        viewModel.backToSource()
        assertEquals(ExtractionStep.SOURCE, viewModel.state.value.step)

        viewModel.selectSource(textSource.id)
        val unsupported = viewModel.state.value
        assertEquals(textSource, unsupported.selectedSource)
        assertFalse(unsupported.selectedCapabilities!!.isSupported)
        assertFalse(unsupported.canContinueToConfigure)
        assertFalse(unsupported.canStartExtraction)
        viewModel.continueToConfigure()
        assertEquals(ExtractionStep.SOURCE, viewModel.state.value.step)

        viewModel.selectSource(imageSource.id)
        val ocr = viewModel.state.value
        assertEquals(imageSource, ocr.selectedSource)
        assertTrue(ocr.selectedCapabilities!!.requiresOcrPack)
        assertTrue(ocr.canContinueToConfigure)
        assertFalse(ocr.canStartExtraction)
        assertNull(ocr.primaryPackId)
        viewModel.continueToConfigure()
        assertEquals(ExtractionStep.CONFIGURE, viewModel.state.value.step)
    }

    @Test
    fun `selecting a source loads its latest saved summary and can view or edit configuration`() {
        val saved = summary("doc-1", pdfSource.id)
        results.latest[pdfSource.id] = saved
        val viewModel = viewModel()

        viewModel.selectSource(pdfSource.id)

        val selected = viewModel.state.value
        assertEquals(saved, selected.latestSummary)
        assertFalse(selected.isLoadingResult)
        assertFalse(selected.resultLoadFailed)

        viewModel.continueToConfigure()
        viewModel.viewLatestResult()
        val viewing = viewModel.state.value
        assertEquals(ExtractionStep.STATUS, viewing.step)
        assertEquals(saved, viewing.latestSummary)
        assertNull(viewing.activeJobId)

        viewModel.returnToConfiguration()
        val configure = viewModel.state.value
        assertEquals(ExtractionStep.CONFIGURE, configure.step)
        assertEquals(saved, configure.latestSummary)
    }

    @Test
    fun `native extraction enqueues a bounded job blocks edits while active and loads the finished result`() {
        val viewModel = viewModel()
        viewModel.selectSource(pdfSource.id)
        viewModel.continueToConfigure()

        viewModel.startExtraction()

        val running = viewModel.state.value
        assertEquals(1, jobs.enqueued.size)
        val spec = jobs.enqueued.single()
        assertEquals(ExtractionJobType.DOCUMENT, spec.type)
        assertEquals(mapOf("sourceId" to pdfSource.id), spec.input)
        assertEquals(ExtractionViewModel.EXTRACTION_MAX_ATTEMPTS, spec.maxAttempts)
        assertEquals(2, spec.maxAttempts)
        assertEquals(ExtractionStep.STATUS, running.step)
        assertEquals(JobId("job-1"), running.activeJobId)
        assertEquals(JobState.Queued, running.jobState)
        assertFalse(running.isStarting)
        assertTrue(running.isJobActive)
        assertFalse(running.isJobTerminal)

        viewModel.selectSource(imageSource.id)
        viewModel.backToSource()
        viewModel.continueToConfigure()
        viewModel.returnToConfiguration()
        viewModel.chooseAnotherSource()
        viewModel.selectPrimaryPack("tesseract-mya")
        viewModel.toggleCompanionPack("tesseract-eng")
        viewModel.startExtraction()
        val blocked = viewModel.state.value
        assertEquals(pdfSource.id, blocked.selectedSourceId)
        assertEquals(ExtractionStep.STATUS, blocked.step)
        assertEquals(1, jobs.enqueued.size)
        assertNull(blocked.primaryPackId)
        assertTrue(blocked.companionPackIds.isEmpty())

        jobs.states.value = JobState.Running(JobProgress(stage = "extracting"))
        assertEquals(JobState.Running(JobProgress(stage = "extracting")), viewModel.state.value.jobState)
        assertTrue(viewModel.state.value.isJobActive)

        val saved = summary("doc-finished", pdfSource.id)
        results.latest[pdfSource.id] = saved
        jobs.states.value = JobState.Succeeded

        val finished = viewModel.state.value
        assertEquals(JobState.Succeeded, finished.jobState)
        assertTrue(finished.isJobTerminal)
        assertFalse(finished.isJobActive)
        assertEquals(saved, finished.latestSummary)
        assertFalse(finished.isLoadingResult)
        assertFalse(finished.resultLoadFailed)
        assertTrue(finished.canStartExtraction)

        viewModel.viewLatestResult()
        val viewing = viewModel.state.value
        assertEquals(ExtractionStep.STATUS, viewing.step)
        assertNull(viewing.activeJobId)
        assertNull(viewing.jobState)
        assertEquals(saved, viewing.latestSummary)

        viewModel.returnToConfiguration()
        val configure = viewModel.state.value
        assertEquals(ExtractionStep.CONFIGURE, configure.step)
        assertNull(configure.activeJobId)
        assertNull(configure.jobState)
    }

    @Test
    fun `OCR configuration requires a primary pack limits companions and excludes the primary`() {
        val viewModel = viewModel()
        viewModel.selectSource(imageSource.id)
        viewModel.continueToConfigure()

        viewModel.startExtraction()
        assertEquals(ExtractionConfigError.OCR_PACK_REQUIRED, viewModel.state.value.configurationError)
        assertTrue(jobs.enqueued.isEmpty())
        assertEquals(ExtractionStep.CONFIGURE, viewModel.state.value.step)

        viewModel.selectPrimaryPack("tesseract-unknown")
        assertNull(viewModel.state.value.primaryPackId)

        viewModel.selectPrimaryPack("tesseract-mya")
        assertNull(viewModel.state.value.configurationError)
        assertTrue(viewModel.state.value.canStartExtraction)

        viewModel.toggleCompanionPack("tesseract-mya")
        assertTrue(viewModel.state.value.companionPackIds.isEmpty())

        viewModel.toggleCompanionPack("tesseract-unknown")
        assertTrue(viewModel.state.value.companionPackIds.isEmpty())

        viewModel.toggleCompanionPack("tesseract-eng")
        viewModel.toggleCompanionPack("tesseract-jpn")
        viewModel.toggleCompanionPack("tesseract-fra")
        assertTrue(viewModel.state.value.companionLimitReached)
        viewModel.toggleCompanionPack("tesseract-deu")
        assertEquals(listOf("tesseract-eng", "tesseract-jpn", "tesseract-fra"), viewModel.state.value.companionPackIds)

        viewModel.toggleCompanionPack("tesseract-jpn")
        assertFalse(viewModel.state.value.companionLimitReached)
        viewModel.toggleCompanionPack("tesseract-deu")
        assertEquals(listOf("tesseract-eng", "tesseract-fra", "tesseract-deu"), viewModel.state.value.companionPackIds)

        viewModel.selectPrimaryPack("tesseract-eng")
        val reconfigured = viewModel.state.value
        assertEquals("tesseract-eng", reconfigured.primaryPackId)
        assertEquals(listOf("tesseract-fra", "tesseract-deu"), reconfigured.companionPackIds)
        assertTrue(reconfigured.canStartExtraction)

        viewModel.startExtraction()

        val spec = jobs.enqueued.single()
        assertEquals(
            mapOf(
                "sourceId" to imageSource.id,
                "primaryOcrPackId" to "tesseract-eng",
                "companionOcrPackIds" to "tesseract-fra,tesseract-deu",
            ),
            spec.input,
        )
        assertEquals(ExtractionStep.STATUS, viewModel.state.value.step)
        assertEquals(JobId("job-1"), viewModel.state.value.activeJobId)
    }

    @Test
    fun `removing the primary or companion packs clears selections and blocks OCR start`() {
        val viewModel = viewModel()
        viewModel.selectSource(imageSource.id)
        viewModel.continueToConfigure()
        viewModel.selectPrimaryPack("tesseract-mya")
        viewModel.toggleCompanionPack("tesseract-eng")
        viewModel.toggleCompanionPack("tesseract-jpn")
        assertTrue(viewModel.state.value.canStartExtraction)

        packs.state.value = listOf(installedPack("tesseract-mya"))
        val withoutCompanions = viewModel.state.value
        assertEquals("tesseract-mya", withoutCompanions.primaryPackId)
        assertTrue(withoutCompanions.companionPackIds.isEmpty())
        assertTrue(withoutCompanions.canStartExtraction)

        viewModel.startExtraction()
        assertEquals(mapOf("sourceId" to imageSource.id, "primaryOcrPackId" to "tesseract-mya"), jobs.enqueued.single().input)

        val second = viewModel()
        second.selectSource(imageSource.id)
        second.continueToConfigure()
        second.selectPrimaryPack("tesseract-mya")
        second.toggleCompanionPack("tesseract-eng")
        packs.state.value = emptyList()

        val cleared = second.state.value
        assertNull(cleared.primaryPackId)
        assertTrue(cleared.companionPackIds.isEmpty())
        assertFalse(cleared.canStartExtraction)
        second.startExtraction()
        assertEquals(ExtractionConfigError.OCR_PACK_REQUIRED, second.state.value.configurationError)
        assertEquals(1, jobs.enqueued.size)
    }

    @Test
    fun `enqueue failure returns to configure with an error and a retry starts a job`() {
        jobs.enqueueError = IOException("scheduler unavailable")
        val viewModel = viewModel()
        viewModel.selectSource(pdfSource.id)
        viewModel.continueToConfigure()

        viewModel.startExtraction()

        val failed = viewModel.state.value
        assertEquals(ExtractionStep.CONFIGURE, failed.step)
        assertFalse(failed.isStarting)
        assertTrue(failed.enqueueFailed)
        assertNull(failed.activeJobId)
        assertNull(failed.jobState)
        assertTrue(jobs.enqueued.isEmpty())

        jobs.enqueueError = null
        viewModel.startExtraction()

        val retried = viewModel.state.value
        assertEquals(ExtractionStep.STATUS, retried.step)
        assertFalse(retried.enqueueFailed)
        assertEquals(JobId("job-1"), retried.activeJobId)
        assertEquals(1, jobs.enqueued.size)
    }

    @Test
    fun `failed job exposes terminal state and retry enqueues a new observation`() {
        val viewModel = viewModel()
        viewModel.selectSource(pdfSource.id)
        viewModel.continueToConfigure()
        viewModel.startExtraction()

        val message = ExtractionJobMessages.failure(ExtractionFailureReason.OUTPUT_TOO_LARGE)
        jobs.states.value = JobState.Failed(JobFailureReason.Permanent, message)

        val failed = viewModel.state.value
        assertEquals(JobState.Failed(JobFailureReason.Permanent, message), failed.jobState)
        assertTrue(failed.isJobTerminal)
        assertFalse(failed.isJobActive)
        assertNull(failed.latestSummary)
        assertTrue(failed.canStartExtraction)

        viewModel.retryExtraction()

        val retrying = viewModel.state.value
        assertEquals(2, jobs.enqueued.size)
        assertEquals(JobId("job-2"), retrying.activeJobId)
        assertEquals(JobState.Queued, retrying.jobState)
        assertTrue(retrying.isJobActive)
        assertFalse(retrying.isJobTerminal)

        jobs.states.value = JobState.Cancelled
        assertTrue(viewModel.state.value.isJobTerminal)
        assertEquals(JobState.Cancelled, viewModel.state.value.jobState)
    }

    @Test
    fun `cancellation reports failures and waits for the cancelled job state`() {
        val viewModel = viewModel()
        viewModel.selectSource(pdfSource.id)
        viewModel.continueToConfigure()
        viewModel.startExtraction()
        jobs.states.value = JobState.Running(JobProgress(stage = "extracting"))

        jobs.cancelError = IOException("cancel failed")
        viewModel.cancelExtraction()

        val failedCancel = viewModel.state.value
        assertTrue(failedCancel.cancelFailed)
        assertFalse(failedCancel.isCancelling)
        assertTrue(failedCancel.isJobActive)
        assertFalse(failedCancel.canStartExtraction)
        assertTrue(jobs.cancelled.isEmpty())

        jobs.cancelError = null
        viewModel.cancelExtraction()

        val cancelling = viewModel.state.value
        assertTrue(cancelling.isCancelling)
        assertFalse(cancelling.cancelFailed)
        assertEquals(listOf(JobId("job-1")), jobs.cancelled)

        jobs.states.value = JobState.Cancelled

        val cancelled = viewModel.state.value
        assertEquals(JobState.Cancelled, cancelled.jobState)
        assertFalse(cancelled.isCancelling)
        assertTrue(cancelled.isJobTerminal)
        assertFalse(cancelled.isJobActive)

        viewModel.cancelExtraction()
        assertEquals(listOf(JobId("job-1")), jobs.cancelled)
    }

    @Test
    fun `missing or unobservable job status surfaces status unavailable and permits a fresh attempt`() {
        val viewModel = viewModel()
        viewModel.selectSource(pdfSource.id)
        viewModel.continueToConfigure()
        viewModel.startExtraction()

        jobs.states.value = null

        val unavailable = viewModel.state.value
        assertTrue(unavailable.jobStatusUnavailable)
        assertNull(unavailable.activeJobId)
        assertNull(unavailable.jobState)
        assertFalse(unavailable.isJobActive)
        assertTrue(unavailable.canStartExtraction)

        viewModel.retryExtraction()
        assertEquals(JobId("job-2"), viewModel.state.value.activeJobId)
        assertFalse(viewModel.state.value.jobStatusUnavailable)

        jobs.observeError = IOException("status stream failed")
        val second = viewModel()
        second.selectSource(pdfSource.id)
        second.continueToConfigure()
        second.startExtraction()

        val broken = second.state.value
        assertTrue(broken.jobStatusUnavailable)
        assertNull(broken.activeJobId)
        assertNull(broken.jobState)
        assertFalse(broken.isJobActive)
        assertEquals(3, jobs.enqueued.size)
    }

    @Test
    fun `result load failures after selection or job success can be retried`() {
        val saved = summary("doc-1", pdfSource.id)
        results.loadError = IOException("result directory unavailable")
        val viewModel = viewModel()
        viewModel.selectSource(pdfSource.id)

        val selectionFailure = viewModel.state.value
        assertTrue(selectionFailure.resultLoadFailed)
        assertFalse(selectionFailure.isLoadingResult)
        assertNull(selectionFailure.latestSummary)

        results.loadError = null
        results.latest[pdfSource.id] = saved
        viewModel.retryLoadResult()

        val recovered = viewModel.state.value
        assertFalse(recovered.resultLoadFailed)
        assertEquals(saved, recovered.latestSummary)

        results.loadError = IOException("result still unavailable")
        viewModel.continueToConfigure()
        viewModel.startExtraction()
        jobs.states.value = JobState.Succeeded

        val jobResultFailure = viewModel.state.value
        assertEquals(JobState.Succeeded, jobResultFailure.jobState)
        assertTrue(jobResultFailure.resultLoadFailed)
        assertFalse(jobResultFailure.isLoadingResult)
        assertEquals(saved, jobResultFailure.latestSummary)

        results.loadError = null
        viewModel.retryLoadResult()

        val retried = viewModel.state.value
        assertFalse(retried.resultLoadFailed)
        assertEquals(saved, retried.latestSummary)
    }

    @Test
    fun `succeeded job with no readable summary reports result load failure`() {
        val viewModel = viewModel()
        viewModel.selectSource(pdfSource.id)
        viewModel.continueToConfigure()
        viewModel.startExtraction()
        jobs.states.value = JobState.Succeeded

        val state = viewModel.state.value
        assertEquals(JobState.Succeeded, state.jobState)
        assertTrue(state.resultLoadFailed)
        assertFalse(state.isLoadingResult)
        assertNull(state.latestSummary)
        assertTrue(state.canStartExtraction)

        val recovered = summary("doc-recovered", pdfSource.id)
        results.latest[pdfSource.id] = recovered
        viewModel.retryLoadResult()

        assertEquals(recovered, viewModel.state.value.latestSummary)
        assertFalse(viewModel.state.value.resultLoadFailed)
    }

    @Test
    fun `source and pack load failures can be retried and refresh drops removed sources`() {
        sources.failList = true
        packs.flowError = IOException("pack repository failed")
        val viewModel = viewModel()

        val failed = viewModel.state.value
        assertTrue(failed.loadSourcesFailed)
        assertFalse(failed.isLoadingSources)
        assertTrue(failed.packsLoadFailed)
        assertFalse(failed.isLoadingPacks)
        assertFalse(failed.canContinueToConfigure)

        sources.failList = false
        packs.flowError = null
        viewModel.retryLoadSources()
        viewModel.retryLoadPacks()

        val loaded = viewModel.state.value
        assertFalse(loaded.loadSourcesFailed)
        assertFalse(loaded.packsLoadFailed)
        assertEquals(4, loaded.sources.size)
        assertEquals(5, loaded.installedPacks.size)

        viewModel.selectSource(pdfSource.id)
        viewModel.selectSource(pdfSource.id)
        results.latest[pdfSource.id] = summary("doc-1", pdfSource.id)
        viewModel.retryLoadResult()
        viewModel.continueToConfigure()
        viewModel.backToSource()
        sources.values = listOf(docxSource, imageSource)
        viewModel.retryLoadSources()

        val refreshed = viewModel.state.value
        assertNull(refreshed.selectedSourceId)
        assertNull(refreshed.latestSummary)
        assertEquals(listOf(docxSource.id, imageSource.id), refreshed.sources.map { it.id })
        assertFalse(refreshed.loadSourcesFailed)
    }

    @Test
    fun `pack repository updates are observed and reflected in start availability`() {
        val viewModel = viewModel()
        viewModel.selectSource(imageSource.id)
        viewModel.continueToConfigure()
        viewModel.selectPrimaryPack("tesseract-mya")

        val extra = installedPack("tesseract-spa")
        packs.state.value = packs.state.value + extra
        assertEquals("tesseract-spa", viewModel.state.value.installedPacks.last().manifest.packId.value)
        assertTrue(viewModel.state.value.canStartExtraction)
    }

    private class FakeSources(initial: List<SourceRegistration>) : SourceStore {
        var values: List<SourceRegistration> = initial
        var failList: Boolean = false

        override suspend fun list(): List<SourceRegistration> {
            if (failList) throw IOException("source list failed")
            return values
        }

        override suspend fun find(id: String): SourceRegistration? = values.firstOrNull { it.id == id }

        override suspend fun add(registration: SourceRegistration) {
            values = values + registration
        }
    }

    private class FakePacks(initial: List<InstalledOcrLanguagePack>) : OcrLanguagePackRepository {
        val state = MutableStateFlow(initial)
        var flowError: Exception? = null

        override val installedPacks: Flow<List<InstalledOcrLanguagePack>> = flow {
            flowError?.let { throw it }
            emitAll(state)
        }

        override suspend fun install(
            request: OcrPackInstallRequest,
            onProgress: (OcrPackInstallProgress) -> Unit,
        ): OcrPackInstallResult = error("unused")

        override suspend fun remove(request: OcrPackRemoveRequest): OcrPackRemoveResult = error("unused")

        override suspend fun updateStatus(candidate: OcrLanguagePackManifest): OcrPackUpdateStatus = error("unused")

        override suspend fun verify(packId: OcrPackId): OcrPackVerification = error("unused")

        override suspend fun isOfflineAvailable(packId: OcrPackId): Boolean = error("unused")

        override suspend fun payloadFile(packId: OcrPackId): File? = error("unused")
    }

    private class FakeJobs : JobRepository {
        var enqueueError: Exception? = null
        var cancelError: Exception? = null
        var observeError: Exception? = null
        val enqueued = mutableListOf<JobSpec>()
        val cancelled = mutableListOf<JobId>()
        val states = MutableStateFlow<JobState?>(JobState.Queued)
        private var nextId = 0

        override suspend fun enqueue(spec: JobSpec): JobId {
            enqueueError?.let { throw it }
            enqueued += spec
            states.value = JobState.Queued
            return JobId("job-${++nextId}")
        }

        override fun observe(jobId: JobId): Flow<JobState?> = flow {
            observeError?.let { throw it }
            emitAll(states)
        }

        override suspend fun cancel(jobId: JobId) {
            cancelError?.let { throw it }
            cancelled += jobId
        }

        override fun observeAll(): Flow<List<JobSnapshot>> = emptyFlow()
    }

    private class FakeResults : ExtractionResultStore {
        val latest = mutableMapOf<String, ExtractionSummary>()
        var loadError: Exception? = null

        override suspend fun save(summary: ExtractionSummary, documentIrJson: String): ExtractionSummary {
            latest[summary.sourceId] = summary
            return summary
        }

        override suspend fun latestForSource(sourceId: String): ExtractionSummary? {
            loadError?.let { throw it }
            return latest[sourceId]
        }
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

        fun installedPack(packId: String): InstalledOcrLanguagePack = InstalledOcrLanguagePack(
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
            pageCount = 1,
            elementCount = 2,
            extractionMethod = "NATIVE_TEXT",
            outputRelativePath = ExtractionStorageLayout.documentRelativePath(documentId),
            completedAtEpochMillis = 100L,
        )
    }
}
