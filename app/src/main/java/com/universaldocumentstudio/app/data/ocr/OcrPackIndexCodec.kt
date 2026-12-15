package com.universaldocumentstudio.app.data.ocr

import com.universaldocumentstudio.app.domain.ocr.InstalledOcrLanguagePack
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Versioned JSON envelope for the installed-pack index.
 *
 * The index is written atomically after a pack payload is in place, so it is the commit point for an
 * install or removal. Unknown fields are ignored for forward compatibility; malformed or
 * unsupported-version data decodes to an empty index rather than crashing, and orphan payload files
 * are left untouched for later inspection.
 */
@Serializable
internal data class OcrPackIndexEnvelope(
    val version: Int = OcrPackIndexCodec.CURRENT_VERSION,
    val packs: List<InstalledOcrLanguagePack> = emptyList(),
)

internal object OcrPackIndexCodec {
    const val CURRENT_VERSION: Int = 1

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    fun encode(packs: List<InstalledOcrLanguagePack>): String =
        json.encodeToString(
            OcrPackIndexEnvelope.serializer(),
            OcrPackIndexEnvelope(packs = packs.sortedBy { it.manifest.packId.value }),
        )

    fun decode(raw: String?): List<InstalledOcrLanguagePack> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val envelope = json.decodeFromString(OcrPackIndexEnvelope.serializer(), raw)
            if (envelope.version == CURRENT_VERSION) {
                envelope.packs.sortedBy { it.manifest.packId.value }
            } else {
                emptyList()
            }
        }.getOrDefault(emptyList())
    }
}
