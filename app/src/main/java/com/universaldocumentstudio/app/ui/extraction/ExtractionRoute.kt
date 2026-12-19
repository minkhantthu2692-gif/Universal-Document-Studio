package com.universaldocumentstudio.app.ui.extraction

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * Stateful entry point for the document extraction flow.
 *
 * Configuration is held by the ViewModel; the extraction job itself is persisted and observed
 * through the job repository, so status and the saved result survive navigation and process death.
 */
@Composable
fun ExtractionRoute(
    modifier: Modifier = Modifier,
    onReviewResult: (String) -> Unit = {},
    viewModel: ExtractionViewModel = viewModel(
        factory = ExtractionViewModel.factory(
            LocalContext.current.applicationContext as Application,
        ),
    ),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ExtractionScreen(
        state = state,
        actions = ExtractionActions(
            onSelectSource = viewModel::selectSource,
            onRetryLoadSources = viewModel::retryLoadSources,
            onContinueToConfigure = viewModel::continueToConfigure,
            onBackToSource = viewModel::backToSource,
            onSelectPrimaryPack = viewModel::selectPrimaryPack,
            onToggleCompanionPack = viewModel::toggleCompanionPack,
            onRetryLoadPacks = viewModel::retryLoadPacks,
            onStartExtraction = viewModel::startExtraction,
            onCancelExtraction = viewModel::cancelExtraction,
            onRetryExtraction = viewModel::retryExtraction,
            onViewLatestResult = viewModel::viewLatestResult,
            onReturnToConfigure = viewModel::returnToConfiguration,
            onChooseAnotherSource = viewModel::chooseAnotherSource,
            onRetryLoadResult = viewModel::retryLoadResult,
            onReviewResult = onReviewResult,
        ),
        modifier = modifier,
    )
}
