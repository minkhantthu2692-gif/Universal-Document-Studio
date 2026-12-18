package com.universaldocumentstudio.app.data.ai

import com.universaldocumentstudio.app.domain.ai.AiProviderId
import com.universaldocumentstudio.app.domain.ai.ApiKeyCredential
import com.universaldocumentstudio.app.domain.ai.ApiKeyCredentialId
import com.universaldocumentstudio.app.domain.ai.ApiKeyHealthStatus
import com.universaldocumentstudio.app.domain.ai.ApiKeyValidation
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class ApiKeyVaultIndexEnvelope(
    val version: Int,
    val credentials: List<StoredApiKeyCredential> = emptyList(),
)

/**
 * Persisted credential metadata. It references an encrypted blob by file name and never contains
 * the secret or any part of it. Version 1 indexes from P5.1 have no `selectedAsDefault` field and
 * decode it as `false`.
 */
@Serializable
internal data class StoredApiKeyCredential(
    val credentialId: String,
    val providerId: String,
    val userLabel: String,
    val secretFileName: String,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
    val selectedAsDefault: Boolean = false,
    val healthStatus: ApiKeyHealthStatus = ApiKeyHealthStatus.UNKNOWN,
    val lastTestedAtEpochMillis: Long? = null,
) {
    /** Converts to domain metadata; throws if any stored field violates domain invariants. */
    fun toDomain(): ApiKeyCredential = ApiKeyCredential(
        credentialId = ApiKeyCredentialId(credentialId),
        providerId = AiProviderId(providerId),
        userLabel = userLabel,
        createdAtEpochMillis = createdAtEpochMillis,
        updatedAtEpochMillis = updatedAtEpochMillis,
        selectedAsDefault = selectedAsDefault,
        healthStatus = healthStatus,
        lastTestedAtEpochMillis = lastTestedAtEpochMillis,
    )

    fun isValid(): Boolean {
        if (!SECRET_FILE_PATTERN.matches(secretFileName) || secretFileName.contains("..")) return false
        return runCatching {
            if (ApiKeyValidation.normalizeLabel(userLabel) != userLabel) {
                throw IllegalArgumentException("label is not normalized")
            }
            toDomain()
        }.isSuccess
    }

    private companion object {
        private val SECRET_FILE_PATTERN = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}\\.enc")
    }
}

/**
 * Versioned JSON envelope for the non-secret credential index.
 *
 * Writing always emits the current version (3). Reading accepts versions 1, 2 and 3 so existing
 * indexes keep working. Legacy records decode with no default and unknown health. Decoding returns `null` for blank,
 * malformed, unsupported-version, duplicate-id, duplicate-default-per-provider or structurally
 * invalid data so the vault can fail closed instead of discarding or overwriting stored records.
 * Unknown JSON fields are ignored for forward compatibility.
 */
internal object ApiKeyVaultCodec {
    const val CURRENT_VERSION: Int = 3
    private const val LEGACY_VERSION: Int = 1
    private const val DEFAULT_SELECTION_VERSION: Int = 2

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    fun encode(records: List<StoredApiKeyCredential>): String =
        json.encodeToString(
            ApiKeyVaultIndexEnvelope.serializer(),
            ApiKeyVaultIndexEnvelope(version = CURRENT_VERSION, credentials = records),
        )

    fun decode(raw: String): List<StoredApiKeyCredential>? {
        if (raw.isBlank()) return null
        val envelope = try {
            json.decodeFromString(ApiKeyVaultIndexEnvelope.serializer(), raw)
        } catch (error: SerializationException) {
            return null
        } catch (error: IllegalArgumentException) {
            return null
        }
        if (
            envelope.version != CURRENT_VERSION &&
            envelope.version != DEFAULT_SELECTION_VERSION &&
            envelope.version != LEGACY_VERSION
        ) return null
        if (envelope.credentials.any { !it.isValid() }) return null
        if (envelope.credentials.map { it.credentialId }.toSet().size != envelope.credentials.size) {
            return null
        }
        val selectedProviders = envelope.credentials
            .filter { it.selectedAsDefault }
            .map { it.providerId }
        if (selectedProviders.toSet().size != selectedProviders.size) return null
        return envelope.credentials
    }
}
