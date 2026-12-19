package com.universaldocumentstudio.app.ui.intake

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.universaldocumentstudio.app.data.intake.LocalSourceStore
import com.universaldocumentstudio.app.data.intake.SafSourceReader
import com.universaldocumentstudio.app.domain.intake.IntakeRejection
import com.universaldocumentstudio.app.domain.intake.IntakeResult
import com.universaldocumentstudio.app.domain.intake.SourceIntakeService
import com.universaldocumentstudio.app.domain.intake.SourceRegistration
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FileIntakeUiState(
    val registrations: List<SourceRegistration> = emptyList(),
    val isImporting: Boolean = false,
    val isRefreshing: Boolean = false,
    val outcome: IntakeOutcome? = null,
    val showLoadError: Boolean = false,
    val query: String = "",
    val sort: DocumentSort = DocumentSort.NEWEST,
    val formatFilter: DocumentFormatFilter = DocumentFormatFilter.ALL,
) {
    val visibleDocuments: List<SourceRegistration>
        get() = filterAndSortDocuments(
            documents = registrations,
            query = query,
            formatFilter = formatFilter,
            sort = sort,
        )

    val hasActiveFilters: Boolean
        get() = query.isNotBlank() || formatFilter != DocumentFormatFilter.ALL
}

sealed interface IntakeOutcome {
    data class Registered(val source: SourceRegistration) : IntakeOutcome
    data class Rejected(val reason: IntakeRejection) : IntakeOutcome
    data object Failed : IntakeOutcome
}

class FileIntakeViewModel(application: Application) : AndroidViewModel(application) {
    private val sourcesRoot = File(application.filesDir, SOURCES_DIR)
    private val sourceStore = LocalSourceStore(sourcesRoot)
    private val intakeService = SourceIntakeService(
        sourcesRoot = sourcesRoot,
        sourceStore = sourceStore,
    )
    private val safReader = SafSourceReader(application.contentResolver)

    private val _state = MutableStateFlow(FileIntakeUiState(isRefreshing = true))
    val state: StateFlow<FileIntakeUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(isRefreshing = true) }
            runCatching { sourceStore.list() }
                .onSuccess { registrations ->
                    _state.update {
                        it.copy(
                            registrations = registrations,
                            showLoadError = false,
                            isRefreshing = false,
                        )
                    }
                }
                .onFailure {
                    _state.update { it.copy(showLoadError = true, isRefreshing = false) }
                }
        }
    }

    fun onQueryChange(query: String) {
        _state.update { it.copy(query = query) }
    }

    fun onSortChange(sort: DocumentSort) {
        _state.update { it.copy(sort = sort) }
    }

    fun onFormatFilterChange(filter: DocumentFormatFilter) {
        _state.update { it.copy(formatFilter = filter) }
    }

    fun onClearFilters() {
        _state.update { it.copy(query = "", formatFilter = DocumentFormatFilter.ALL) }
    }

    fun onFileSelected(uri: Uri?) {
        if (uri == null) return
        viewModelScope.launch {
            _state.update { it.copy(isImporting = true, outcome = null, showLoadError = false) }
            val outcome = try {
                val source = safReader.read(uri)
                if (source == null) {
                    IntakeOutcome.Failed
                } else {
                    when (val result = intakeService.intake(source)) {
                        is IntakeResult.Registered -> IntakeOutcome.Registered(result.source)
                        is IntakeResult.Rejected -> IntakeOutcome.Rejected(result.reason)
                        is IntakeResult.Failed -> IntakeOutcome.Failed
                    }
                }
            } catch (error: Exception) {
                IntakeOutcome.Failed
            }
            val registrations = runCatching { sourceStore.list() }.getOrDefault(emptyList())
            _state.update {
                it.copy(
                    isImporting = false,
                    outcome = outcome,
                    registrations = registrations,
                )
            }
        }
    }

    private companion object {
        const val SOURCES_DIR = "sources"
    }
}
