package com.universaldocumentstudio.app.domain.settings

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Theme preference as stored; the UI resolves it against the system setting. */
@Serializable
enum class ThemePreference {
    @SerialName("system")
    SYSTEM,

    @SerialName("light")
    LIGHT,

    @SerialName("dark")
    DARK,
}

/** Supported launcher icon variants backed by adaptive and monochrome resources. */
@Serializable
enum class AppIconVariant {
    @SerialName("studio")
    STUDIO,

    @SerialName("midnight")
    MIDNIGHT,

    @SerialName("paper")
    PAPER,
}

/** Material shape profile (tokenized; the exact corner sizes stay in the theme layer). */
@Serializable
enum class ShapePreference {
    @SerialName("balanced")
    BALANCED,

    @SerialName("rounded")
    ROUNDED,

    @SerialName("expressive")
    EXPRESSIVE,
}

/** Motion preference; [SYSTEM] follows the platform animator setting. */
@Serializable
enum class MotionPreference {
    @SerialName("system")
    SYSTEM,

    @SerialName("reduced")
    REDUCED,

    @SerialName("expressive")
    EXPRESSIVE,
}

/** App UI language; [SYSTEM] follows the device language. Document content is unaffected. */
@Serializable
enum class LanguagePreference {
    @SerialName("system")
    SYSTEM,

    @SerialName("english")
    ENGLISH,

    @SerialName("myanmar")
    MYANMAR,
}

/**
 * Persisted, user-owned application settings.
 *
 * Defaults match the behaviour of the current app: system theme with dynamic color where available,
 * balanced shapes, the studio launcher icon, system motion, no sound effects, standard haptics and
 * notifications off until the user opts in. No document content, credentials or file paths belong
 * here.
 *
 * Sound, haptics and notification preferences are persisted ahead of the features that will honour
 * them; no settings screen exposes them yet, so they cannot mislead a user today. Custom and
 * pure-color palettes are deliberately absent until the palette system exists.
 */
@Serializable
data class AppSettings(
    val themeMode: ThemePreference = ThemePreference.SYSTEM,
    val appIconVariant: AppIconVariant = AppIconVariant.STUDIO,
    val dynamicColorEnabled: Boolean = true,
    val shapeProfile: ShapePreference = ShapePreference.BALANCED,
    val motionProfile: MotionPreference = MotionPreference.SYSTEM,
    val language: LanguagePreference = LanguagePreference.SYSTEM,
    val soundEffectsEnabled: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val notificationsEnabled: Boolean = false,
) {
    companion object {
        val Default: AppSettings = AppSettings()
    }
}
