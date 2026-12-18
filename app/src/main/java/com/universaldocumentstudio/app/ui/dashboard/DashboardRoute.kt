package com.universaldocumentstudio.app.ui.dashboard

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * Stateful entry point for the Home destination.
 *
 * Documents are refreshed whenever Home enters composition, so returning from Documents after an
 * import shows the current local registry. Projects observe the repository continuously.
 */
@Composable
fun DashboardRoute(
    onImportDocument: () -> Unit,
    onOpenDocuments: () -> Unit,
    onOpenProjects: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DashboardViewModel = viewModel(
        factory = DashboardViewModel.factory(LocalContext.current.applicationContext),
    ),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) {
        viewModel.refreshDocuments()
    }
    DashboardScreen(
        state = state,
        actions = DashboardActions(
            onImportDocument = onImportDocument,
            onOpenDocuments = onOpenDocuments,
            onOpenProjects = onOpenProjects,
            onRetryDocuments = viewModel::refreshDocuments,
            onRetryProjects = viewModel::retryProjects,
        ),
        modifier = modifier,
    )
}
