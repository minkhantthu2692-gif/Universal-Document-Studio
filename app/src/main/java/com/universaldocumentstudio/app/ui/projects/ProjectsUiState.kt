package com.universaldocumentstudio.app.ui.projects

import com.universaldocumentstudio.app.domain.project.InvalidProjectNameException
import com.universaldocumentstudio.app.domain.project.Project
import com.universaldocumentstudio.app.domain.project.ProjectNameRejection
import com.universaldocumentstudio.app.domain.project.ProjectNames

/**
 * Dialog currently open above the project list.
 *
 * Dialogs are part of the immutable UI state so the create/rename/delete flow is one-directional
 * and testable without a device.
 */
sealed interface ProjectDialog {
    data object None : ProjectDialog
    data object Create : ProjectDialog
    data class Rename(val project: Project) : ProjectDialog
    data class Delete(val project: Project) : ProjectDialog
}

/**
 * Immutable state of the project management section.
 *
 * [nameError] is produced by domain validation before any write; [actionFailed] reports a
 * persistence failure without closing the dialog, so the user can retry or cancel.
 */
data class ProjectsUiState(
    val projects: List<Project> = emptyList(),
    val isLoading: Boolean = true,
    val loadFailed: Boolean = false,
    val dialog: ProjectDialog = ProjectDialog.None,
    val nameInput: String = "",
    val nameError: ProjectNameRejection? = null,
    val nameTouched: Boolean = false,
    val isSaving: Boolean = false,
    val actionFailed: Boolean = false,
) {
    val isNameDialogOpen: Boolean
        get() = dialog is ProjectDialog.Create || dialog is ProjectDialog.Rename
}

internal fun projectNameRejection(raw: String): ProjectNameRejection? = try {
    ProjectNames.normalize(raw)
    null
} catch (error: InvalidProjectNameException) {
    error.reason
}

/** Callbacks for the project management section, grouped to keep composable signatures small. */
class ProjectsActions(
    val onCreate: () -> Unit = {},
    val onRename: (Project) -> Unit = {},
    val onDelete: (Project) -> Unit = {},
    val onNameChange: (String) -> Unit = {},
    val onConfirmName: () -> Unit = {},
    val onConfirmDelete: () -> Unit = {},
    val onDismissDialog: () -> Unit = {},
    val onRetry: () -> Unit = {},
)
