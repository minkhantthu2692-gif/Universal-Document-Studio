package com.universaldocumentstudio.app.domain.ir

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put

/**
 * Registered Document IR migrations.
 *
 * Migrations transform the raw JSON before typed decoding so unknown fields and unsupported package
 * data survive. They never invent confidence: a legacy value that is non-finite or outside the v1
 * 0.0..1.0 contract becomes explicit [Confidence.Unknown] instead of being clamped or guessed.
 */
object DocumentIrMigrations {
    /** v1 -> v2: `Confidence(score, source)` becomes `Confidence.Unknown`/`Confidence.Reported`. */
    val v1ToV2: SchemaMigration = V1ToV2ConfidenceMigration

    val all: List<SchemaMigration> = listOf(v1ToV2)
}

private object V1ToV2ConfidenceMigration : SchemaMigration {
    override val fromVersion: Int = 1
    override val toVersion: Int = 2

    override fun migrate(document: JsonObject): JsonObject =
        JsonObject(document.mapValues { (_, value) -> migrateElement(value) })

    private fun migrateElement(element: JsonElement): JsonElement = when (element) {
        is JsonObject -> JsonObject(
            element.mapValues { (key, value) ->
                if (key == "confidence") migrateConfidence(value) else migrateElement(value)
            },
        )

        is JsonArray -> JsonArray(element.map { migrateElement(it) })
        else -> element
    }

    private fun migrateConfidence(value: JsonElement): JsonElement {
        val legacy = value as? JsonObject ?: return value
        if (legacy.containsKey("type")) return value

        val scorePrimitive = legacy["score"] as? JsonPrimitive ?: return UNKNOWN_CONFIDENCE
        val score = if (scorePrimitive.isString) null else scorePrimitive.doubleOrNull
        if (score == null || !score.isFinite() || score !in 0.0..1.0) {
            return UNKNOWN_CONFIDENCE
        }

        val source = (legacy["source"] as? JsonPrimitive)?.contentOrNull
        return buildJsonObject {
            put("type", "reported")
            put("value", score)
            put("scale", "PROBABILITY_0_1")
            if (source != null && source in LEGACY_CONFIDENCE_SOURCES) {
                put("source", source)
            }
        }
    }

    private val UNKNOWN_CONFIDENCE: JsonObject = buildJsonObject {
        put("type", "unknown")
    }

    private val LEGACY_CONFIDENCE_SOURCES: Set<String> =
        ConfidenceSource.entries.map { it.name }.toSet()
}
