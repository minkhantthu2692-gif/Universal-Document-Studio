package com.universaldocumentstudio.app.domain.ocr

import java.io.File
import kotlinx.serialization.Serializable

/**
 * A language/script pair that an OCR language pack recognizes.
 *
 * [languageTag] is a compact BCP-47 tag such as `my` or `en`; [script] is an ISO 15924 code such as
 * `Mymr` or `Latn`. Display names are resolved from Android resources by the UI layer, never stored
 * here.
 */
@Serializable
data class OcrLanguage(
    val languageTag: String,
    val script: String,
) {
    init {
        require(languageTag.isNotBlank()) { "languageTag must not be blank" }
        require(script.isNotBlank()) { "script must not be blank" }
    }
}

/** Stable identifier of the OCR engine a pack is built for, for example `tesseract`. */
@Serializable
data class OcrEngineId(val value: String) {
    init {
        require(value.isNotBlank()) { "engine id must not be blank" }
    }
}

/** Stable, filesystem-safe identifier of one language pack, for example `tesseract-mya`. */
@Serializable
data class OcrPackId(val value: String) {
    init {
        require(value.isNotBlank()) { "pack id must not be blank" }
        require(PACK_ID_PATTERN.matches(value)) { "pack id contains unsupported characters" }
    }
}

/** A validated lowercase SHA-256 digest of a pack payload. */
@Serializable
data class OcrPackChecksum(val sha256: String) {
    init {
        require(SHA256_PATTERN.matches(sha256)) {
            "sha256 must be 64 lowercase hexadecimal characters"
        }
    }

    companion object {
        /** Normalizes [sha256] to lowercase and validates it. */
        fun of(sha256: String): OcrPackChecksum = OcrPackChecksum(sha256.trim().lowercase())
    }
}

/** Where a pack payload came from and under which license it may be shipped. */
@Serializable
data class OcrPackSource(
    val origin: String,
    val licenseName: String,
    val licenseUrl: String? = null,
) {
    init {
        require(origin.isNotBlank()) { "origin must not be blank" }
        require(licenseName.isNotBlank()) { "licenseName must not be blank" }
    }
}

/**
 * Immutable metadata describing one OCR language pack.
 *
 * A manifest is supplied together with the payload bytes and is never trusted on its own: install
 * re-hashes the payload and rejects any mismatch. [minAppVersionCode] guards against a pack that
 * requires a newer build than the one running.
 */
@Serializable
data class OcrLanguagePackManifest(
    val packId: OcrPackId,
    val language: OcrLanguage,
    val engine: OcrEngineId,
    val versionCode: Long,
    val versionLabel: String,
    val byteSize: Long,
    val checksum: OcrPackChecksum,
    val source: OcrPackSource,
    val minAppVersionCode: Long,
) {
    init {
        require(versionCode > 0) { "versionCode must be positive" }
        require(versionLabel.isNotBlank()) { "versionLabel must not be blank" }
        require(byteSize > 0) { "byteSize must be positive" }
        require(minAppVersionCode >= 0) { "minAppVersionCode must not be negative" }
    }
}

/**
 * A pack that is present in app-private storage.
 *
 * Installed packs are always available offline because their bytes live on-device; [verify] checks
 * that the file is still intact. The stored [fileName] is relative to the repository's `files`
 * directory and is re-validated before use.
 */
@Serializable
data class InstalledOcrLanguagePack(
    val manifest: OcrLanguagePackManifest,
    val fileName: String,
    val installedAtEpochMillis: Long,
)

/** Progress of a pack install, reported per chunk while copying and hashing. */
data class OcrPackInstallProgress(
    val bytesProcessed: Long,
    val totalBytes: Long,
) {
    /** Fraction in `0..1`, or `0` when the expected size is unknown. */
    val fraction: Float
        get() = if (totalBytes <= 0L) 0f else (bytesProcessed.toFloat() / totalBytes).coerceIn(0f, 1f)
}

/**
 * A local, already-imported pack payload to verify and install.
 *
 * A future downloader must first write the downloaded bytes to a caller-owned staging [sourceFile]
 * and then call the same install path, so compatibility and checksum verification always run. This
 * task ships no network source.
 */
data class OcrPackInstallRequest(
    val manifest: OcrLanguagePackManifest,
    val sourceFile: File,
)

/** Stable reasons an install is rejected; messages never include payload bytes. */
enum class OcrPackRejectionReason {
    INCOMPATIBLE_APP_VERSION,
    SOURCE_MISSING,
    SOURCE_NOT_A_FILE,
    SIZE_MISMATCH,
    CHECKSUM_MISMATCH,
    IO_FAILURE,
}

data class OcrPackRejection(
    val reason: OcrPackRejectionReason,
    val message: String,
)

sealed interface OcrPackInstallResult {
    /**
     * The payload passed size, checksum and compatibility checks and was committed.
     *
     * [previous] is set when an older or different install of the same pack was atomically replaced.
     */
    data class Installed(
        val pack: InstalledOcrLanguagePack,
        val previous: InstalledOcrLanguagePack? = null,
    ) : OcrPackInstallResult

    data class Rejected(val rejection: OcrPackRejection) : OcrPackInstallResult
}

data class OcrPackRemoveRequest(
    val packId: OcrPackId,
    /**
     * When false, removal is blocked if any project still depends on the pack so the caller can warn
     * the user first. Set true only after the user confirms the dependency warning.
     */
    val allowDependents: Boolean = false,
)

/** A project that references an installed OCR pack, surfaced as a removal warning. */
data class OcrPackDependency(
    val projectId: String,
    val projectName: String? = null,
)

/**
 * Caller-supplied lookup of projects that depend on a pack. The repository does not own the project
 * schema, so a future project link implements this and is injected instead of adding a Room column
 * here.
 */
fun interface OcrPackDependencyChecker {
    suspend fun dependentsOf(packId: OcrPackId): List<OcrPackDependency>

    companion object {
        /** A checker that reports no dependencies. */
        val None: OcrPackDependencyChecker = OcrPackDependencyChecker { emptyList() }
    }
}

sealed interface OcrPackRemoveResult {
    data class Removed(val pack: InstalledOcrLanguagePack) : OcrPackRemoveResult

    data class NotFound(val packId: OcrPackId) : OcrPackRemoveResult

    /** Removal is blocked until the user confirms; [dependents] names the dependent projects. */
    data class BlockedByDependents(
        val pack: InstalledOcrLanguagePack,
        val dependents: List<OcrPackDependency>,
    ) : OcrPackRemoveResult
}

/** Relationship between a candidate manifest and whatever is currently installed for its pack id. */
sealed interface OcrPackUpdateStatus {
    data object NotInstalled : OcrPackUpdateStatus

    data class UpToDate(val installed: InstalledOcrLanguagePack) : OcrPackUpdateStatus

    data class UpdateAvailable(val installed: InstalledOcrLanguagePack) : OcrPackUpdateStatus

    data class InstalledNewer(val installed: InstalledOcrLanguagePack) : OcrPackUpdateStatus
}

/** Result of re-hashing an installed pack to confirm it is still usable offline. */
sealed interface OcrPackVerification {
    data class Verified(val pack: InstalledOcrLanguagePack) : OcrPackVerification

    data class NotInstalled(val packId: OcrPackId) : OcrPackVerification

    data class Corrupted(
        val pack: InstalledOcrLanguagePack,
        val reason: String,
    ) : OcrPackVerification
}

private val PACK_ID_PATTERN = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}")
private val SHA256_PATTERN = Regex("[0-9a-f]{64}")
