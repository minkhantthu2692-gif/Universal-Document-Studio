package com.universaldocumentstudio.app.spike.review

import kotlinx.serialization.json.Json

/**
 * Serializable wire configuration for the spike-only review model.
 *
 * This is not Document IR and has no schema-version contract yet. It exists so provenance,
 * confidence and audit values can be round-trip tested before P2.14/P2.15 design the real model.
 */
val ReviewJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
    prettyPrint = false
}

object ReviewCodec {
    fun encode(session: ReviewSession): String =
        ReviewJson.encodeToString(ReviewSession.serializer(), session)

    fun decode(text: String): ReviewSession =
        ReviewJson.decodeFromString(ReviewSession.serializer(), text)
}
