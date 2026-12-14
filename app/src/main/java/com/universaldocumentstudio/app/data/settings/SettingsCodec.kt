package com.universaldocumentstudio.app.data.settings

import com.universaldocumentstudio.app.domain.settings.AppSettings
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Versioned JSON envelope stored under one DataStore key.
 *
 * The envelope keeps the schema version next to the payload so a later change can migrate instead of
 * guessing. Unknown JSON fields are ignored for forward compatibility; unknown enum values, malformed
 * JSON and unsupported versions fall back to [AppSettings.Default] rather than crashing the app.
 */
@Serializable
internal data class SettingsEnvelope(
    val version: Int = SettingsCodec.CURRENT_VERSION,
    val settings: AppSettings = AppSettings.Default,
)

internal object SettingsCodec {
    const val CURRENT_VERSION: Int = 1

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    fun encode(settings: AppSettings): String =
        json.encodeToString(SettingsEnvelope.serializer(), SettingsEnvelope(settings = settings))

    fun decode(raw: String?): AppSettings {
        if (raw.isNullOrBlank()) return AppSettings.Default
        return runCatching {
            val envelope = json.decodeFromString(SettingsEnvelope.serializer(), raw)
            if (envelope.version == CURRENT_VERSION) envelope.settings else AppSettings.Default
        }.getOrDefault(AppSettings.Default)
    }
}
