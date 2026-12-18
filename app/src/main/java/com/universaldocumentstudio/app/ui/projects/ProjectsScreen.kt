package com.universaldocumentstudio.app.ui.projects

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.universaldocumentstudio.app.ui.theme.StudioSpacing

/**
 * Content-only Projects destination.
 *
 * Hosts the existing project management section inside the shell's single Scaffold. Project
 * management no longer lives in the Home dashboard (UI.2).
 */
@Composable
fun ProjectsScreen(
    state: ProjectsUiState,
    actions: ProjectsActions,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = StudioSpacing.content, vertical = StudioSpacing.large),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.large),
    ) {
        ProjectsSection(state = state, actions = actions)
    }
}
