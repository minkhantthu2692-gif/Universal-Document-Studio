package com.universaldocumentstudio.app.data.ai

import com.universaldocumentstudio.app.domain.ai.ApiKeyHealthStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ApiKeyVaultCodecTest {

    private fun record(
        id: String = "cred-1",
        providerId: String = "openai",
        label: String = "Work",
        fileName: String = "550e8400-e29b-41d4-a716-446655440000.enc",
        createdAt: Long = 1_000L,
        updatedAt: Long = 2_000L,
        selectedAsDefault: Boolean = false,
        healthStatus: ApiKeyHealthStatus = ApiKeyHealthStatus.UNKNOWN,
        lastTestedAt: Long? = null,
    ) = StoredApiKeyCredential(
        credentialId = id,
        providerId = providerId,
        userLabel = label,
        secretFileName = fileName,
        createdAtEpochMillis = createdAt,
        updatedAtEpochMillis = updatedAt,
        selectedAsDefault = selectedAsDefault,
        healthStatus = healthStatus,
        lastTestedAtEpochMillis = lastTestedAt,
    )

    @Test
    fun `round trip preserves every stored record without secret fields`() {
        val records = listOf(
            record(id = "cred-1", selectedAsDefault = true),
            record(id = "cred-2", providerId = "anthropic"),
        )

        val raw = ApiKeyVaultCodec.encode(records)

        assertEquals(records, ApiKeyVaultCodec.decode(raw))
        assertEquals(false, raw.contains("secret\""))
        assertEquals(true, raw.contains("\"version\":${ApiKeyVaultCodec.CURRENT_VERSION}"))
        assertEquals(true, raw.contains("\"selectedAsDefault\":true"))
        assertEquals(true, raw.contains("\"healthStatus\":\"UNKNOWN\""))
    }

    @Test
    fun `version 1 indexes decode with no selected default`() {
        val raw = """
            {"version":1,"credentials":[{"credentialId":"cred-1","providerId":"openai",
            "userLabel":"Work","secretFileName":"550e8400-e29b-41d4-a716-446655440000.enc",
            "createdAtEpochMillis":1000,"updatedAtEpochMillis":2000}]}
        """.trimIndent()

        val decoded = ApiKeyVaultCodec.decode(raw)

        assertEquals(listOf("cred-1"), decoded?.map { it.credentialId })
        assertEquals(false, decoded?.single()?.selectedAsDefault)
    }

    @Test
    fun `blank malformed missing and unsupported versions decode to null`() {
        assertNull(ApiKeyVaultCodec.decode(""))
        assertNull(ApiKeyVaultCodec.decode("   "))
        assertNull(ApiKeyVaultCodec.decode("{not json"))
        assertNull(
            ApiKeyVaultCodec.decode("""{"version":99,"credentials":[]}"""),
        )
        assertNull(
            ApiKeyVaultCodec.decode("""{"version":0,"credentials":[]}"""),
        )
        assertNull(
            ApiKeyVaultCodec.decode("""{"credentials":[]}"""),
        )
        assertNull(
            ApiKeyVaultCodec.decode(
                """{"version":2,"credentials":"not-an-array"}""",
            ),
        )
    }

    @Test
    fun `duplicate credential ids fail closed`() {
        val raw = ApiKeyVaultCodec.encode(listOf(record(id = "cred-1"), record(id = "cred-1")))

        assertNull(ApiKeyVaultCodec.decode(raw))
    }

    @Test
    fun `more than one default per provider fails closed while different providers may each have one`() {
        val duplicateDefaults = listOf(
            record(id = "cred-1", selectedAsDefault = true),
            record(id = "cred-2", selectedAsDefault = true),
        )
        val distinctProviders = listOf(
            record(id = "cred-1", providerId = "openai", selectedAsDefault = true),
            record(id = "cred-2", providerId = "anthropic", selectedAsDefault = true),
        )

        assertNull(ApiKeyVaultCodec.decode(ApiKeyVaultCodec.encode(duplicateDefaults)))
        assertEquals(distinctProviders, ApiKeyVaultCodec.decode(ApiKeyVaultCodec.encode(distinctProviders)))
    }

    @Test
    fun `invalid fields and unsafe secret file names fail closed`() {
        listOf(
            record(providerId = "OpenAI"),
            record(label = " Work "),
            record(label = "line\nbreak"),
            record(fileName = "../escape.enc"),
            record(fileName = "sub/file.enc"),
            record(fileName = "secret.txt"),
            record(fileName = "a..b.enc"),
            record(createdAt = -1L, updatedAt = 1L),
            record(createdAt = 2_000L, updatedAt = 1_000L),
        ).forEach { invalid ->
            val raw = ApiKeyVaultCodec.encode(listOf(invalid))
            assertNull("Expected rejection for $invalid", ApiKeyVaultCodec.decode(raw))
        }
    }

    @Test
    fun `unknown fields are tolerated`() {
        val raw = ApiKeyVaultCodec.encode(listOf(record(id = "cred-1")))
            .replaceFirst("{", """{"futureField":true,""")

        val decoded = ApiKeyVaultCodec.decode(raw)
        assertEquals(listOf("cred-1"), decoded?.map { it.credentialId })
        assertFalse(decoded == null)
    }

    @Test
    fun `version 1 and 2 indexes decode with unknown health`() {
        val version1 = """{"version":1,"credentials":[{"credentialId":"cred-1","providerId":"openai","userLabel":"Work","secretFileName":"550e8400-e29b-41d4-a716-446655440000.enc","createdAtEpochMillis":1000,"updatedAtEpochMillis":2000}]}"""
        val version2 = """{"version":2,"credentials":[{"credentialId":"cred-1","providerId":"openai","userLabel":"Work","secretFileName":"550e8400-e29b-41d4-a716-446655440000.enc","createdAtEpochMillis":1000,"updatedAtEpochMillis":2000,"selectedAsDefault":true}]}"""

        val decoded1 = ApiKeyVaultCodec.decode(version1)
        val decoded2 = ApiKeyVaultCodec.decode(version2)

        assertEquals(ApiKeyHealthStatus.UNKNOWN, decoded1?.single()?.healthStatus)
        assertNull(decoded1?.single()?.lastTestedAtEpochMillis)
        assertEquals(ApiKeyHealthStatus.UNKNOWN, decoded2?.single()?.healthStatus)
        assertEquals(true, decoded2?.single()?.selectedAsDefault)
    }

    @Test
    fun `health status and timestamp combinations fail closed`() {
        assertNull(
            ApiKeyVaultCodec.decode(
                ApiKeyVaultCodec.encode(
                    listOf(record(healthStatus = ApiKeyHealthStatus.VALID, lastTestedAt = null)),
                ),
            ),
        )
        assertNull(
            ApiKeyVaultCodec.decode(
                ApiKeyVaultCodec.encode(
                    listOf(record(healthStatus = ApiKeyHealthStatus.UNKNOWN, lastTestedAt = 1_000L)),
                ),
            ),
        )
        assertNull(
            ApiKeyVaultCodec.decode(
                ApiKeyVaultCodec.encode(
                    listOf(record(healthStatus = ApiKeyHealthStatus.RATE_LIMITED, lastTestedAt = -1L)),
                ),
            ),
        )
        assertEquals(
            ApiKeyHealthStatus.RATE_LIMITED,
            ApiKeyVaultCodec.decode(
                ApiKeyVaultCodec.encode(
                    listOf(record(healthStatus = ApiKeyHealthStatus.RATE_LIMITED, lastTestedAt = 1_000L)),
                ),
            )?.single()?.healthStatus,
        )
    }
}
