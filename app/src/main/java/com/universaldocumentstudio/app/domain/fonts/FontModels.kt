package com.universaldocumentstudio.app.domain.fonts

object FontLimits {
    const val MAX_IMPORTED_FONTS = 32
    const val MAX_FONT_BYTES = 16 * 1024 * 1024
}

enum class FontSource {
    BUILT_IN,
    SYSTEM,
    IMPORTED,
}

enum class FontFormat {
    TTF,
    OTF,
    UNKNOWN,
}

enum class FontCoverage {
    SUPPORTED,
    MISSING,
    UNKNOWN,
}

enum class FontEmbeddingPermission {
    PERMITTED,
    RESTRICTED,
    UNKNOWN,
}

data class FontLicense(
    val name: String,
    val url: String? = null,
) {
    init {
        require(name.isNotBlank() && name.length <= MAX_LICENSE_NAME_LENGTH) {
            "license name must be non-blank and bounded"
        }
        require(url == null || url.length <= MAX_LICENSE_URL_LENGTH) {
            "license url must be bounded"
        }
    }

    private companion object {
        const val MAX_LICENSE_NAME_LENGTH = 600
        const val MAX_LICENSE_URL_LENGTH = 2_048
    }
}

data class FontDescriptor(
    val id: String,
    val displayName: String,
    val familyName: String? = null,
    val styleName: String? = null,
    val version: String? = null,
    val manufacturer: String? = null,
    val designer: String? = null,
    val source: FontSource,
    val format: FontFormat,
    val weight: Int? = null,
    val italic: Boolean? = null,
    val latinCoverage: FontCoverage = FontCoverage.UNKNOWN,
    val myanmarCoverage: FontCoverage = FontCoverage.UNKNOWN,
    val license: FontLicense? = null,
    val embeddingPermission: FontEmbeddingPermission = FontEmbeddingPermission.UNKNOWN,
    val canRemove: Boolean = false,
) {
    init {
        require(id.isNotBlank() && id.length <= MAX_FONT_ID_LENGTH) { "font id must be bounded" }
        require(displayName.isNotBlank() && displayName.length <= MAX_DISPLAY_NAME_LENGTH) {
            "font display name must be bounded"
        }
        require(familyName == null || familyName.length <= MAX_FIELD_LENGTH) {
            "family name must be bounded"
        }
        require(styleName == null || styleName.length <= MAX_FIELD_LENGTH) {
            "style name must be bounded"
        }
        require(weight == null || weight in MIN_FONT_WEIGHT..MAX_FONT_WEIGHT) {
            "weight must be a valid OpenType weight"
        }
        require(!canRemove || source == FontSource.IMPORTED) {
            "only imported fonts can be removed"
        }
    }

    val isMissingAnyDeclaredScript: Boolean
        get() = latinCoverage == FontCoverage.MISSING || myanmarCoverage == FontCoverage.MISSING

    val hasUnknownCoverage: Boolean
        get() = latinCoverage == FontCoverage.UNKNOWN || myanmarCoverage == FontCoverage.UNKNOWN

    val embeddingPermitted: Boolean
        get() = embeddingPermission == FontEmbeddingPermission.PERMITTED

    companion object {
        const val MIN_FONT_WEIGHT = 1
        const val MAX_FONT_WEIGHT = 1_000
        const val MAX_FONT_ID_LENGTH = 160
        const val MAX_DISPLAY_NAME_LENGTH = 200
        const val MAX_FIELD_LENGTH = 200
    }
}

object BuiltInPlatformFonts {
    const val SANS_SERIF_FAMILY = "sans-serif"
    const val SERIF_FAMILY = "serif"
    const val MONOSPACE_FAMILY = "monospace"
    const val SANS_SERIF_ID = "builtin:sans-serif"
    const val SERIF_ID = "builtin:serif"
    const val MONOSPACE_ID = "builtin:monospace"

    val all: List<FontDescriptor> = listOf(
        builtIn(
            id = SANS_SERIF_ID,
            displayName = "Sans Serif",
            familyName = SANS_SERIF_FAMILY,
            styleName = "Regular",
        ),
        builtIn(
            id = SERIF_ID,
            displayName = "Serif",
            familyName = SERIF_FAMILY,
            styleName = "Regular",
        ),
        builtIn(
            id = MONOSPACE_ID,
            displayName = "Monospace",
            familyName = MONOSPACE_FAMILY,
            styleName = "Regular",
        ),
    )

    private fun builtIn(
        id: String,
        displayName: String,
        familyName: String,
        styleName: String,
    ): FontDescriptor = FontDescriptor(
        id = id,
        displayName = displayName,
        familyName = familyName,
        styleName = styleName,
        source = FontSource.BUILT_IN,
        format = FontFormat.UNKNOWN,
        weight = 400,
        italic = false,
        latinCoverage = FontCoverage.UNKNOWN,
        myanmarCoverage = FontCoverage.UNKNOWN,
        license = null,
        embeddingPermission = FontEmbeddingPermission.RESTRICTED,
        canRemove = false,
    )
}

data class FontCatalogSnapshot(
    val fonts: List<FontDescriptor>,
    val systemFontsAvailable: Boolean,
    val skippedImportedFiles: Int = 0,
) {
    init {
        require(skippedImportedFiles >= 0) { "skippedImportedFiles must not be negative" }
    }

    val importedFonts: List<FontDescriptor>
        get() = fonts.filter { it.source == FontSource.IMPORTED }
}

sealed interface FontCatalogResult {
    data class Success(val snapshot: FontCatalogSnapshot) : FontCatalogResult

    data class Failure(
        val reason: FontCatalogFailureReason = FontCatalogFailureReason.UNAVAILABLE,
    ) : FontCatalogResult
}

enum class FontCatalogFailureReason {
    UNAVAILABLE,
}

enum class FontImportFailureReason {
    EMPTY_FILE,
    TOO_LARGE,
    UNSUPPORTED_FORMAT,
    INVALID_FONT,
    LIMIT_REACHED,
    UNREADABLE,
    STORAGE_ERROR,
}

sealed interface FontImportResult {
    data class Success(
        val font: FontDescriptor,
        val alreadyImported: Boolean,
    ) : FontImportResult

    data class Failure(val reason: FontImportFailureReason) : FontImportResult
}

enum class FontRemoveFailureReason {
    NOT_REMOVABLE,
    STORAGE_ERROR,
}

sealed interface FontRemoveResult {
    data object Success : FontRemoveResult

    data class Failure(val reason: FontRemoveFailureReason) : FontRemoveResult
}

interface FontCatalog {
    suspend fun list(): FontCatalogResult

    suspend fun importFont(uri: String): FontImportResult

    suspend fun removeFont(fontId: String): FontRemoveResult
}
