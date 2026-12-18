package com.universaldocumentstudio.app.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universaldocumentstudio.app.domain.ai.AiProviderId
import com.universaldocumentstudio.app.domain.ai.ApiKeyDeleteResult
import com.universaldocumentstudio.app.domain.ai.ApiKeyRevealResult
import com.universaldocumentstudio.app.domain.ai.ApiKeySaveRequest
import com.universaldocumentstudio.app.domain.ai.ApiKeySaveResult
import com.universaldocumentstudio.app.domain.ai.ApiKeySecret
import java.io.File
import java.security.KeyStore
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented coverage for the real Android Keystore-backed cipher and its vault integration.
 * Compiles with `:app:assembleDebugAndroidTest`; executing requires a device or emulator with an
 * unlocked Android Keystore.
 */
@RunWith(AndroidJUnit4::class)
class AndroidKeystoreSecretCipherInstrumentedTest {
    private lateinit var alias: String
    private lateinit var cipher: AndroidKeystoreSecretCipher
    private lateinit var vaultDirectory: File

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        alias = "uds-test-${UUID.randomUUID()}"
        cipher = AndroidKeystoreSecretCipher(alias)
        vaultDirectory = File(context.cacheDir, "ai-vault-test-${UUID.randomUUID()}")
    }

    @After
    fun tearDown() {
        vaultDirectory.deleteRecursively()
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (keyStore.containsAlias(alias)) keyStore.deleteEntry(alias)
    }

    @Test
    fun sealAndOpenRoundTripWithRandomizedCiphertext() {
        val plaintext = TEST_KEY.toByteArray()

        val first = cipher.seal(plaintext)
        val second = cipher.seal(plaintext)

        assertFalse(first.contentEquals(second))
        assertFalse(String(first, Charsets.ISO_8859_1).contains(TEST_KEY))
        assertArrayEquals(plaintext, cipher.open(first))
        assertArrayEquals(plaintext, cipher.open(second))
    }

    @Test
    fun tamperedCiphertextFailsAuthentication() {
        val sealed = cipher.seal(TEST_KEY.toByteArray())
        sealed[sealed.lastIndex] = ((sealed.last().toInt() and 0xFF) xor 0x01).toByte()

        val error = runCatching { cipher.open(sealed) }.exceptionOrNull()

        assertTrue(error is SecretCipherException)
        assertEquals(SecretCipherFailureReason.DECRYPTION_FAILED, (error as SecretCipherException).reason)
    }

    @Test
    fun malformedPayloadsAreRejected() {
        val payloads = listOf(
            ByteArray(0),
            byteArrayOf(1, 2, 3),
            "UDSK\u0001\u000cshort".toByteArray(Charsets.ISO_8859_1),
        )

        payloads.forEach { payload ->
            val error = runCatching { cipher.open(payload) }.exceptionOrNull()
            assertTrue(error is SecretCipherException)
            assertEquals(SecretCipherFailureReason.INVALID_FORMAT, (error as SecretCipherException).reason)
        }
    }

    @Test
    fun missingKeystoreEntryFailsClosedOnOpen() {
        val sealed = cipher.seal(TEST_KEY.toByteArray())
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        keyStore.deleteEntry(alias)

        val error = runCatching { cipher.open(sealed) }.exceptionOrNull()

        assertTrue(error is SecretCipherException)
        assertEquals(SecretCipherFailureReason.UNAVAILABLE, (error as SecretCipherException).reason)
        val regenerated = cipher.seal(TEST_KEY.toByteArray())
        assertArrayEquals(TEST_KEY.toByteArray(), cipher.open(regenerated))
    }

    @Test
    fun vaultRoundTripUsesKeystoreEncryption() = runBlocking {
        val vault = FileApiKeyVault(
            rootDirectory = vaultDirectory,
            cipher = cipher,
            ioDispatcher = Dispatchers.IO,
        )

        val result = vault.save(
            ApiKeySaveRequest(
                providerId = AiProviderId("openai"),
                userLabel = "Work key",
                secret = ApiKeySecret.of(TEST_KEY),
            ),
        )

        assertTrue(result is ApiKeySaveResult.Saved)
        val saved = (result as ApiKeySaveResult.Saved).credential
        val files = vaultDirectory.walkTopDown().filter { it.isFile }.toList()
        assertEquals(2, files.size)
        assertTrue(
            files.none { file ->
                String(file.readBytes(), Charsets.ISO_8859_1).contains(TEST_KEY)
            },
        )
        val revealed = vault.reveal(saved.credentialId)
        assertTrue(revealed is ApiKeyRevealResult.Revealed)
        assertEquals(
            "\u2022\u2022\u2022\u2022" + "cdef",
            (revealed as ApiKeyRevealResult.Revealed).secret.masked(),
        )
        assertTrue(vault.delete(saved.credentialId) is ApiKeyDeleteResult.Deleted)
        assertTrue(vault.credentials.first().isEmpty())
    }

    private companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TEST_KEY = "test-key-0123456789abcdef"
    }
}
