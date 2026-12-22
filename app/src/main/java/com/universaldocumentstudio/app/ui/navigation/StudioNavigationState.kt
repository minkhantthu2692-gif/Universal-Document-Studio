package com.universaldocumentstudio.app.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.runtime.saveable.Saver
import com.universaldocumentstudio.app.R

/**
 * Immutable state of the top-level navigation shell, its nested Documents route and its nested
 * Settings route.
 *
 * Home is the root destination. Back pops the innermost nested route first (Settings section ->
 * Settings overview, document workspace or other Documents flow -> Documents library) and then
 * returns to Home from any other primary destination.
 */
data class StudioNavigationState(
    val current: StudioDestination = StudioDestination.HOME,
    val documentsRoute: DocumentsRoute = DocumentsRoute.Library,
    val settingsRoute: SettingsRoute = SettingsRoute.Overview,
) {
    val canNavigateBack: Boolean
        get() = current != StudioDestination.HOME ||
            documentsRoute != DocumentsRoute.Library ||
            settingsRoute != SettingsRoute.Overview

    val isDocumentWorkspace: Boolean
        get() = current == StudioDestination.DOCUMENTS &&
            documentsRoute == DocumentsRoute.Workspace

    /** True for any focused Documents flow that replaces the library and primary navigation. */
    val isNestedDocumentsRoute: Boolean
        get() = current == StudioDestination.DOCUMENTS &&
            documentsRoute != DocumentsRoute.Library

    /** True for a dedicated Settings section screen hosted under the Settings destination. */
    val isNestedSettingsRoute: Boolean
        get() = current == StudioDestination.SETTINGS &&
            settingsRoute != SettingsRoute.Overview

    /** True when the shell top bar should show a Back arrow for a nested route. */
    val showsBackArrow: Boolean
        get() = isNestedDocumentsRoute || isNestedSettingsRoute

    fun select(destination: StudioDestination): StudioNavigationState =
        if (
            destination == current &&
            documentsRoute == DocumentsRoute.Library &&
            settingsRoute == SettingsRoute.Overview
        ) {
            this
        } else {
            copy(
                current = destination,
                documentsRoute = DocumentsRoute.Library,
                settingsRoute = SettingsRoute.Overview,
            )
        }

    fun openWorkspace(): StudioNavigationState =
        copy(
            current = StudioDestination.DOCUMENTS,
            documentsRoute = DocumentsRoute.Workspace,
            settingsRoute = SettingsRoute.Overview,
        )

    fun openExtraction(): StudioNavigationState =
        copy(
            current = StudioDestination.DOCUMENTS,
            documentsRoute = DocumentsRoute.Extraction,
            settingsRoute = SettingsRoute.Overview,
        )

    fun openReview(documentId: String): StudioNavigationState =
        copy(
            current = StudioDestination.DOCUMENTS,
            documentsRoute = DocumentsRoute.Review(documentId),
            settingsRoute = SettingsRoute.Overview,
        )

    fun openAppearanceSettings(): StudioNavigationState =
        copy(
            current = StudioDestination.SETTINGS,
            documentsRoute = DocumentsRoute.Library,
            settingsRoute = SettingsRoute.Appearance,
        )

    fun openFontsSettings(): StudioNavigationState =
        copy(
            current = StudioDestination.SETTINGS,
            documentsRoute = DocumentsRoute.Library,
            settingsRoute = SettingsRoute.Fonts,
        )

    fun openLanguageSettings(): StudioNavigationState =
        copy(
            current = StudioDestination.SETTINGS,
            documentsRoute = DocumentsRoute.Library,
            settingsRoute = SettingsRoute.Language,
        )

    fun openAiProviderSettings(): StudioNavigationState =
        copy(
            current = StudioDestination.SETTINGS,
            documentsRoute = DocumentsRoute.Library,
            settingsRoute = SettingsRoute.AiProviders,
        )

    fun openStorageFilesSettings(): StudioNavigationState =
        copy(
            current = StudioDestination.SETTINGS,
            documentsRoute = DocumentsRoute.Library,
            settingsRoute = SettingsRoute.StorageFiles,
        )

    fun openBackupRestoreSettings(): StudioNavigationState =
        copy(
            current = StudioDestination.SETTINGS,
            documentsRoute = DocumentsRoute.Library,
            settingsRoute = SettingsRoute.BackupRestore,
        )

    fun openCacheManagementSettings(): StudioNavigationState =
        copy(
            current = StudioDestination.SETTINGS,
            documentsRoute = DocumentsRoute.Library,
            settingsRoute = SettingsRoute.CacheManagement,
        )

    fun navigateBack(): StudioNavigationState = when {
        current == StudioDestination.DOCUMENTS && documentsRoute != DocumentsRoute.Library ->
            copy(documentsRoute = DocumentsRoute.Library)

        current == StudioDestination.SETTINGS && settingsRoute != SettingsRoute.Overview ->
            copy(settingsRoute = SettingsRoute.Overview)

        current != StudioDestination.HOME ->
            copy(
                current = StudioDestination.HOME,
                documentsRoute = DocumentsRoute.Library,
                settingsRoute = SettingsRoute.Overview,
            )

        else -> this
    }

    /** Stable key used to preserve saveable state per destination and nested route. */
    fun contentKey(): String = when {
        current == StudioDestination.SETTINGS && settingsRoute != SettingsRoute.Overview ->
            when (settingsRoute) {
                SettingsRoute.Appearance -> "${current.name}:Appearance"
                SettingsRoute.Language -> "${current.name}:Language"
                SettingsRoute.Fonts -> "${current.name}:Fonts"
                SettingsRoute.AiProviders -> "${current.name}:AiProviders"
                SettingsRoute.StorageFiles -> "${current.name}:StorageFiles"
                SettingsRoute.CacheManagement -> "${current.name}:CacheManagement"
                SettingsRoute.BackupRestore -> "${current.name}:BackupRestore"
                SettingsRoute.Overview -> current.name
            }

        else -> when (val route = documentsRoute) {
            DocumentsRoute.Library -> current.name
            DocumentsRoute.Workspace -> "${current.name}:WORKSPACE"
            DocumentsRoute.Extraction -> "${current.name}:EXTRACTION"
            is DocumentsRoute.Review -> "${current.name}:REVIEW:${route.documentId}"
        }
    }

    @StringRes
    fun titleRes(): Int = when {
        current == StudioDestination.SETTINGS -> R.string.settings_title
        else -> when (documentsRoute) {
            DocumentsRoute.Library -> current.titleRes
            DocumentsRoute.Workspace -> R.string.workspace_title
            DocumentsRoute.Extraction -> R.string.extraction_title
            is DocumentsRoute.Review -> R.string.review_title
        }
    }
}

private const val ROUTE_SEPARATOR = "|"
private const val ROUTE_LIBRARY = "LIBRARY"
private const val ROUTE_WORKSPACE = "WORKSPACE"
private const val ROUTE_EXTRACTION = "EXTRACTION"
private const val ROUTE_REVIEW_PREFIX = "REVIEW:"
private const val SETTINGS_ROUTE_APPEARANCE = "SETTINGS_APPEARANCE"
private const val SETTINGS_ROUTE_LANGUAGE = "SETTINGS_LANGUAGE"
private const val SETTINGS_ROUTE_FONTS = "SETTINGS_FONTS"
private const val SETTINGS_ROUTE_AI_PROVIDERS = "SETTINGS_AI_PROVIDERS"
private const val SETTINGS_ROUTE_STORAGE_FILES = "SETTINGS_STORAGE_FILES"
private const val SETTINGS_ROUTE_CACHE_MANAGEMENT = "SETTINGS_CACHE_MANAGEMENT"
private const val SETTINGS_ROUTE_BACKUP_RESTORE = "SETTINGS_BACKUP_RESTORE"

internal fun StudioNavigationState.encode(): String {
    if (current == StudioDestination.SETTINGS && settingsRoute != SettingsRoute.Overview) {
        val settingsSegment = when (settingsRoute) {
            SettingsRoute.Overview -> error("not reachable")
            SettingsRoute.Appearance -> SETTINGS_ROUTE_APPEARANCE
            SettingsRoute.Language -> SETTINGS_ROUTE_LANGUAGE
            SettingsRoute.Fonts -> SETTINGS_ROUTE_FONTS
            SettingsRoute.AiProviders -> SETTINGS_ROUTE_AI_PROVIDERS
            SettingsRoute.StorageFiles -> SETTINGS_ROUTE_STORAGE_FILES
            SettingsRoute.CacheManagement -> SETTINGS_ROUTE_CACHE_MANAGEMENT
            SettingsRoute.BackupRestore -> SETTINGS_ROUTE_BACKUP_RESTORE
        }
        return "${current.name}$ROUTE_SEPARATOR$settingsSegment"
    }
    val route = when (val documentsRoute = documentsRoute) {
        DocumentsRoute.Library -> ROUTE_LIBRARY
        DocumentsRoute.Workspace -> ROUTE_WORKSPACE
        DocumentsRoute.Extraction -> ROUTE_EXTRACTION
        is DocumentsRoute.Review -> "$ROUTE_REVIEW_PREFIX${documentsRoute.documentId}"
    }
    return "${current.name}$ROUTE_SEPARATOR$route"
}

internal fun decodeStudioNavigationState(encoded: String): StudioNavigationState? {
    val parts = encoded.split(ROUTE_SEPARATOR)
    if (parts.size != 2) return null
    val destination = StudioDestination.entries
        .firstOrNull { it.name == parts[0] }
        ?: return null
    if (
        parts[1] == SETTINGS_ROUTE_APPEARANCE ||
        parts[1] == SETTINGS_ROUTE_LANGUAGE ||
        parts[1] == SETTINGS_ROUTE_FONTS ||
        parts[1] == SETTINGS_ROUTE_AI_PROVIDERS ||
        parts[1] == SETTINGS_ROUTE_STORAGE_FILES ||
        parts[1] == SETTINGS_ROUTE_CACHE_MANAGEMENT ||
        parts[1] == SETTINGS_ROUTE_BACKUP_RESTORE
    ) {
        if (destination != StudioDestination.SETTINGS) return null
        val settingsRoute = when (parts[1]) {
            SETTINGS_ROUTE_APPEARANCE -> SettingsRoute.Appearance
            SETTINGS_ROUTE_LANGUAGE -> SettingsRoute.Language
            SETTINGS_ROUTE_FONTS -> SettingsRoute.Fonts
            SETTINGS_ROUTE_AI_PROVIDERS -> SettingsRoute.AiProviders
            SETTINGS_ROUTE_STORAGE_FILES -> SettingsRoute.StorageFiles
            SETTINGS_ROUTE_CACHE_MANAGEMENT -> SettingsRoute.CacheManagement
            else -> SettingsRoute.BackupRestore
        }
        return StudioNavigationState(
            current = StudioDestination.SETTINGS,
            documentsRoute = DocumentsRoute.Library,
            settingsRoute = settingsRoute,
        )
    }
    val route = when {
        parts[1] == ROUTE_LIBRARY -> DocumentsRoute.Library
        parts[1] == ROUTE_WORKSPACE -> DocumentsRoute.Workspace
        parts[1] == ROUTE_EXTRACTION -> DocumentsRoute.Extraction
        parts[1].startsWith(ROUTE_REVIEW_PREFIX) -> {
            val documentId = parts[1].removePrefix(ROUTE_REVIEW_PREFIX)
            if (!isValidReviewDocumentId(documentId)) return null
            DocumentsRoute.Review(documentId)
        }

        else -> return null
    }
    if (destination != StudioDestination.DOCUMENTS && route != DocumentsRoute.Library) return null
    return StudioNavigationState(
        current = destination,
        documentsRoute = route,
        settingsRoute = SettingsRoute.Overview,
    )
}

internal val StudioNavigationStateSaver: Saver<StudioNavigationState, String> = Saver(
    save = { state -> state.encode() },
    restore = { encoded -> decodeStudioNavigationState(encoded) },
)
