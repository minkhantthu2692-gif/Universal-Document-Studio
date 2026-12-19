package com.universaldocumentstudio.app.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.runtime.saveable.Saver
import com.universaldocumentstudio.app.R

/**
 * Immutable state of the top-level navigation shell and its nested Documents route.
 *
 * Home is the root destination. Back pops the innermost nested route first (document workspace ->
 * Documents library) and then returns to Home from any other primary destination.
 */
data class StudioNavigationState(
    val current: StudioDestination = StudioDestination.HOME,
    val documentsRoute: DocumentsRoute = DocumentsRoute.Library,
) {
    val canNavigateBack: Boolean
        get() = current != StudioDestination.HOME || documentsRoute != DocumentsRoute.Library

    val isDocumentWorkspace: Boolean
        get() = current == StudioDestination.DOCUMENTS &&
            documentsRoute == DocumentsRoute.Workspace

    /** True for any focused Documents flow that replaces the library and primary navigation. */
    val isNestedDocumentsRoute: Boolean
        get() = current == StudioDestination.DOCUMENTS &&
            documentsRoute != DocumentsRoute.Library

    fun select(destination: StudioDestination): StudioNavigationState =
        if (destination == current && documentsRoute == DocumentsRoute.Library) {
            this
        } else {
            copy(current = destination, documentsRoute = DocumentsRoute.Library)
        }

    fun openWorkspace(): StudioNavigationState =
        copy(
            current = StudioDestination.DOCUMENTS,
            documentsRoute = DocumentsRoute.Workspace,
        )

    fun openExtraction(): StudioNavigationState =
        copy(
            current = StudioDestination.DOCUMENTS,
            documentsRoute = DocumentsRoute.Extraction,
        )

    fun openReview(documentId: String): StudioNavigationState =
        copy(
            current = StudioDestination.DOCUMENTS,
            documentsRoute = DocumentsRoute.Review(documentId),
        )

    fun navigateBack(): StudioNavigationState = when {
        current == StudioDestination.DOCUMENTS && documentsRoute != DocumentsRoute.Library ->
            copy(documentsRoute = DocumentsRoute.Library)

        current != StudioDestination.HOME ->
            copy(current = StudioDestination.HOME, documentsRoute = DocumentsRoute.Library)

        else -> this
    }

    /** Stable key used to preserve saveable state per destination and nested route. */
    fun contentKey(): String = when (val route = documentsRoute) {
        DocumentsRoute.Library -> current.name
        DocumentsRoute.Workspace -> "${current.name}:WORKSPACE"
        DocumentsRoute.Extraction -> "${current.name}:EXTRACTION"
        is DocumentsRoute.Review -> "${current.name}:REVIEW:${route.documentId}"
    }

    @StringRes
    fun titleRes(): Int = when (documentsRoute) {
        DocumentsRoute.Library -> current.titleRes
        DocumentsRoute.Workspace -> R.string.workspace_title
        DocumentsRoute.Extraction -> R.string.extraction_title
        is DocumentsRoute.Review -> R.string.review_title
    }
}

private const val ROUTE_SEPARATOR = "|"
private const val ROUTE_LIBRARY = "LIBRARY"
private const val ROUTE_WORKSPACE = "WORKSPACE"
private const val ROUTE_EXTRACTION = "EXTRACTION"
private const val ROUTE_REVIEW_PREFIX = "REVIEW:"

internal fun StudioNavigationState.encode(): String {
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
    return StudioNavigationState(current = destination, documentsRoute = route)
}

internal val StudioNavigationStateSaver: Saver<StudioNavigationState, String> = Saver(
    save = { state -> state.encode() },
    restore = { encoded -> decodeStudioNavigationState(encoded) },
)
