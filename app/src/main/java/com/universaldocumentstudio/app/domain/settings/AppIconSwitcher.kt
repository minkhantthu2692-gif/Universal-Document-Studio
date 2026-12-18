package com.universaldocumentstudio.app.domain.settings

/**
 * Applies a launcher icon variant using the platform launcher entries available to the app.
 *
 * Launchers are allowed to cache or ignore icon updates, so callers must persist the user's
 * preference separately and report a failed or delayed launcher refresh honestly.
 */
interface AppIconSwitcher {
    suspend fun apply(variant: AppIconVariant): AppIconSwitchResult
}

sealed interface AppIconSwitchResult {
    data object Success : AppIconSwitchResult

    data class Failure(val reason: AppIconSwitchFailureReason) : AppIconSwitchResult
}

enum class AppIconSwitchFailureReason {
    DENIED,
    FAILED,
    ROLLBACK_FAILED,
}
