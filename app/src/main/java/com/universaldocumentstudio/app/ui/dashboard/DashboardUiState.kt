package com.universaldocumentstudio.app.ui.dashboard

import com.universaldocumentstudio.app.domain.intake.SourceRegistration
import com.universaldocumentstudio.app.domain.project.Project

const val DASHBOARD_RECENT_LIMIT: Int = 3

data class DashboardUiState(
    val recentDocuments: List<SourceRegistration> = emptyList(),
    val isLoadingDocuments: Boolean = true,
    val documentsLoadFailed: Boolean = false,
    val recentProjects: List<Project> = emptyList(),
    val isLoadingProjects: Boolean = true,
    val projectsLoadFailed: Boolean = false,
)

class DashboardActions(
    val onImportDocument: () -> Unit = {},
    val onOpenDocuments: () -> Unit = {},
    val onOpenProjects: () -> Unit = {},
    val onRetryDocuments: () -> Unit = {},
    val onRetryProjects: () -> Unit = {},
)

internal fun selectRecentDocuments(
    sources: List<SourceRegistration>,
    limit: Int = DASHBOARD_RECENT_LIMIT,
): List<SourceRegistration> {
    if (limit <= 0) return emptyList()
    return sources
        .sortedWith(
            compareByDescending<SourceRegistration> { it.importedAtEpochMillis }
                .thenBy { it.id },
        )
        .take(limit)
}

internal fun selectRecentProjects(
    projects: List<Project>,
    limit: Int = DASHBOARD_RECENT_LIMIT,
): List<Project> {
    if (limit <= 0) return emptyList()
    return projects
        .sortedWith(
            compareByDescending<Project> { it.updatedAtEpochMillis }
                .thenBy { it.id },
        )
        .take(limit)
}
