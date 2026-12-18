package com.universaldocumentstudio.app.domain.ai

import kotlinx.coroutines.flow.Flow

/**
 * Replaceable, Compose-free boundary for encrypted API key storage.
 *
 * Implementations must:
 * - encrypt every secret at rest with platform-backed encryption before it reaches disk;
 * - never persist, emit or log plaintext secrets; [credentials] carries metadata only;
 * - keep storage in app-private files that are excluded from backup;
 * - store multiple credentials per provider as independent records with a user label and at most
 *   one explicitly selected default credential per provider;
 * - never switch the default credential silently: deleting a default leaves the provider without a
 *   default, and the default changes only through [selectDefault] and [clearDefault];
 * - commit metadata and encrypted payloads atomically enough that a failed or cancelled save never
 *   replaces a working credential;
 * - report typed failures instead of throwing for expected conditions;
 * - fail closed on an unreadable metadata index instead of silently overwriting stored credentials.
 *
 * No network, provider adapter, health check, usage guardrail or credential export belongs to this
 * contract. AI remains optional: nothing here is required for import, extraction, editing or export.
 */
interface ApiKeyVault {
    /** Non-secret credential metadata, re-emitted whenever a save or deletion succeeds. */
    val credentials: Flow<List<ApiKeyCredential>>

    /**
     * Validates and stores a credential.
     *
     * The secret is sealed before any file is written. A rejected request writes nothing and leaves
     * existing credentials unchanged.
     */
    suspend fun save(request: ApiKeySaveRequest): ApiKeySaveResult

    /**
     * Decrypts the secret for [credentialId].
     *
     * Returns a typed failure when the credential is missing, the encrypted payload is damaged or
     * the platform key is unavailable.
     */
    suspend fun reveal(credentialId: ApiKeyCredentialId): ApiKeyRevealResult

    /**
     * Deletes the credential metadata and its encrypted secret.
     *
     * When the deleted credential was its provider's default, no other credential is promoted; the
     * provider is left without a default.
     */
    suspend fun delete(credentialId: ApiKeyCredentialId): ApiKeyDeleteResult

    /**
     * Marks [credentialId] as its provider's default and clears any previous default for that
     * provider in one atomic index update. Other providers are unchanged. Selecting the current
     * default is a successful no-op, and credential timestamps are not modified.
     */
    suspend fun selectDefault(credentialId: ApiKeyCredentialId): ApiKeyDefaultResult

    /**
     * Clears the default credential for [providerId] without deleting any credential. Clearing a
     * provider without a default is a successful no-op, and credential timestamps are not modified.
     */
    suspend fun clearDefault(providerId: AiProviderId): ApiKeyDefaultResult

    /**
     * Replaces the user label without reading or replacing the secret.
     *
     * The label is trimmed and validated; [ApiKeyCredential.updatedAtEpochMillis] moves forward to
     * the current clock while creation time, secret and default selection are preserved. Renaming
     * to the current label is a successful no-op.
     */
    suspend fun rename(credentialId: ApiKeyCredentialId, userLabel: String): ApiKeyRenameResult

    /**
     * Records the result of an explicitly requested health test for [credentialId].
     *
     * UNKNOWN requires a null timestamp and clears previous test state. Every real status
     * requires a non-negative test timestamp. This operation never performs network I/O or proves
     * provider health itself.
     */
    suspend fun updateHealth(
        credentialId: ApiKeyCredentialId,
        healthStatus: ApiKeyHealthStatus,
        lastTestedAtEpochMillis: Long?,
    ): ApiKeyHealthUpdateResult
}
