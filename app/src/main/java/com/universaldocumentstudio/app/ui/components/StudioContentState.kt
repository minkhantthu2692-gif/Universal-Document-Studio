package com.universaldocumentstudio.app.ui.components

enum class StudioContentState {
    LOADING,
    ERROR,
    EMPTY,
    CONTENT,
}

fun resolveStudioContentState(
    isLoading: Boolean,
    loadFailed: Boolean,
    isEmpty: Boolean,
): StudioContentState = when {
    isLoading -> StudioContentState.LOADING
    loadFailed -> StudioContentState.ERROR
    isEmpty -> StudioContentState.EMPTY
    else -> StudioContentState.CONTENT
}
