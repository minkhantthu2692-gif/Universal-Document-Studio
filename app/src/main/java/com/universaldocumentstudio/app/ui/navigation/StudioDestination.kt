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

    /**
     * Extraction review for one stored Document IR result, keyed by its document id. Review is a
     * sibling nested route under Documents, not a primary destination or editor content tab.
     */
    data class Review(val documentId: String) : DocumentsRoute {
        init {
            require(isValidReviewDocumentId(documentId)) { "documentId is not a valid review id" }
        }
    }
}

/** Nested route inside the Settings destination. */
sealed interface SettingsRoute {
    /** Implemented settings categories only. */
    data object Overview : SettingsRoute

    /** Appearance category hosted by the existing P6.1/P6.2 screen. */
    data object Appearance : SettingsRoute

    /** App UI language for English or Myanmar; document content stays independent. */
    data object Language : SettingsRoute

    /** Local font catalog, preview, coverage and import/removal controls. */
    data object Fonts : SettingsRoute

    /** Optional AI provider, key, model, routing and request-limit settings. */
    data object AiProviders : SettingsRoute

    /** App-private storage usage and default SAF export folder controls. */
    data object StorageFiles : SettingsRoute

    /** Regenerable app-cache inspection and selective clearing. */
    data object CacheManagement : SettingsRoute

    /** Local backup creation and validated restore of settings and project records. */
    data object BackupRestore : SettingsRoute
}

internal const val MAX_REVIEW_DOCUMENT_ID_LENGTH: Int = 100
private val REVIEW_DOCUMENT_ID = Regex("[A-Za-z0-9._-]+")

internal fun isValidReviewDocumentId(value: String): Boolean =
    value.length in 1..MAX_REVIEW_DOCUMENT_ID_LENGTH &&
        value != "." &&
        value != ".." &&
        REVIEW_DOCUMENT_ID.matches(value)
