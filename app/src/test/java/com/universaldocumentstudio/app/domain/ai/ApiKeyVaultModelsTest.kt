package com.universaldocumentstudio.app.domain.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiKeyVaultModelsTest {

    @Test
    fun `provider ids accept lowercase stable identifiers only`() {
        listOf("openai", "anthropic", "gemini", "openai-compatible", "local_1.0").forEach { valid ->
            assertEquals(valid, AiProviderId(valid).value)
        }
        listOf("", "OpenAI", "open ai", "open/ai", "a".repeat(65), "-openai").forEach { invalid ->
            val error = runCatching { AiProviderId(invalid) }.exceptionOrNull()
            assertTrue("Expected rejection for '$invalid'", error is IllegalArgumentException)
        }
    }

    @Test
    fun `credential ids accept generated and caller supplied safe identifiers`() {
        listOf("550e8400-e29b-41d4-a716-446655440000", "work-key_1.0", "A1").forEach { valid ->
            assertEquals(valid, ApiKeyCredentialId(valid).value)
        }
        listOf("", ".", "..", "../escape", "a/b", "a\\b", "-dash", "x".repeat(101)).forEach { invalid ->
            val error = runCatching { ApiKeyCredentialId(invalid) }.exceptionOrNull()
            assertTrue("Expected rejection for '$invalid'", error is IllegalArgumentException)
        }
    }

    @Test
    fun `secrets are redacted in string form and masked for display`() {
        val secret = ApiKeySecret.of("test-key-0123456789")

        assertFalse(secret.toString().contains("test-key"))
        assertEquals("ApiKeySecret(***)", secret.toString())
        assertEquals("\u2022\u2022\u2022\u2022" + "6789", secret.masked())
        assertEquals("\u2022\u2022\u2022\u2022", ApiKeySecret.of("short-key").masked())
        assertEquals("\u2022\u2022\u2022\u2022", ApiKeySecret.of("12345678901").masked())
        assertEquals("\u2022\u2022\u2022\u2022" + "cdef", ApiKeySecret.of("12345678cdef").masked())
    }

    @Test
    fun `save request formatting never exposes the secret`() {
        val request = ApiKeySaveRequest(
            providerId = AiProviderId("openai"),
            userLabel = "Work key",
            secret = ApiKeySecret.of("test-key-0123456789"),
        )

        assertFalse(request.toString().contains("test-key-0123456789"))
    }

    @Test
    fun `labels are trimmed and bounded with control characters rejected`() {
        assertEquals("Work key", ApiKeyValidation.normalizeLabel("  Work key  "))
        assertEquals("a".repeat(80), ApiKeyValidation.normalizeLabel("a".repeat(80)))
        assertNull(ApiKeyValidation.normalizeLabel(""))
        assertNull(ApiKeyValidation.normalizeLabel("   "))
        assertNull(ApiKeyValidation.normalizeLabel("a".repeat(81)))
        assertNull(ApiKeyValidation.normalizeLabel("line\nbreak"))
        assertNull(ApiKeyValidation.normalizeLabel("tab\tinside"))
    }

    @Test
    fun `secret validation rejects empty whitespace control non-ascii and oversized values`() {
        assertEquals(ApiKeySaveRejectionReason.EMPTY_SECRET, ApiKeyValidation.secretProblem(ApiKeySecret.of("")))
        assertEquals(
            ApiKeySaveRejectionReason.INVALID_SECRET,
            ApiKeyValidation.secretProblem(ApiKeySecret.of(" ")),
        )
        assertEquals(
            ApiKeySaveRejectionReason.INVALID_SECRET,
            ApiKeyValidation.secretProblem(ApiKeySecret.of("test-key-0123456789\n")),
        )
        assertEquals(
            ApiKeySaveRejectionReason.INVALID_SECRET,
            ApiKeyValidation.secretProblem(ApiKeySecret.of(" test-key ")),
        )
        assertEquals(
            ApiKeySaveRejectionReason.INVALID_SECRET,
            ApiKeyValidation.secretProblem(ApiKeySecret.of("ключ-0123456789")),
        )
        assertEquals(
            ApiKeySaveRejectionReason.SECRET_TOO_LONG,
            ApiKeyValidation.secretProblem(ApiKeySecret.of("a".repeat(4_097))),
        )
        assertNull(ApiKeyValidation.secretProblem(ApiKeySecret.of("test-key-0123456789")))
        assertNull(ApiKeyValidation.secretProblem(ApiKeySecret.of("a".repeat(4_096))))
        assertNull(ApiKeyValidation.secretProblem(ApiKeySecret.of("!\"#\$%&'()*+,-./:;<=>?@[]^_`{|}~")))
    }

    @Test
    fun `credential metadata enforces valid labels and timestamps`() {
        val valid = ApiKeyCredential(
            credentialId = ApiKeyCredentialId("cred-1"),
            providerId = AiProviderId("openai"),
            userLabel = "Work",
            createdAtEpochMillis = 10L,
            updatedAtEpochMillis = 20L,
        )
        assertEquals(20L, valid.updatedAtEpochMillis)
        assertFalse(valid.selectedAsDefault)
        assertEquals(ApiKeyHealthStatus.UNKNOWN, valid.healthStatus)
        assertNull(valid.lastTestedAtEpochMillis)
        assertTrue(valid.copy(selectedAsDefault = true).selectedAsDefault)

        assertTrue(
            runCatching {
                valid.copy(userLabel = "  ")
            }.exceptionOrNull() is IllegalArgumentException,
        )
        assertTrue(
            runCatching {
                valid.copy(createdAtEpochMillis = -1L)
            }.exceptionOrNull() is IllegalArgumentException,
        )
        assertTrue(
            runCatching {
                valid.copy(updatedAtEpochMillis = 5L)
            }.exceptionOrNull() is IllegalArgumentException,
        )
    }

    @Test
    fun `credential health requires a matching test timestamp`() {
        val valid = ApiKeyCredential(
            credentialId = ApiKeyCredentialId("cred-1"),
            providerId = AiProviderId("openai"),
            userLabel = "Work",
            createdAtEpochMillis = 10L,
            updatedAtEpochMillis = 20L,
            healthStatus = ApiKeyHealthStatus.VALID,
            lastTestedAtEpochMillis = 30L,
        )
        assertEquals(ApiKeyHealthStatus.VALID, valid.healthStatus)
        assertEquals(30L, valid.lastTestedAtEpochMillis)

        assertTrue(
            runCatching {
                valid.copy(healthStatus = ApiKeyHealthStatus.UNKNOWN, lastTestedAtEpochMillis = null)
            }.isSuccess,
        )
        assertTrue(
            runCatching {
                valid.copy(lastTestedAtEpochMillis = null)
            }.exceptionOrNull() is IllegalArgumentException,
        )
        assertTrue(
            runCatching {
                valid.copy(lastTestedAtEpochMillis = -1L)
            }.exceptionOrNull() is IllegalArgumentException,
        )
    }
}
