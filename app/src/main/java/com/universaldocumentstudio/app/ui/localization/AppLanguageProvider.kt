package com.universaldocumentstudio.app.ui.localization

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import com.universaldocumentstudio.app.domain.settings.LanguagePreference
import java.util.Locale

/** App UI languages that have an Android resource translation. */
enum class AppLanguage(val languageTag: String) {
    ENGLISH("en"),
    MYANMAR("my"),
}

/**
 * Resolves the locale for an explicit app language preference.
 *
 * Returns null for [LanguagePreference.SYSTEM] so the device locale stays in effect and the app
 * keeps the host activity configuration. Unsupported device languages fall back to the default
 * English resources.
 */
fun resolveLanguageLocale(preference: LanguagePreference): Locale? = when (preference) {
    LanguagePreference.SYSTEM -> null
    LanguagePreference.ENGLISH -> Locale.forLanguageTag(AppLanguage.ENGLISH.languageTag)
    LanguagePreference.MYANMAR -> Locale.forLanguageTag(AppLanguage.MYANMAR.languageTag)
}

/**
 * Provides app-localized Android string resources to Compose content for [preference].
 *
 * Only Compose string lookups are localized; document content, file data and host activity state
 * stay untouched, and both supported languages use left-to-right layout. A changed preference
 * recomposes content with the new resources, so no activity restart is needed. The host context
 * and configuration stay in place so window, theme and font-scale behavior is unchanged.
 */
@Composable
fun ProvideAppLanguage(
    preference: LanguagePreference,
    content: @Composable () -> Unit,
) {
    val locale = remember(preference) { resolveLanguageLocale(preference) }
    val baseContext = LocalContext.current
    val baseConfiguration = LocalConfiguration.current
    val localizedResources = remember(baseContext, baseConfiguration, locale) {
        locale?.let { resolvedLocale ->
            val configuration = Configuration(baseConfiguration).apply {
                setLocale(resolvedLocale)
                setLayoutDirection(resolvedLocale)
            }
            baseContext.createConfigurationContext(configuration).resources
        }
    }
    if (localizedResources == null) {
        content()
    } else {
        CompositionLocalProvider(
            LocalResources provides localizedResources,
            content = content,
        )
    }
}
