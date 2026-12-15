package com.universaldocumentstudio.app.domain.ocr

import java.io.File
import kotlinx.coroutines.flow.Flow

/**
 * Replaceable, Compose-free boundary for managing locally installed OCR language packs.
 *
 * Implementations must:
 * - verify byte size, SHA-256 checksum and app compatibility before committing anything;
 * - install atomically so a failed or cancelled install never replaces a working pack;
 * - keep pack bytes and mutable state in app-private storage behind this boundary;
 * - never overwrite or delete a pack until its replacement has been verified;
 * - report typed failures instead of throwing for expected conditions.
 *
 * A future downloader is not part of this contract. It must materialize bytes into a local staging
 * file and hand that file to [install], which re-verifies checksum and compatibility regardless of
 * where the bytes came from.
 */
interface OcrLanguagePackRepository {
    /** Installed packs, re-emitted whenever an install or removal succeeds. */
    val installedPacks: Flow<List<InstalledOcrLanguagePack>>

    /**
     * Verifies and atomically installs the pack in [request].
     *
     * Runs off the main thread and is cancellable; cancellation leaves no partial install. Expected
     * failures (checksum, size, compatibility, missing source) return a typed rejection.
     */
    suspend fun install(
        request: OcrPackInstallRequest,
        onProgress: (OcrPackInstallProgress) -> Unit = {},
    ): OcrPackInstallResult

    /**
     * Removes an installed pack and its payload.
     *
     * When dependencies exist and [OcrPackRemoveRequest.allowDependents] is false, removal is
     * blocked so the caller can show a warning; the returned dependents name the affected projects.
     */
    suspend fun remove(request: OcrPackRemoveRequest): OcrPackRemoveResult

    /** Compares [candidate] with the currently installed pack for the same id. */
    suspend fun updateStatus(candidate: OcrLanguagePackManifest): OcrPackUpdateStatus

    /** Re-hashes the installed payload to confirm it is still usable offline. */
    suspend fun verify(packId: OcrPackId): OcrPackVerification

    /** Whether the pack is installed and its payload file is present at the expected size. */
    suspend fun isOfflineAvailable(packId: OcrPackId): Boolean

    /**
     * The verified on-device payload file for [packId], or `null` when it is not installed.
     *
     * Returns the file only when it is present at the expected size; call [verify] first when a
     * checksum re-check is required before use. The returned file is an immutable input: callers
     * must not write to or delete it.
     */
    suspend fun payloadFile(packId: OcrPackId): File?
}
