package com.universaldocumentstudio.app.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.universaldocumentstudio.app.domain.settings.AppSettings
import com.universaldocumentstudio.app.domain.settings.SettingsRepository
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Preferences DataStore-backed [SettingsRepository].
 *
 * All settings live in one versioned JSON value because the schema is still small and evolving; one
 * atomic write keeps the set consistent, and the envelope allows a future migration to per-key
 * preferences. Writes run on [ioDispatcher]; reads are cold Flows from DataStore.
 *
 * A corrupt preferences file is replaced with empty preferences, which decodes to defaults rather
 * than blocking app start. Settings are not sensitive, so they are stored unencrypted.
 */
class DataStoreSettingsRepository(
    private val dataStore: DataStore<Preferences>,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : SettingsRepository {
    override val settings: Flow<AppSettings> = dataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { preferences -> SettingsCodec.decode(preferences[SettingsKeys.JSON]) }
        .distinctUntilChanged()

    override suspend fun update(transform: (AppSettings) -> AppSettings): AppSettings =
        withContext(ioDispatcher) {
            var updated: AppSettings? = null
            dataStore.edit { preferences ->
                val next = transform(SettingsCodec.decode(preferences[SettingsKeys.JSON]))
                preferences[SettingsKeys.JSON] = SettingsCodec.encode(next)
                updated = next
            }
            checkNotNull(updated) { "Settings update completed without a value" }
        }

    override suspend fun reset(): AppSettings = update { AppSettings.Default }

    companion object {
        const val FILE_NAME: String = "settings"

        fun create(context: Context): DataStoreSettingsRepository =
            DataStoreSettingsRepository(context.settingsDataStore)
    }
}

internal object SettingsKeys {
    val JSON = stringPreferencesKey("settings_json")
}

private val Context.settingsDataStore by preferencesDataStore(
    name = DataStoreSettingsRepository.FILE_NAME,
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)
