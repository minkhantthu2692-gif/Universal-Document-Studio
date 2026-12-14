package com.universaldocumentstudio.app.domain.settings

import kotlinx.coroutines.flow.Flow

/**
 * Persistence boundary for user settings.
 *
 * The contract has no Android, DataStore or serialization types so the backing store can change
 * without touching callers. Implementations must emit [AppSettings.Default] for missing or
 * unreadable data instead of failing, and must apply updates atomically.
 */
interface SettingsRepository {
    /** The current settings, re-emitted whenever they change. */
    val settings: Flow<AppSettings>

    /**
     * Atomically derives new settings from the current value and persists them.
     *
     * [transform] runs inside the storage transaction, so it must be quick, pure and free of
     * suspending work. A throwing transform leaves the stored settings untouched.
     *
     * @return the persisted settings.
     */
    suspend fun update(transform: (AppSettings) -> AppSettings): AppSettings

    /** Restores every setting to its default and returns them. */
    suspend fun reset(): AppSettings
}
