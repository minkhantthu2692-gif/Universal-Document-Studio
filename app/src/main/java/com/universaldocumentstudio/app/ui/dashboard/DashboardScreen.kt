package com.universaldocumentstudio.app.ui.dashboard

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.domain.intake.SourceFormat
import com.universaldocumentstudio.app.domain.intake.SourceRegistration
import com.universaldocumentstudio.app.domain.project.Project
import com.universaldocumentstudio.app.ui.components.StudioContentState
import com.universaldocumentstudio.app.ui.components.StudioEmptyState
import com.universaldocumentstudio.app.ui.components.StudioErrorState
import com.universaldocumentstudio.app.ui.components.StudioListCard
import com.universaldocumentstudio.app.ui.components.StudioLoadingState
import com.universaldocumentstudio.app.ui.components.StudioSectionHeader
import com.universaldocumentstudio.app.ui.components.resolveStudioContentState
import com.universaldocumentstudio.app.ui.theme.StudioSpacing
import java.text.DateFormat
import java.util.Date

object DashboardTestTags {
    const val HEADLINE = "dashboard-headline"
    const val IMPORT = "dashboard-import"
    const val DOCUMENTS_LOADING = "dashboard-documents-loading"
    const val DOCUMENTS_ERROR = "dashboard-documents-error"
    const val DOCUMENTS_RETRY = "dashboard-documents-retry"
    const val DOCUMENTS_EMPTY = "dashboard-documents-empty"
    const val DOCUMENTS_LIST = "dashboard-documents-list"
    const val DOCUMENTS_VIEW_ALL = "dashboard-documents-view-all"
    const val PROJECTS_LOADING = "dashboard-projects-loading"
    const val PROJECTS_ERROR = "dashboard-projects-error"
    const val PROJECTS_RETRY = "dashboard-projects-retry"
    const val PROJECTS_EMPTY = "dashboard-projects-empty"
    const val PROJECTS_LIST = "dashboard-projects-list"
    const val PROJECTS_VIEW_ALL = "dashboard-projects-view-all"

    fun document(id: String): String = "dashboard-document-$id"

    fun project(id: String): String = "dashboard-project-$id"
}

/**
 * Home overview backed only by real local data: quick import, recent imported documents and
 * recent projects. Document loading/editing and processing jobs do not exist yet, so no continue
 * editing or processing status is shown.
 */
@Composable
fun DashboardScreen(
    state: DashboardUiState,
    actions: DashboardActions,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = StudioSpacing.content, vertical = StudioSpacing.large),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraLarge),
    ) {
        DashboardHero(
            onImportDocument = actions.onImportDocument,
        )
        RecentDocumentsSection(state = state, actions = actions)
        RecentProjectsSection(state = state, actions = actions)
    }
}

@Composable
private fun DashboardHero(
    onImportDocument: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    ) {
        Column(
            modifier = Modifier.padding(StudioSpacing.extraLarge),
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
            ) {
                Text(
                    text = stringResource(R.string.dashboard_headline),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier
                        .weight(1f)
                        .testTag(DashboardTestTags.HEADLINE)
                        .semantics { heading() },
                )
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(StudioSpacing.section * 2),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_nav_documents),
                            contentDescription = null,
                            modifier = Modifier.size(StudioSpacing.extraLarge),
                        )
                    }
                }
            }
            Text(
                text = stringResource(R.string.dashboard_description),
                style = MaterialTheme.typography.bodyMedium,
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
}

@Composable
private fun RecentDocumentsSection(
    state: DashboardUiState,
    actions: DashboardActions,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        StudioSectionHeader(
            title = stringResource(R.string.dashboard_documents_title),
            action = {
                TextButton(
                    onClick = actions.onOpenDocuments,
                    modifier = Modifier.testTag(DashboardTestTags.DOCUMENTS_VIEW_ALL),
                ) {
                    Text(stringResource(R.string.dashboard_view_documents))
                }
            },
        )
        when (
            resolveStudioContentState(
                isLoading = state.isLoadingDocuments,
                loadFailed = state.documentsLoadFailed,
                isEmpty = state.recentDocuments.isEmpty(),
            )
        ) {
            StudioContentState.LOADING -> StudioLoadingState(
                label = stringResource(R.string.dashboard_documents_loading),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(DashboardTestTags.DOCUMENTS_LOADING),
            )

            StudioContentState.ERROR -> StudioErrorState(
                message = stringResource(R.string.dashboard_documents_load_error),
                retryLabel = stringResource(R.string.dashboard_retry),
                onRetry = actions.onRetryDocuments,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(DashboardTestTags.DOCUMENTS_ERROR),
                retryModifier = Modifier.testTag(DashboardTestTags.DOCUMENTS_RETRY),
            )

            StudioContentState.EMPTY -> StudioEmptyState(
                message = stringResource(R.string.dashboard_documents_empty),
                supportingText = stringResource(R.string.dashboard_documents_empty_body),
                messageStyle = MaterialTheme.typography.bodyMedium,
                messageColor = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(DashboardTestTags.DOCUMENTS_EMPTY),
            )

            StudioContentState.CONTENT -> Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(DashboardTestTags.DOCUMENTS_LIST),
                verticalArrangement = Arrangement.spacedBy(StudioSpacing.small),
            ) {
                state.recentDocuments.forEach { source ->
                    RecentDocumentRow(
                        source = source,
                        onClick = actions.onOpenDocuments,
                    )
                }
            }
        }
    }
}

@Composable
private fun RecentDocumentRow(
    source: SourceRegistration,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val importedAt = remember(source.importedAtEpochMillis) {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(source.importedAtEpochMillis))
    }
    val meta = stringResource(
        R.string.dashboard_document_meta,
        importedAt,
        Formatter.formatFileSize(context, source.sizeBytes),
    )
    val openDescription = stringResource(
        R.string.dashboard_open_document_description,
        source.displayName,
    )
    StudioListCard(
        title = source.displayName,
        supportingText = meta,
        onClick = onClick,
        modifier = Modifier
            .testTag(DashboardTestTags.document(source.id))
            .semantics { contentDescription = openDescription },
        leadingContent = {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.sizeIn(
                    minWidth = StudioSpacing.extraLarge * 2,
                    minHeight = StudioSpacing.extraLarge * 2,
                ),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(
                        horizontal = StudioSpacing.small,
                        vertical = StudioSpacing.extraSmall,
                    ),
                ) {
                    Text(
                        text = formatBadgeLabel(source.format),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        },
    )
}

@Composable
private fun formatBadgeLabel(format: SourceFormat): String = when (format) {
    SourceFormat.PDF -> "PDF"
    SourceFormat.DOCX -> "DOCX"
    SourceFormat.PPTX -> "PPTX"
    SourceFormat.PNG -> "PNG"
    SourceFormat.JPEG -> "JPG"
    SourceFormat.WEBP -> "WEBP"
    SourceFormat.TIFF -> "TIFF"
    SourceFormat.TEXT -> "TXT"
    SourceFormat.UNKNOWN -> stringResource(R.string.intake_format_unknown)
}

@Composable
private fun RecentProjectsSection(
    state: DashboardUiState,
    actions: DashboardActions,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        StudioSectionHeader(
            title = stringResource(R.string.dashboard_projects_title),
            action = {
                TextButton(
                    onClick = actions.onOpenProjects,
                    modifier = Modifier.testTag(DashboardTestTags.PROJECTS_VIEW_ALL),
                ) {
                    Text(stringResource(R.string.dashboard_view_projects))
                }
            },
        )
        when (
            resolveStudioContentState(
                isLoading = state.isLoadingProjects,
                loadFailed = state.projectsLoadFailed,
                isEmpty = state.recentProjects.isEmpty(),
            )
        ) {
            StudioContentState.LOADING -> StudioLoadingState(
                label = stringResource(R.string.dashboard_projects_loading),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(DashboardTestTags.PROJECTS_LOADING),
            )

            StudioContentState.ERROR -> StudioErrorState(
                message = stringResource(R.string.dashboard_projects_load_error),
                retryLabel = stringResource(R.string.dashboard_retry),
                onRetry = actions.onRetryProjects,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(DashboardTestTags.PROJECTS_ERROR),
                retryModifier = Modifier.testTag(DashboardTestTags.PROJECTS_RETRY),
            )

            StudioContentState.EMPTY -> StudioEmptyState(
                message = stringResource(R.string.dashboard_projects_empty),
                supportingText = stringResource(R.string.dashboard_projects_empty_body),
                messageStyle = MaterialTheme.typography.bodyMedium,
                messageColor = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(DashboardTestTags.PROJECTS_EMPTY),
            )

            StudioContentState.CONTENT -> Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(DashboardTestTags.PROJECTS_LIST),
                verticalArrangement = Arrangement.spacedBy(StudioSpacing.small),
            ) {
                state.recentProjects.forEach { project ->
                    RecentProjectRow(project = project)
                }
            }
        }
    }
}

@Composable
private fun RecentProjectRow(project: Project) {
    val updatedAt = remember(project.updatedAtEpochMillis) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            .format(Date(project.updatedAtEpochMillis))
    }
    StudioListCard(
        title = project.name,
        supportingText = stringResource(R.string.projects_updated, updatedAt),
        modifier = Modifier.testTag(DashboardTestTags.project(project.id)),
        leadingContent = {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(StudioSpacing.extraLarge * 2),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_nav_projects),
                        contentDescription = null,
                        modifier = Modifier.size(StudioSpacing.extraLarge),
                    )
                }
            }
        },
    )
}
