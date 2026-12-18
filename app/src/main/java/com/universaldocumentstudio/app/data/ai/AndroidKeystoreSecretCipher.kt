package com.universaldocumentstudio.app.data.ai

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-256-GCM [SecretCipher] backed by a non-exportable Android Keystore key.
 *
 * The key is created lazily on the first [seal] call with [KeyProperties.KEY_ALGORITHM_AES],
 * `PURPOSE_ENCRYPT | PURPOSE_DECRYPT`, GCM, no padding, randomized encryption and no user-
 * authentication requirement, so the app can use a stored key for a later user-approved request
 * without prompting per operation. [open] never creates a key: if the Keystore entry is missing
 * (for example after a device restore that did not restore the key) decryption fails closed with
 * [SecretCipherFailureReason.UNAVAILABLE] instead of silently generating a new key.
 *
 * Sealed format (version 1): magic `UDSK` (4 bytes), version byte `1`, IV length byte, IV bytes,
 * then the GCM ciphertext with its 16-byte authentication tag.
 */
class AndroidKeystoreSecretCipher(
    private val alias: String = DEFAULT_ALIAS,
) : SecretCipher {
    init {
        require(alias.isNotBlank()) { "alias must not be blank" }
    }

    private val lock = Any()

    override fun seal(plaintext: ByteArray): ByteArray {
        val key = synchronized(lock) { obtainKey(create = true) }
        val cipher = try {
            Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key) }
        } catch (error: GeneralSecurityException) {
            throw SecretCipherException(
                SecretCipherFailureReason.UNAVAILABLE,
                "Secret encryption is unavailable",
                error,
            )
        } catch (error: RuntimeException) {
            throw SecretCipherException(
                SecretCipherFailureReason.UNAVAILABLE,
                "Secret encryption is unavailable",
                error,
            )
        }
        val iv = cipher.iv
        if (iv == null || iv.size !in MIN_IV_BYTES..MAX_IV_BYTES) {
            throw SecretCipherException(
                SecretCipherFailureReason.UNAVAILABLE,
                "Secret encryption returned no usable IV",
            )
        }
        val ciphertext = try {
            cipher.doFinal(plaintext)
        } catch (error: GeneralSecurityException) {
            throw SecretCipherException(
                SecretCipherFailureReason.UNAVAILABLE,
                "Secret encryption failed",
                error,
            )
        } catch (error: RuntimeException) {
            throw SecretCipherException(
                SecretCipherFailureReason.UNAVAILABLE,
                "Secret encryption failed",
                error,
            )
        }
        val sealed = ByteArray(HEADER_BYTES + iv.size + ciphertext.size)
        MAGIC.copyInto(sealed, 0)
        sealed[MAGIC.size] = FORMAT_VERSION.toByte()
        sealed[MAGIC.size + 1] = iv.size.toByte()
        iv.copyInto(sealed, HEADER_BYTES)
        ciphertext.copyInto(sealed, HEADER_BYTES + iv.size)
        return sealed
    }

    override fun open(sealed: ByteArray): ByteArray {
        val parsed = parse(sealed) ?: throw SecretCipherException(
            SecretCipherFailureReason.INVALID_FORMAT,
            "Stored secret has an unsupported format",
        )
        val key = synchronized(lock) { obtainKey(create = false) }
        val cipher = try {
            Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, parsed.iv))
            }
        } catch (error: GeneralSecurityException) {
            throw SecretCipherException(
                SecretCipherFailureReason.UNAVAILABLE,
                "Secret decryption is unavailable",
                error,
            )
        } catch (error: RuntimeException) {
            throw SecretCipherException(
                SecretCipherFailureReason.UNAVAILABLE,
                "Secret decryption is unavailable",
                error,
            )
        }
        return try {
            cipher.doFinal(parsed.ciphertext)
        } catch (error: AEADBadTagException) {
            throw SecretCipherException(
                SecretCipherFailureReason.DECRYPTION_FAILED,
                "Stored secret failed authentication",
                error,
            )
        } catch (error: GeneralSecurityException) {
            throw SecretCipherException(
                SecretCipherFailureReason.DECRYPTION_FAILED,
                "Stored secret could not be decrypted",
                error,
            )
        } catch (error: RuntimeException) {
            throw SecretCipherException(
                SecretCipherFailureReason.DECRYPTION_FAILED,
                "Stored secret could not be decrypted",
                error,
            )
        }
    }

    private fun obtainKey(create: Boolean): SecretKey {
        try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE)
            keyStore.load(null)
            if (!keyStore.containsAlias(alias)) {
                if (!create) {
                    throw SecretCipherException(
                        SecretCipherFailureReason.UNAVAILABLE,
                        "Vault key is missing",
                    )
                }
                val generator = KeyGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_AES,
                    ANDROID_KEYSTORE,
                )
                generator.init(
                    KeyGenParameterSpec.Builder(alias, PURPOSE_ENCRYPT or PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(KEY_SIZE_BITS)
                        .setUserAuthenticationRequired(false)
                        .setRandomizedEncryptionRequired(true)
                        .build(),
                )
                generator.generateKey()
            }
            val key = keyStore.getKey(alias, null)
            return key as? SecretKey ?: throw SecretCipherException(
                SecretCipherFailureReason.UNAVAILABLE,
                "Vault key is unavailable",
            )
        } catch (error: SecretCipherException) {
            throw error
        } catch (error: GeneralSecurityException) {
            throw SecretCipherException(
                SecretCipherFailureReason.UNAVAILABLE,
                "Android Keystore is unavailable",
                error,
            )
        } catch (error: IOException) {
            throw SecretCipherException(
                SecretCipherFailureReason.UNAVAILABLE,
                "Android Keystore is unavailable",
                error,
            )
        } catch (error: RuntimeException) {
            throw SecretCipherException(
                SecretCipherFailureReason.UNAVAILABLE,
                "Android Keystore is unavailable",
                error,
            )
        }
    }

    private fun parse(sealed: ByteArray): ParsedSealed? {
        if (sealed.size < HEADER_BYTES + MIN_CIPHERTEXT_BYTES) return null
        for (index in MAGIC.indices) {
            if (sealed[index] != MAGIC[index]) return null
        }
        val version = sealed[MAGIC.size].toInt() and 0xFF
        if (version != FORMAT_VERSION) return null
        val ivLength = sealed[MAGIC.size + 1].toInt() and 0xFF
        if (ivLength !in MIN_IV_BYTES..MAX_IV_BYTES) return null
        if (sealed.size < HEADER_BYTES + ivLength + MIN_CIPHERTEXT_BYTES) return null
        val iv = sealed.copyOfRange(HEADER_BYTES, HEADER_BYTES + ivLength)
        val ciphertext = sealed.copyOfRange(HEADER_BYTES + ivLength, sealed.size)
        return ParsedSealed(iv, ciphertext)
    }

    private class ParsedSealed(val iv: ByteArray, val ciphertext: ByteArray)

    companion object {
        const val DEFAULT_ALIAS: String = "uds.ai.api_key_vault.v1"

        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_SIZE_BITS = 256
        private const val TAG_BITS = 128
        private const val FORMAT_VERSION = 1
        private const val HEADER_BYTES = 6
        private const val MIN_IV_BYTES = 12
        private const val MAX_IV_BYTES = 16
        private const val MIN_CIPHERTEXT_BYTES = 16
        private val MAGIC = byteArrayOf('U'.code.toByte(), 'D'.code.toByte(), 'S'.code.toByte(), 'K'.code.toByte())
        private const val PURPOSE_ENCRYPT = KeyProperties.PURPOSE_ENCRYPT
        private const val PURPOSE_DECRYPT = KeyProperties.PURPOSE_DECRYPT
    }
}
