package com.universaldocumentstudio.app.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.ui.projects.ProjectsActions
import com.universaldocumentstudio.app.ui.projects.ProjectsSection
import com.universaldocumentstudio.app.ui.projects.ProjectsUiState
import com.universaldocumentstudio.app.ui.theme.StudioSpacing

object DashboardTestTags {
    const val HEADLINE = "dashboard-headline"
    const val IMPORT = "dashboard-import"
    const val LIBRARY_HINT = "dashboard-library-hint"
}

/**
 * Landing dashboard for the navigation shell.
 *
 * It only describes capabilities that exist in this build: importing a file into
 * private local storage. It deliberately shows no fabricated statistics and no
 * affordances for features that are not implemented yet.
 */
@Composable
fun DashboardScreen(
    onImportDocument: () -> Unit,
    projectsState: ProjectsUiState,
    projectsActions: ProjectsActions,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = StudioSpacing.content, vertical = StudioSpacing.large),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.large),
    ) {
        Text(
            text = stringResource(R.string.dashboard_headline),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier
                .testTag(DashboardTestTags.HEADLINE)
                .semantics { heading() },
        )
        Text(
            text = stringResource(R.string.dashboard_description),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ),
        ) {
            Column(
                modifier = Modifier.padding(StudioSpacing.large),
                verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
            ) {
                Text(
                    text = stringResource(R.string.dashboard_start_title),
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    text = stringResource(R.string.dashboard_start_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = onImportDocument,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(DashboardTestTags.IMPORT),
                ) {
                    Text(stringResource(R.string.dashboard_import_action))
                }
            }
        }
        ProjectsSection(state = projectsState, actions = projectsActions)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ),
        ) {
            Column(
                modifier = Modifier.padding(StudioSpacing.large),
                verticalArrangement = Arrangement.spacedBy(StudioSpacing.small),
            ) {
                Text(
                    text = stringResource(R.string.dashboard_privacy_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(R.string.dashboard_privacy_body),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        Text(
            text = stringResource(R.string.dashboard_documents_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(DashboardTestTags.LIBRARY_HINT),
        )
    }
}
