package com.universaldocumentstudio.app.ui.navigation

import androidx.compose.runtime.saveable.Saver

/**
 * Immutable state of the top-level navigation shell.
 *
 * The dashboard is the only root destination; every other top-level destination
 * returns to it with the system Back action.
 */
data class StudioNavigationState(
    val current: StudioDestination = StudioDestination.HOME,
) {
    val canNavigateBack: Boolean
        get() = current != StudioDestination.HOME

    fun select(destination: StudioDestination): StudioNavigationState =
        if (destination == current) this else copy(current = destination)

    fun navigateBack(): StudioNavigationState =
        if (canNavigateBack) copy(current = StudioDestination.HOME) else this
}

internal val StudioNavigationStateSaver: Saver<StudioNavigationState, String> = Saver(
    save = { state -> state.current.name },
    restore = { name ->
        StudioDestination.entries
            .firstOrNull { destination -> destination.name == name }
            ?.let { destination -> StudioNavigationState(destination) }
    },
)
