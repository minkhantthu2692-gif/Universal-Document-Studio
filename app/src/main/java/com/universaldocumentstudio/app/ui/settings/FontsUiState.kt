package com.universaldocumentstudio.app.ui.settings

import com.universaldocumentstudio.app.domain.fonts.FontDescriptor
import com.universaldocumentstudio.app.domain.fonts.FontLimits
import com.universaldocumentstudio.app.domain.fonts.FontSource

sealed interface FontsNotice {
    data class Imported(val displayName: String) : FontsNotice

    data class AlreadyImported(val displayName: String) : FontsNotice

    data class Removed(val displayName: String) : FontsNotice
}

enum class FontsMessage {
    IMPORT_EMPTY,
    IMPORT_TOO_LARGE,
    IMPORT_UNSUPPORTED_FORMAT,
    IMPORT_INVALID_FONT,
    IMPORT_LIMIT,
    IMPORT_UNREADABLE,
    IMPORT_STORAGE,
    REMOVE_NOT_REMOVABLE,
    REMOVE_STORAGE,
}

data class FontsUiState(
    val isLoading: Boolean = true,
    val loadFailed: Boolean = false,
    val fonts: List<FontDescriptor> = emptyList(),
    val systemFontsAvailable: Boolean = true,
    val skippedImportedFiles: Int = 0,
    val selectedFontId: String? = null,
    val isImporting: Boolean = false,
    val isRemoving: Boolean = false,
    val pendingRemoval: FontDescriptor? = null,
    val notice: FontsNotice? = null,
    val message: FontsMessage? = null,
) {
    val selectedFont: FontDescriptor?
        get() = fonts.firstOrNull { it.id == selectedFontId } ?: fonts.firstOrNull()

    val builtInFonts: List<FontDescriptor>
        get() = fonts.filter { it.source == FontSource.BUILT_IN }

    val systemFonts: List<FontDescriptor>
        get() = fonts.filter { it.source == FontSource.SYSTEM }

    val importedFonts: List<FontDescriptor>
        get() = fonts.filter { it.source == FontSource.IMPORTED }

    val importLimitReached: Boolean
        get() = importedFonts.size >= FontLimits.MAX_IMPORTED_FONTS

    val canImport: Boolean
        get() = !isLoading &&
            !loadFailed &&
            !isImporting &&
            !isRemoving &&
            !importLimitReached

    val canSelect: Boolean
        get() = !isLoading && !loadFailed && fonts.isNotEmpty()

    val canRequestRemove: Boolean
        get() = !isLoading && !loadFailed && !isImporting && !isRemoving

    val canDismissRemoval: Boolean
        get() = !isRemoving
}
