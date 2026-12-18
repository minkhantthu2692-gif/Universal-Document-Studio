package com.universaldocumentstudio.app.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.runtime.saveable.Saver

/**
 * Immutable state of the top-level navigation shell and its nested Documents route.
 *
 * Home is the root destination. Back pops the innermost nested route first (sample editor ->
 * Documents library) and then returns to Home from any other primary destination.
 */
data class StudioNavigationState(
    val current: StudioDestination = StudioDestination.HOME,
    val documentsRoute: DocumentsRoute = DocumentsRoute.Library,
) {
    val canNavigateBack: Boolean
        get() = current != StudioDestination.HOME || documentsRoute != DocumentsRoute.Library

    fun select(destination: StudioDestination): StudioNavigationState =
        if (destination == current && documentsRoute == DocumentsRoute.Library) {
            this
        } else {
            copy(current = destination, documentsRoute = DocumentsRoute.Library)
        }

    fun openSampleEditor(kind: SampleEditorKind): StudioNavigationState =
        copy(
            current = StudioDestination.DOCUMENTS,
            documentsRoute = DocumentsRoute.SampleEditor(kind),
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
        is DocumentsRoute.SampleEditor -> "${current.name}:${route.kind.name}"
    }

    @StringRes
    fun titleRes(): Int = when (val route = documentsRoute) {
        DocumentsRoute.Library -> current.titleRes
        is DocumentsRoute.SampleEditor -> route.kind.titleRes
    }
}

private const val ROUTE_SEPARATOR = "|"
private const val ROUTE_LIBRARY = "LIBRARY"
private const val ROUTE_SAMPLE_PREFIX = "SAMPLE_"

internal fun StudioNavigationState.encode(): String {
    val route = when (val currentRoute = documentsRoute) {
        DocumentsRoute.Library -> ROUTE_LIBRARY
        is DocumentsRoute.SampleEditor -> "$ROUTE_SAMPLE_PREFIX${currentRoute.kind.name}"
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
        parts[1].startsWith(ROUTE_SAMPLE_PREFIX) -> {
            val kindName = parts[1].removePrefix(ROUTE_SAMPLE_PREFIX)
            val kind = SampleEditorKind.entries.firstOrNull { it.name == kindName } ?: return null
            DocumentsRoute.SampleEditor(kind)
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
