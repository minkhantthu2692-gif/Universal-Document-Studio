package com.universaldocumentstudio.app.ui.dashboard

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.universaldocumentstudio.app.data.intake.LocalSourceStore
import com.universaldocumentstudio.app.data.project.RoomProjectRepository
import com.universaldocumentstudio.app.data.project.StudioDatabase
import com.universaldocumentstudio.app.domain.intake.SourceStore
import com.universaldocumentstudio.app.domain.project.ProjectRepository
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * State holder for the Home overview.
 *
 * Recent documents come from the local source registry and are refreshed when Home is shown or
 * retried. Recent projects observe the project repository so changes in Projects are reflected
 * without duplicating project management on Home.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModel(
    private val sourceStore: SourceStore,
    private val projectRepository: ProjectRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(DashboardUiState())
    val state: StateFlow<DashboardUiState> = _state.asStateFlow()

    private val projectReloads = MutableStateFlow(0)
    private var documentJob: Job? = null

    init {
        viewModelScope.launch {
            projectReloads
                .flatMapLatest {
                    projectRepository.observeProjects()
                        .onStart {
                            _state.update {
                                it.copy(isLoadingProjects = true, projectsLoadFailed = false)
                            }
                        }
                        .map { projects -> Result.success(selectRecentProjects(projects)) }
                        .catch { error ->
                            if (error is CancellationException) throw error
                            emit(Result.failure(error))
                        }
                }
                .collect { result ->
                    _state.update { current ->
                        result.fold(
                            onSuccess = { projects ->
                                current.copy(
                                    recentProjects = projects,
                                    isLoadingProjects = false,
                                    projectsLoadFailed = false,
                                )
                            },
                            onFailure = {
                                current.copy(
                                    isLoadingProjects = false,
                                    projectsLoadFailed = true,
                                )
                            },
                        )
                    }
                }
        }
    }

    fun refreshDocuments() {
        documentJob?.cancel()
        _state.update { it.copy(isLoadingDocuments = true, documentsLoadFailed = false) }
        documentJob = viewModelScope.launch {
            try {
                val recent = selectRecentDocuments(sourceStore.list())
                _state.update {
                    it.copy(
                        recentDocuments = recent,
                        isLoadingDocuments = false,
                        documentsLoadFailed = false,
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.update { it.copy(isLoadingDocuments = false, documentsLoadFailed = true) }
            }
        }
    }

    fun retryProjects() {
        projectReloads.update { it + 1 }
    }

    companion object {
        private const val SOURCES_DIR = "sources"

        fun factory(context: Context): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val appContext = context.applicationContext
                DashboardViewModel(
                    sourceStore = LocalSourceStore(File(appContext.filesDir, SOURCES_DIR)),
                    projectRepository = RoomProjectRepository(
                        projectDao = StudioDatabase.getInstance(appContext).projectDao(),
                    ),
                )
            }
        }
    }
}
