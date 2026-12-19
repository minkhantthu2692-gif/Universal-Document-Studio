package com.universaldocumentstudio.app.ui.projects

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.universaldocumentstudio.app.data.project.RoomProjectRepository
import com.universaldocumentstudio.app.data.project.StudioDatabase
import com.universaldocumentstudio.app.domain.project.InvalidProjectNameException
import com.universaldocumentstudio.app.domain.project.ProjectNames
import com.universaldocumentstudio.app.domain.project.ProjectRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
 * State holder for local project management.
 *
 * It depends only on [ProjectRepository], so no Room type reaches the UI layer. Dialog state,
 * validation errors and save failures are modeled as data instead of events, which keeps the flow
 * reproducible in tests and after configuration changes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProjectsViewModel(
    private val repository: ProjectRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(ProjectsUiState())
    val state: StateFlow<ProjectsUiState> = _state.asStateFlow()

    private val reloads = MutableStateFlow(0)

    init {
        viewModelScope.launch {
            reloads
                .flatMapLatest {
                    repository.observeProjects()
                        .onStart {
                            _state.update { state ->
                                state.copy(isLoading = true, loadFailed = false)
                            }
                        }
                        .map { projects -> Result.success(projects) }
                        .catch { error -> emit(Result.failure(error)) }
                }
                .collect { result ->
                    _state.update { state ->
                        result.fold(
                            onSuccess = { projects ->
                                state.copy(
                                    projects = projects,
                                    isLoading = false,
                                    loadFailed = false,
                                )
                            },
                            onFailure = {
                                state.copy(
                                    isLoading = false,
                                    loadFailed = true,
                                )
                            },
                        )
                    }
                }
        }
    }

    fun retry() {
        reloads.update { it + 1 }
    }

    fun openCreateDialog() {
        _state.update {
            it.copy(
                dialog = ProjectDialog.Create,
                nameInput = "",
                nameError = null,
                nameTouched = false,
                actionFailed = false,
            )
        }
    }

    fun openRenameDialog(projectId: String) {
        val project = _state.value.projects.firstOrNull { it.id == projectId } ?: return
        _state.update {
            it.copy(
                dialog = ProjectDialog.Rename(project),
                nameInput = project.name,
                nameError = null,
                nameTouched = false,
                actionFailed = false,
            )
        }
    }

    fun openDeleteDialog(projectId: String) {
        val project = _state.value.projects.firstOrNull { it.id == projectId } ?: return
        _state.update {
            it.copy(dialog = ProjectDialog.Delete(project), actionFailed = false)
        }
    }

    fun dismissDialog() {
        if (_state.value.isSaving) return
        _state.update {
            it.copy(
                dialog = ProjectDialog.None,
                nameInput = "",
                nameError = null,
                nameTouched = false,
                actionFailed = false,
            )
        }
    }

    fun onNameChange(value: String) {
        _state.update {
            it.copy(
                nameInput = value,
                nameError = null,
                nameTouched = true,
                actionFailed = false,
            )
        }
    }

    fun confirmName() {
        val current = _state.value
        val dialog = current.dialog
        if (dialog !is ProjectDialog.Create && dialog !is ProjectDialog.Rename) return
        if (current.isSaving) return

        val normalized = try {
            ProjectNames.normalize(current.nameInput)
        } catch (error: InvalidProjectNameException) {
            _state.update { it.copy(nameError = error.reason, nameTouched = true) }
            return
        }

        _state.update { it.copy(isSaving = true, actionFailed = false, nameError = null) }
        viewModelScope.launch {
            runCatching {
                when (dialog) {
                    is ProjectDialog.Create -> repository.createProject(normalized)
                    is ProjectDialog.Rename -> repository.renameProject(dialog.project.id, normalized)
                    ProjectDialog.None, is ProjectDialog.Delete -> Unit
                }
            }.onSuccess {
                _state.update {
                    it.copy(
                        dialog = ProjectDialog.None,
                        nameInput = "",
                        nameError = null,
                        nameTouched = false,
                        isSaving = false,
                        actionFailed = false,
                    )
                }
            }.onFailure {
                _state.update { it.copy(isSaving = false, actionFailed = true) }
            }
        }
    }

    fun confirmDelete() {
        val dialog = _state.value.dialog as? ProjectDialog.Delete ?: return
        if (_state.value.isSaving) return

        _state.update { it.copy(isSaving = true, actionFailed = false) }
        viewModelScope.launch {
            runCatching { repository.deleteProject(dialog.project.id) }
                .onSuccess {
                    _state.update {
                        it.copy(
                            dialog = ProjectDialog.None,
                            isSaving = false,
                            actionFailed = false,
                        )
                    }
                }
                .onFailure {
                    _state.update { it.copy(isSaving = false, actionFailed = true) }
                }
        }
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ProjectsViewModel(
                    repository = RoomProjectRepository(
                        projectDao = StudioDatabase.getInstance(context).projectDao(),
                    ),
                )
            }
        }
    }
}
