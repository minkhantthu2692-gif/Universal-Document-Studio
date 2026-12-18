package com.universaldocumentstudio.app.domain.ai

import kotlinx.coroutines.flow.Flow

/**
 * Replaceable, Compose-free boundary for encrypted API key storage.
 *
 * Implementations must:
 * - encrypt every secret at rest with platform-backed encryption before it reaches disk;
 * - never persist, emit or log plaintext secrets; [credentials] carries metadata only;
 * - keep storage in app-private files that are excluded from backup;
 * - store multiple credentials per provider as independent records (selection of a default key is a
 *   later task);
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

    /** Deletes the credential metadata and its encrypted secret. */
    suspend fun delete(credentialId: ApiKeyCredentialId): ApiKeyDeleteResult
}
