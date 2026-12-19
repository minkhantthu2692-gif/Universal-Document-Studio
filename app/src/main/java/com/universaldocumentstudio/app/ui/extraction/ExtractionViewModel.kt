package com.universaldocumentstudio.app.ui.extraction

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.universaldocumentstudio.app.data.extraction.ExtractionRuntime
import com.universaldocumentstudio.app.domain.extraction.ExtractionCapabilities
import com.universaldocumentstudio.app.domain.extraction.ExtractionCapability
import com.universaldocumentstudio.app.domain.extraction.ExtractionConfiguration
import com.universaldocumentstudio.app.domain.extraction.ExtractionJobInputCodec
import com.universaldocumentstudio.app.domain.extraction.ExtractionJobType
import com.universaldocumentstudio.app.domain.extraction.ExtractionOutcome
import com.universaldocumentstudio.app.domain.extraction.ExtractionResultStore
import com.universaldocumentstudio.app.domain.extraction.ExtractionSummary
import com.universaldocumentstudio.app.domain.extraction.extractionCapabilitiesFor
import com.universaldocumentstudio.app.domain.intake.SourceRegistration
import com.universaldocumentstudio.app.domain.intake.SourceStore
import com.universaldocumentstudio.app.domain.job.JobId
import com.universaldocumentstudio.app.domain.job.JobRepository
import com.universaldocumentstudio.app.domain.job.JobSpec
import com.universaldocumentstudio.app.domain.job.JobState
import com.universaldocumentstudio.app.domain.ocr.InstalledOcrLanguagePack
import com.universaldocumentstudio.app.domain.ocr.OcrLanguagePackRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ExtractionStep {
    SOURCE,
    CONFIGURE,
    STATUS,
}

enum class ExtractionConfigError {
    OCR_PACK_REQUIRED,
    OCR_PACK_NOT_INSTALLED,
    INVALID_CONFIGURATION,
}

/** Immutable UI state of the extraction flow. */
data class ExtractionUiState(
    val step: ExtractionStep = ExtractionStep.SOURCE,
    val sources: List<SourceRegistration> = emptyList(),
    val isLoadingSources: Boolean = true,
    val loadSourcesFailed: Boolean = false,
    val selectedSourceId: String? = null,
    val installedPacks: List<InstalledOcrLanguagePack> = emptyList(),
    val isLoadingPacks: Boolean = true,
    val packsLoadFailed: Boolean = false,
    val primaryPackId: String? = null,
    val companionPackIds: List<String> = emptyList(),
    val isStarting: Boolean = false,
    val enqueueFailed: Boolean = false,
    val configurationError: ExtractionConfigError? = null,
    val activeJobId: JobId? = null,
    val jobState: JobState? = null,
    val jobStatusUnavailable: Boolean = false,
    val isCancelling: Boolean = false,
    val cancelFailed: Boolean = false,
    val latestSummary: ExtractionSummary? = null,
    val isLoadingResult: Boolean = false,
    val resultLoadFailed: Boolean = false,
) {
    val selectedSource: SourceRegistration?
        get() = sources.firstOrNull { it.id == selectedSourceId }

    val selectedCapabilities: ExtractionCapabilities?
        get() = selectedSource?.let { extractionCapabilitiesFor(it.format) }

    val isJobTerminal: Boolean
        get() = jobState is JobState.Succeeded ||
            jobState is JobState.Failed ||
            jobState == JobState.Cancelled

    /** True while a persisted job is queued or running (including before the first observation). */
    val isJobActive: Boolean
        get() = activeJobId != null && !jobStatusUnavailable && !isJobTerminal && !isStarting

    val canContinueToConfigure: Boolean
        get() = !isLoadingSources &&
            selectedSource != null &&
            selectedCapabilities?.isSupported == true &&
            !isStarting &&
            !isJobActive

    val canStartExtraction: Boolean
        get() {
            if (isStarting || isJobActive) return false
            val source = selectedSource ?: return false
            return when (extractionCapabilitiesFor(source.format).capability) {
                ExtractionCapability.NATIVE_TEXT -> true
                ExtractionCapability.OCR -> {
                    val installedIds = installedPacks.map { it.manifest.packId.value }.toSet()
                    val primary = primaryPackId ?: return false
                    primary in installedIds && companionPackIds.all { it in installedIds }
                }

                ExtractionCapability.UNSUPPORTED -> false
            }
        }

    val companionLimitReached: Boolean
        get() = companionPackIds.size >= ExtractionConfiguration.MAX_COMPANION_PACKS
}

/**
 * State holder for source selection, extraction configuration and job status.
 *
 * The UI only offers operations the pipeline implements: native extraction for PDF/DOCX/PPTX and
 * installed-pack OCR for raster images. Enqueued work runs through [JobRepository]; the resulting
 * summary is read back from [ExtractionResultStore] so it survives navigation and process death.
 */
class ExtractionViewModel(
    private val sourceStore: SourceStore,
    private val ocrPackRepository: OcrLanguagePackRepository,
    private val jobRepository: JobRepository,
    private val resultStore: ExtractionResultStore,
) : ViewModel() {

    private val _state = MutableStateFlow(ExtractionUiState())
    val state: StateFlow<ExtractionUiState> = _state.asStateFlow()

    private var sourcesJob: Job? = null
    private var packsJob: Job? = null
    private var resultLoadJob: Job? = null
    private var jobObservationJob: Job? = null

    init {
        loadSources()
        observePacks()
    }

    fun retryLoadSources() {
        loadSources()
    }

    fun retryLoadPacks() {
        observePacks()
    }

    fun selectSource(sourceId: String) {
        val current = _state.value
        if (current.isJobActive || current.isStarting) return
        if (current.sources.none { it.id == sourceId }) return
        jobObservationJob?.cancel()
        resultLoadJob?.cancel()
        _state.update {
            it.copy(
                step = ExtractionStep.SOURCE,
                selectedSourceId = sourceId,
                primaryPackId = null,
                companionPackIds = emptyList(),
                latestSummary = null,
                isLoadingResult = false,
                resultLoadFailed = false,
                enqueueFailed = false,
                configurationError = null,
                activeJobId = null,
                jobState = null,
                jobStatusUnavailable = false,
                isCancelling = false,
                cancelFailed = false,
            )
        }
        loadLatestSummary(sourceId)
    }

    fun continueToConfigure() {
        val current = _state.value
        if (!current.canContinueToConfigure) return
        _state.update {
            it.copy(
                step = ExtractionStep.CONFIGURE,
                configurationError = null,
                enqueueFailed = false,
            )
        }
    }

    fun backToSource() {
        val current = _state.value
        if (current.isJobActive || current.isStarting) return
        _state.update {
            it.copy(
                step = ExtractionStep.SOURCE,
                configurationError = null,
                enqueueFailed = false,
            )
        }
    }

    fun selectPrimaryPack(packId: String) {
        val current = _state.value
        if (current.isJobActive || current.isStarting) return
        if (current.installedPacks.none { it.manifest.packId.value == packId }) return
        _state.update {
            it.copy(
                primaryPackId = packId,
                companionPackIds = it.companionPackIds.filterNot { companion -> companion == packId },
                configurationError = null,
            )
        }
    }

    fun toggleCompanionPack(packId: String) {
        val current = _state.value
        if (current.isJobActive || current.isStarting) return
        if (packId == current.primaryPackId) return
        if (current.installedPacks.none { it.manifest.packId.value == packId }) return
        val updated = when {
            packId in current.companionPackIds -> current.companionPackIds - packId
            current.companionPackIds.size < ExtractionConfiguration.MAX_COMPANION_PACKS ->
                current.companionPackIds + packId

            else -> return
        }
        _state.update {
            it.copy(companionPackIds = updated, configurationError = null)
        }
    }

    fun startExtraction() {
        val current = _state.value
        if (current.isStarting || current.isJobActive) return
        val source = current.selectedSource ?: return
        val configuration = buildConfiguration(current, source) ?: return
        jobObservationJob?.cancel()
        _state.update {
            it.copy(
                isStarting = true,
                enqueueFailed = false,
                configurationError = null,
                cancelFailed = false,
                jobStatusUnavailable = false,
                isLoadingResult = false,
                resultLoadFailed = false,
            )
        }
        jobObservationJob = viewModelScope.launch {
            val jobId = try {
                jobRepository.enqueue(
                    JobSpec(
                        type = ExtractionJobType.DOCUMENT,
                        input = ExtractionJobInputCodec.encode(configuration),
                        maxAttempts = EXTRACTION_MAX_ATTEMPTS,
                    ),
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _state.update { it.copy(isStarting = false, enqueueFailed = true) }
                return@launch
            }
            _state.update {
                it.copy(
                    isStarting = false,
                    activeJobId = jobId,
                    jobState = JobState.Queued,
                    step = ExtractionStep.STATUS,
                    isCancelling = false,
                    cancelFailed = false,
                    jobStatusUnavailable = false,
                    isLoadingResult = false,
                    resultLoadFailed = false,
                )
            }
            try {
                jobRepository.observe(jobId).collect { jobState ->
                    handleJobState(jobId, source.id, jobState)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _state.update { state ->
                    if (state.activeJobId == jobId) {
                        state.copy(
                            activeJobId = null,
                            jobState = null,
                            jobStatusUnavailable = true,
                            isCancelling = false,
                        )
                    } else {
                        state
                    }
                }
            }
        }
    }

    fun cancelExtraction() {
        val current = _state.value
        val jobId = current.activeJobId ?: return
        if (!current.isJobActive || current.isCancelling) return
        _state.update { it.copy(isCancelling = true, cancelFailed = false) }
        viewModelScope.launch {
            try {
                jobRepository.cancel(jobId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _state.update { state ->
                    if (state.activeJobId == jobId) {
                        state.copy(isCancelling = false, cancelFailed = true)
                    } else {
                        state
                    }
                }
            }
        }
    }

    fun retryExtraction() {
        startExtraction()
    }

    fun viewLatestResult() {
        val current = _state.value
        if (current.latestSummary == null || current.isJobActive) return
        jobObservationJob?.cancel()
        _state.update {
            it.copy(
                step = ExtractionStep.STATUS,
                activeJobId = null,
                jobState = null,
                jobStatusUnavailable = false,
                enqueueFailed = false,
                cancelFailed = false,
                isCancelling = false,
                isLoadingResult = false,
                resultLoadFailed = false,
            )
        }
    }

    fun returnToConfiguration() {
        val current = _state.value
        if (current.isJobActive || current.isStarting) return
        jobObservationJob?.cancel()
        _state.update {
            it.copy(
                step = ExtractionStep.CONFIGURE,
                activeJobId = null,
                jobState = null,
                jobStatusUnavailable = false,
                enqueueFailed = false,
                configurationError = null,
                cancelFailed = false,
                isCancelling = false,
                isLoadingResult = false,
                resultLoadFailed = false,
            )
        }
    }

    fun chooseAnotherSource() {
        val current = _state.value
        if (current.isJobActive || current.isStarting) return
        jobObservationJob?.cancel()
        _state.update {
            it.copy(
                step = ExtractionStep.SOURCE,
                activeJobId = null,
                jobState = null,
                enqueueFailed = false,
                configurationError = null,
                cancelFailed = false,
                isCancelling = false,
                jobStatusUnavailable = false,
                isLoadingResult = false,
                resultLoadFailed = false,
            )
        }
    }

    fun retryLoadResult() {
        val sourceId = _state.value.selectedSourceId ?: return
        loadLatestSummary(sourceId)
    }

    private fun buildConfiguration(
        current: ExtractionUiState,
        source: SourceRegistration,
    ): ExtractionConfiguration? {
        val capability = extractionCapabilitiesFor(source.format).capability
        val built = when (capability) {
            ExtractionCapability.UNSUPPORTED -> return null
            ExtractionCapability.NATIVE_TEXT -> runCatching {
                ExtractionConfiguration(sourceId = source.id)
            }.getOrNull()

            ExtractionCapability.OCR -> {
                val primary = current.primaryPackId
                if (primary == null) {
                    _state.update { it.copy(configurationError = ExtractionConfigError.OCR_PACK_REQUIRED) }
                    return null
                }
                val installedIds = current.installedPacks.map { it.manifest.packId.value }.toSet()
                if (primary !in installedIds || current.companionPackIds.any { it !in installedIds }) {
                    _state.update {
                        it.copy(configurationError = ExtractionConfigError.OCR_PACK_NOT_INSTALLED)
                    }
                    return null
                }
                runCatching {
                    ExtractionConfiguration(
                        sourceId = source.id,
                        primaryOcrPackId = primary,
                        companionOcrPackIds = current.companionPackIds,
                    )
                }.getOrNull()
            }
        }
        if (built == null) {
            _state.update { it.copy(configurationError = ExtractionConfigError.INVALID_CONFIGURATION) }
        }
        return built
    }

    private suspend fun handleJobState(
        jobId: JobId,
        sourceId: String,
        jobState: JobState?,
    ) {
        if (_state.value.activeJobId != jobId) return
        when (jobState) {
            null -> _state.update { state ->
                if (state.activeJobId == jobId) {
                    state.copy(
                        activeJobId = null,
                        jobState = null,
                        jobStatusUnavailable = true,
                        isCancelling = false,
                    )
                } else {
                    state
                }
            }

            JobState.Queued, is JobState.Running -> _state.update { state ->
                if (state.activeJobId == jobId) state.copy(jobState = jobState) else state
            }

            JobState.Succeeded -> {
                _state.update { state ->
                    if (state.activeJobId == jobId) {
                        state.copy(
                            jobState = JobState.Succeeded,
                            isCancelling = false,
                            isLoadingResult = true,
                            resultLoadFailed = false,
                        )
                    } else {
                        state
                    }
                }
                loadResultForFinishedJob(jobId, sourceId)
            }

            is JobState.Failed -> _state.update { state ->
                if (state.activeJobId == jobId) {
                    state.copy(jobState = jobState, isCancelling = false)
                } else {
                    state
                }
            }

            JobState.Cancelled -> _state.update { state ->
                if (state.activeJobId == jobId) {
                    state.copy(jobState = JobState.Cancelled, isCancelling = false)
                } else {
                    state
                }
            }
        }
    }

    private suspend fun loadResultForFinishedJob(jobId: JobId, sourceId: String) {
        val loaded = try {
            Result.success(resultStore.latestForSource(sourceId))
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Result.failure(error)
        }
        _state.update { state ->
            if (state.activeJobId != jobId) return@update state
            loaded.fold(
                onSuccess = { summary ->
                    if (summary == null) {
                        state.copy(isLoadingResult = false, resultLoadFailed = true)
                    } else {
                        state.copy(
                            latestSummary = summary,
                            isLoadingResult = false,
                            resultLoadFailed = false,
                        )
                    }
                },
                onFailure = {
                    state.copy(isLoadingResult = false, resultLoadFailed = true)
                },
            )
        }
    }

    private fun loadLatestSummary(sourceId: String) {
        resultLoadJob?.cancel()
        _state.update { state ->
            if (state.selectedSourceId == sourceId) {
                state.copy(isLoadingResult = true, resultLoadFailed = false)
            } else {
                state
            }
        }
        resultLoadJob = viewModelScope.launch {
            try {
                val summary = resultStore.latestForSource(sourceId)
                _state.update { state ->
                    if (state.selectedSourceId != sourceId) return@update state
                    state.copy(
                        latestSummary = summary,
                        isLoadingResult = false,
                        resultLoadFailed = false,
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _state.update { state ->
                    if (state.selectedSourceId != sourceId) return@update state
                    state.copy(isLoadingResult = false, resultLoadFailed = true)
                }
            }
        }
    }

    private fun loadSources() {
        sourcesJob?.cancel()
        _state.update { it.copy(isLoadingSources = true, loadSourcesFailed = false) }
        sourcesJob = viewModelScope.launch {
            try {
                val sources = sourceStore.list()
                _state.update { state ->
                    val selected = state.selectedSourceId?.takeIf { id ->
                        sources.any { it.id == id }
                    }
                    if (selected == null) {
                        state.copy(
                            sources = sources,
                            isLoadingSources = false,
                            loadSourcesFailed = false,
                            selectedSourceId = null,
                            primaryPackId = null,
                            companionPackIds = emptyList(),
                            latestSummary = null,
                        )
                    } else {
                        state.copy(
                            sources = sources,
                            isLoadingSources = false,
                            loadSourcesFailed = false,
                        )
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _state.update {
                    it.copy(isLoadingSources = false, loadSourcesFailed = true)
                }
            }
        }
    }

    private fun observePacks() {
        packsJob?.cancel()
        _state.update { it.copy(isLoadingPacks = true, packsLoadFailed = false) }
        packsJob = viewModelScope.launch {
            try {
                ocrPackRepository.installedPacks.collect { packs ->
                    val installedIds = packs.map { it.manifest.packId.value }.toSet()
                    _state.update { state ->
                        val primary = state.primaryPackId?.takeIf { it in installedIds }
                        val companions = state.companionPackIds
                            .filter { it in installedIds && it != primary }
                            .distinct()
                        state.copy(
                            installedPacks = packs,
                            isLoadingPacks = false,
                            packsLoadFailed = false,
                            primaryPackId = primary,
                            companionPackIds = companions,
                        )
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _state.update {
                    it.copy(isLoadingPacks = false, packsLoadFailed = true)
                }
            }
        }
    }

    companion object {
        const val EXTRACTION_MAX_ATTEMPTS: Int = 2

        fun factory(application: Application): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val runtime = ExtractionRuntime.get(application)
                ExtractionViewModel(
                    sourceStore = runtime.sourceStore,
                    ocrPackRepository = runtime.ocrPackRepository,
                    jobRepository = runtime.jobRepository,
                    resultStore = runtime.resultStore,
                )
            }
        }
    }
}
