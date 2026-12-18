package com.universaldocumentstudio.app.data.ai

import org.junit.Assert.assertEquals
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
    ) = StoredApiKeyCredential(
        credentialId = id,
        providerId = providerId,
        userLabel = label,
        secretFileName = fileName,
        createdAtEpochMillis = createdAt,
        updatedAtEpochMillis = updatedAt,
    )

    @Test
    fun `round trip preserves every stored record without secret fields`() {
        val records = listOf(record(id = "cred-1"), record(id = "cred-2", providerId = "anthropic"))

        val raw = ApiKeyVaultCodec.encode(records)

        assertEquals(records, ApiKeyVaultCodec.decode(raw))
        assertEquals(false, raw.contains("secret\""))
    }

    @Test
    fun `blank malformed and unsupported versions decode to null`() {
        assertNull(ApiKeyVaultCodec.decode(""))
        assertNull(ApiKeyVaultCodec.decode("   "))
        assertNull(ApiKeyVaultCodec.decode("{not json"))
        assertNull(
            ApiKeyVaultCodec.decode("""{"version":99,"credentials":[]}"""),
        )
        assertNull(
            ApiKeyVaultCodec.decode(
                """{"version":1,"credentials":"not-an-array"}""",
            ),
        )
    }

    @Test
    fun `duplicate credential ids fail closed`() {
        val raw = ApiKeyVaultCodec.encode(listOf(record(id = "cred-1"), record(id = "cred-1")))

        assertNull(ApiKeyVaultCodec.decode(raw))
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

        assertEquals(listOf("cred-1"), ApiKeyVaultCodec.decode(raw)?.map { it.credentialId })
    }
}
