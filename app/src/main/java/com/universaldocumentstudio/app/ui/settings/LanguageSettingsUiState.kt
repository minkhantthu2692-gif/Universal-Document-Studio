package com.universaldocumentstudio.app.ui.settings

import com.universaldocumentstudio.app.domain.settings.LanguagePreference

/**
 * State of the app language section.
 *
 * [selectedLanguage] mirrors the persisted preference; a choice is saved immediately and applies
 * to app screens without a restart. Document content is never changed by this setting.
 */
data class LanguageSettingsUiState(
    val isLoading: Boolean = true,
    val loadFailed: Boolean = false,
    val selectedLanguage: LanguagePreference = LanguagePreference.SYSTEM,
    val isSaving: Boolean = false,
    val saveFailed: Boolean = false,
) {
    val canChoose: Boolean
        get() = !isLoading && !loadFailed && !isSaving
}
