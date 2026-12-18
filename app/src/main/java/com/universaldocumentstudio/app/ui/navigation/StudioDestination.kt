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

/**
 * In-memory sample editors that remain reachable from the Documents destination until the
 * unified document workspace exists (UI.5). They are explicitly labelled as samples.
 */
enum class SampleEditorKind(
    @get:StringRes val titleRes: Int,
) {
    TEXT(R.string.editor_title),
    TABLE(R.string.table_editor_title),
    IMAGE(R.string.image_editor_title),
}

/** Nested route inside the Documents destination. */
sealed interface DocumentsRoute {
    /** Documents library and import entry. */
    data object Library : DocumentsRoute

    /** Explicitly labelled in-memory sample editor. */
    data class SampleEditor(val kind: SampleEditorKind) : DocumentsRoute
}
