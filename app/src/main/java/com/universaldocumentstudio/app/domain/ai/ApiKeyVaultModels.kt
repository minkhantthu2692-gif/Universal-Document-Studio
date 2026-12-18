package com.universaldocumentstudio.app.domain.ai

import kotlinx.serialization.Serializable

/** Stable, lowercase provider identifier such as `openai` or `openai-compatible`. */
@Serializable
data class AiProviderId(val value: String) {
    init {
        require(PROVIDER_ID_PATTERN.matches(value)) {
            "provider id must be 1-$MAX_LENGTH lowercase letters, digits, '.', '_' or '-'"
        }
    }

    companion object {
        const val MAX_LENGTH: Int = 64
        private val PROVIDER_ID_PATTERN = Regex("[a-z0-9][a-z0-9._-]{0,63}")
    }
}

/** Stable identifier of one stored API key credential. */
@Serializable
data class ApiKeyCredentialId(val value: String) {
    init {
        require(value.length in 1..MAX_LENGTH && CREDENTIAL_ID_PATTERN.matches(value)) {
            "credential id must be 1-$MAX_LENGTH letters, digits, '.', '_' or '-'"
        }
    }

    companion object {
        const val MAX_LENGTH: Int = 100
        private val CREDENTIAL_ID_PATTERN = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,99}")
    }
}

/**
 * Wrapper for a plaintext API key.
 *
 * The value is intentionally hidden from [toString] so accidental logging or exception formatting
 * never prints the key. Callers must still handle the wrapper as sensitive data: do not copy the
 * plaintext into logs, analytics or unencrypted storage. Use [masked] only for display hints.
 */
class ApiKeySecret internal constructor(private val value: String) {
    /** Copies the characters so the caller can validate or wipe them; caller owns the array. */
    internal fun copyChars(): CharArray = value.toCharArray()

    /** UTF-8 bytes of the secret; the caller must wipe the returned array after use. */
    internal fun copyUtf8Bytes(): ByteArray = value.toByteArray(Charsets.UTF_8)

    /** A redacted display hint that reveals at most the last four characters of a long key. */
    fun masked(): String =
        if (value.length >= MASK_MIN_LENGTH) MASK_PREFIX + value.substring(value.length - MASK_SUFFIX) else MASK_PREFIX

    override fun toString(): String = "ApiKeySecret(***)"

    companion object {
        /** Wraps a raw value. The vault validates content and reports typed rejections. */
        fun of(raw: String): ApiKeySecret = ApiKeySecret(raw)

        internal fun fromUtf8(bytes: ByteArray): ApiKeySecret = ApiKeySecret(String(bytes, Charsets.UTF_8))
    }
}

/**
 * Request to create or replace a stored API key.
 *
 * When [credentialId] is `null` the vault assigns a new id. When it matches an existing credential,
 * that credential is replaced and its original creation time is kept; its updated time and secret
 * are replaced.
 */
data class ApiKeySaveRequest(
    val providerId: AiProviderId,
    val userLabel: String,
    val secret: ApiKeySecret,
    val credentialId: ApiKeyCredentialId? = null,
)

/**
 * Non-secret metadata for a stored API key.
 *
 * This record never contains the secret or any part of it. Health status, last-tested time and
 * default selection are not stored yet; later Phase 5 tasks add them when real state exists.
 */
@Serializable
data class ApiKeyCredential(
    val credentialId: ApiKeyCredentialId,
    val providerId: AiProviderId,
    val userLabel: String,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
) {
    init {
        require(userLabel.isNotBlank()) { "userLabel must not be blank" }
        require(createdAtEpochMillis >= 0) { "createdAtEpochMillis must not be negative" }
        require(updatedAtEpochMillis >= createdAtEpochMillis) {
            "updatedAtEpochMillis must not precede createdAtEpochMillis"
        }
    }
}

/** Typed reasons a save is rejected; messages never include secret material. */
enum class ApiKeySaveRejectionReason {
    EMPTY_SECRET,
    INVALID_SECRET,
    SECRET_TOO_LONG,
    INVALID_LABEL,
    CREDENTIAL_LIMIT_REACHED,
    CRYPTO_UNAVAILABLE,
    STORAGE_FAILURE,
}

data class ApiKeyRejection(
    val reason: ApiKeySaveRejectionReason,
    val message: String,
)

sealed interface ApiKeySaveResult {
    data class Saved(val credential: ApiKeyCredential) : ApiKeySaveResult

    data class Rejected(val rejection: ApiKeyRejection) : ApiKeySaveResult
}

/** Typed reasons a stored secret cannot be revealed; messages never include secret material. */
enum class ApiKeyVaultFailureReason {
    CRYPTO_UNAVAILABLE,
    CORRUPTED_SECRET,
    STORAGE_FAILURE,
}

sealed interface ApiKeyRevealResult {
    /** The decrypted secret for [credential]. Callers must not log or persist [secret]. */
    data class Revealed(
        val credential: ApiKeyCredential,
        val secret: ApiKeySecret,
    ) : ApiKeyRevealResult

    data class NotFound(val credentialId: ApiKeyCredentialId) : ApiKeyRevealResult

    data class Failed(
        val reason: ApiKeyVaultFailureReason,
        val message: String,
    ) : ApiKeyRevealResult
}

sealed interface ApiKeyDeleteResult {
    data class Deleted(val credential: ApiKeyCredential) : ApiKeyDeleteResult

    data class NotFound(val credentialId: ApiKeyCredentialId) : ApiKeyDeleteResult

    data class Failed(
        val reason: ApiKeyVaultFailureReason,
        val message: String,
    ) : ApiKeyDeleteResult
}

private const val MASK_MIN_LENGTH = 12
private const val MASK_PREFIX = "\u2022\u2022\u2022\u2022"
private const val MASK_SUFFIX = 4
