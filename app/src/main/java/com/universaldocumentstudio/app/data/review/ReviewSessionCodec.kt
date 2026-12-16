package com.universaldocumentstudio.app.data.review

import com.universaldocumentstudio.app.domain.review.ReviewSession
import kotlinx.serialization.json.Json

/** Versioned JSON codec for persisted review sessions. */
object ReviewSessionCodec {
    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    fun encode(session: ReviewSession): String =
        json.encodeToString(ReviewSession.serializer(), session)

    fun decode(text: String): ReviewSession =
        json.decodeFromString(ReviewSession.serializer(), text)
}
