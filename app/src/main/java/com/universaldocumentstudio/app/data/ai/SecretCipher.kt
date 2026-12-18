package com.universaldocumentstudio.app.data.ai

/**
 * Replaceable symmetric encryption boundary used by the API key vault.
 *
 * Production code uses [AndroidKeystoreSecretCipher], which seals secrets with an AES-256-GCM key
 * that never leaves Android Keystore. Host-JVM tests provide a platform-free implementation so the
 * vault's storage, validation and failure handling can be verified without a device.
 */
interface SecretCipher {
    /**
     * Encrypts [plaintext] into an authenticated envelope. The caller owns and should wipe both
     * arrays. Each call must use a fresh random IV so equal secrets produce different ciphertexts.
     */
    @Throws(SecretCipherException::class)
    fun seal(plaintext: ByteArray): ByteArray

    /** Authenticates and decrypts [sealed], returning the original plaintext bytes. */
    @Throws(SecretCipherException::class)
    fun open(sealed: ByteArray): ByteArray
}

enum class SecretCipherFailureReason {
    /** The platform key or cryptographic provider is not available. */
    UNAVAILABLE,

    /** The sealed payload is structurally invalid or from an unsupported format version. */
    INVALID_FORMAT,

    /** The sealed payload failed authentication or could not be decrypted. */
    DECRYPTION_FAILED,
}

/** Failure raised by a [SecretCipher]; messages never include plaintext or key material. */
class SecretCipherException(
    val reason: SecretCipherFailureReason,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)
