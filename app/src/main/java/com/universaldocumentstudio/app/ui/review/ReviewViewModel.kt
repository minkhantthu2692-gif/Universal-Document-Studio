package com.universaldocumentstudio.app.ui.review

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.universaldocumentstudio.app.data.extraction.ExtractionRuntime
import com.universaldocumentstudio.app.data.review.FileReviewSessionRepository
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.review.ReviewFilter
import com.universaldocumentstudio.app.domain.review.ReviewMoveDirection
import com.universaldocumentstudio.app.domain.review.ReviewSession
import com.universaldocumentstudio.app.domain.review.ReviewSessionRepository
import com.universaldocumentstudio.app.domain.review.ReviewSessionSource
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * State holder for one review session.
 *
 * Every accepted correction updates immutable state and starts an atomic autosave. A newer save
 * supersedes an older in-flight one; the repository's temp-then-replace write keeps the last
 * completed session intact if the process dies mid-write.
 */
class ReviewViewModel(
    private val sessionId: String,
    private val repository: ReviewSessionRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    private val sessionSource: ReviewSessionSource? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(ReviewUiState())
    val state: StateFlow<ReviewUiState> = _state.asStateFlow()

    private var saveJob: Job? = null

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, loadFailed = false) }
            val saved = try {
                repository.load(sessionId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _state.update { it.copy(isLoading = false, loadFailed = true) }
                return@launch
            }
            val seed = try {
                sessionSource?.loadSeed(sessionId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                if (saved == null) {
                    _state.update { it.copy(isLoading = false, loadFailed = true) }
                    return@launch
                }
                null
            }
            _state.update {
                it.copy(
                    session = saved ?: seed?.session,
                    sourcePreview = seed?.sourcePreview,
                    isLoading = false,
                    loadFailed = false,
                )
            }
        }
    }

    fun retryLoad() = load()

    fun setFilter(filter: ReviewFilter) {
        _state.update { it.copy(filter = filter) }
    }

    fun confirm(itemId: String) = mutate { it.confirm(itemId, clock()) }

    fun correctText(itemId: String, fieldId: String, value: String) =
        mutate { it.correctText(itemId, fieldId, value, clock()) }

    fun markIntentionallyMissing(itemId: String) =
        mutate { it.markIntentionallyMissing(itemId, clock()) }

    fun reclassify(itemId: String, type: ElementType) =
        mutate { it.reclassify(itemId, type, clock()) }

    fun moveUp(itemId: String) =
        mutate { it.move(itemId, ReviewMoveDirection.UP, clock()) }

    fun moveDown(itemId: String) =
        mutate { it.move(itemId, ReviewMoveDirection.DOWN, clock()) }

    fun setExcludedFromExport(itemId: String, excluded: Boolean) =
        mutate { it.setExcludedFromExport(itemId, excluded, clock()) }

    fun undo() = mutate { it.undo(clock()) }

    fun redo() = mutate { it.redo(clock()) }

    fun retrySave() {
        _state.value.session?.let(::persist)
    }

    private fun mutate(transform: (ReviewSession) -> ReviewSession) {
        val current = _state.value.session ?: return
        val updated = transform(current)
        if (updated == current) return
        _state.update { it.copy(session = updated) }
        persist(updated)
    }

    private fun persist(session: ReviewSession) {
        saveJob?.cancel()
        _state.update { it.copy(saveStatus = ReviewSaveStatus.SAVING) }
        saveJob = viewModelScope.launch {
            try {
                repository.save(session)
                _state.update { current ->
                    if (current.session == session) {
                        current.copy(saveStatus = ReviewSaveStatus.SAVED)
                    } else {
                        current
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.update { current ->
                    if (current.session == session) {
                        current.copy(saveStatus = ReviewSaveStatus.FAILED)
                    } else {
                        current
                    }
                }
            }
        }
    }

    companion object {
        fun factory(context: Context, sessionId: String): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = context.applicationContext as android.app.Application
                val runtime = ExtractionRuntime.get(application)
                ReviewViewModel(
                    sessionId = sessionId,
                    repository = FileReviewSessionRepository(
                        rootDir = File(application.filesDir, "review_sessions"),
                    ),
                    clock = runtime.clock,
                    sessionSource = runtime.reviewSessionSource,
                )
            }
        }
    }
}
