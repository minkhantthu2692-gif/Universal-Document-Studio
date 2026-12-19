package com.universaldocumentstudio.app.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.universaldocumentstudio.app.R

/**
 * Top-level destinations of the production navigation shell.
 *
 * Primary navigation is limited to Home, Documents, Projects and Settings (ADR-0044). Content
 * types such as text, table and image editors live inside the Documents workspace, not as
 * top-level destinations.
 */
enum class StudioDestination(
    @get:StringRes val labelRes: Int,
    @get:StringRes val titleRes: Int,
    @get:DrawableRes val iconRes: Int,
) {
    HOME(
        labelRes = R.string.nav_home,
        titleRes = R.string.app_name,
        iconRes = R.drawable.ic_nav_home,
    ),
    DOCUMENTS(
        labelRes = R.string.nav_documents,
        titleRes = R.string.intake_title,
        iconRes = R.drawable.ic_nav_documents,
    ),
    PROJECTS(
        labelRes = R.string.nav_projects,
        titleRes = R.string.projects_title,
        iconRes = R.drawable.ic_nav_projects,
    ),
    SETTINGS(
        labelRes = R.string.nav_settings,
        titleRes = R.string.settings_title,
        iconRes = R.drawable.ic_nav_settings,
    ),
}

/** Nested route inside the Documents destination. */
sealed interface DocumentsRoute {
    /** Documents library and import entry. */
    data object Library : DocumentsRoute

    /**
     * Unified document workspace. UI.5 hosts the in-memory sample content types here; a real
     * document id/route argument is added only when document loading exists.
     */
    data object Workspace : DocumentsRoute

    /**
     * Source selection, extraction configuration and persisted extraction status for imported
     * documents.
     */
    data object Extraction : DocumentsRoute
}
