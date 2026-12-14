package com.universaldocumentstudio.app.ui.dashboard

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.universaldocumentstudio.app.ui.projects.ProjectsActions
import com.universaldocumentstudio.app.ui.projects.ProjectsViewModel

/**
 * Stateful entry point for the Home destination.
 *
 * The project state holder is created from the application context, so it survives configuration
 * changes and the screen below stays a pure function of its state.
 */
@Composable
fun DashboardRoute(
    onImportDocument: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ProjectsViewModel = viewModel(
        factory = ProjectsViewModel.factory(LocalContext.current.applicationContext),
    ),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    DashboardScreen(
        onImportDocument = onImportDocument,
        projectsState = state,
        projectsActions = ProjectsActions(
            onCreate = viewModel::openCreateDialog,
            onRename = { viewModel.openRenameDialog(it.id) },
            onDelete = { viewModel.openDeleteDialog(it.id) },
            onNameChange = viewModel::onNameChange,
            onConfirmName = viewModel::confirmName,
            onConfirmDelete = viewModel::confirmDelete,
            onDismissDialog = viewModel::dismissDialog,
            onRetry = viewModel::retry,
        ),
        modifier = modifier,
    )
}
