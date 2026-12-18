package com.universaldocumentstudio.app.ui.projects

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * Stateful entry point for the Projects destination.
 *
 * The state holder is created from the application context, so it survives configuration changes
 * and destination switches without losing the list or open dialog.
 */
@Composable
fun ProjectsRoute(
    modifier: Modifier = Modifier,
    viewModel: ProjectsViewModel = viewModel(
        factory = ProjectsViewModel.factory(LocalContext.current.applicationContext),
    ),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ProjectsScreen(
        state = state,
        actions = ProjectsActions(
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
