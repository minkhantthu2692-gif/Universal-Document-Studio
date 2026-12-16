package com.universaldocumentstudio.app.domain.ir

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/**
 * Wire configuration for Document IR v1.
 *
 * - Unknown keys are ignored so that additive, non-breaking fields from a future writer do not fail
 *   an older reader.
 * - Defaults are encoded so persisted documents are explicit and stable to diff.
 * - Nulls are omitted to keep documents compact; decoding restores defaults.
 */
val DocumentIrJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
    prettyPrint = false
}

sealed class IrException(message: String, cause: Throwable? = null) : Exception(message, cause)

class InvalidIrDocumentException(
    message: String,
    cause: Throwable? = null,
) : IrException(message, cause)

class MissingSchemaVersionException(
    message: String = "Document IR is missing required 'schemaVersion' field",
) : IrException(message)

class UnsupportedSchemaVersionException(
    val foundVersion: Int,
    val supportedVersion: Int = IR_SCHEMA_VERSION,
) : IrException(
    "Document IR schemaVersion $foundVersion is newer than supported version $supportedVersion",
)

class MissingSchemaMigrationException(
    val fromVersion: Int,
) : IrException("No migration registered from Document IR schemaVersion $fromVersion")

/**
 * Upgrades one schema version to the next by transforming the raw JSON object.
 *
 * Migrations operate on [JsonObject] so they can run before typed decoding and can preserve fields
 * that the current model does not understand yet.
 */
interface SchemaMigration {
    val fromVersion: Int
    val toVersion: Int
    fun migrate(document: JsonObject): JsonObject
}

/**
 * Applies registered [SchemaMigration]s until the document reaches [IR_SCHEMA_VERSION].
 *
 * Documents newer than the supported schema are rejected instead of being silently truncated.
 */
class IrMigrator(private val migrations: List<SchemaMigration>) {
    init {
        val duplicates = migrations.groupBy { it.fromVersion }.filterValues { it.size > 1 }.keys
        require(duplicates.isEmpty()) { "Duplicate migrations from schema version(s): $duplicates" }
        migrations.forEach { migration ->
            require(migration.toVersion > migration.fromVersion) {
                "Migration from ${migration.fromVersion} must advance to a higher version"
            }
            require(migration.toVersion <= IR_SCHEMA_VERSION) {
                "Migration to ${migration.toVersion} exceeds supported version $IR_SCHEMA_VERSION"
            }
        }
    }

    fun migrate(document: JsonObject, fromVersion: Int): JsonObject {
        if (fromVersion > IR_SCHEMA_VERSION) {
            throw UnsupportedSchemaVersionException(foundVersion = fromVersion)
        }
        var version = fromVersion
        var current = document
        while (version < IR_SCHEMA_VERSION) {
            val migration = migrations.firstOrNull { it.fromVersion == version }
                ?: throw MissingSchemaMigrationException(version)
            current = migration.migrate(current).withSchemaVersion(migration.toVersion)
            version = migration.toVersion
        }
        return current
    }

    companion object {
        /** Migrates every supported older schema version to [IR_SCHEMA_VERSION]. */
        val DEFAULT: IrMigrator = IrMigrator(DocumentIrMigrations.all)
    }
}

object DocumentIrCodec {
    fun encode(document: DocumentIr, json: Json = DocumentIrJson): String =
        json.encodeToString(DocumentIr.serializer(), document)

    fun decode(
        text: String,
        json: Json = DocumentIrJson,
        migrator: IrMigrator = IrMigrator.DEFAULT,
    ): DocumentIr {
        val element = try {
            json.parseToJsonElement(text)
        } catch (error: SerializationException) {
            throw InvalidIrDocumentException("Document IR is not valid JSON", error)
        }
        val root = element as? JsonObject
            ?: throw InvalidIrDocumentException("Document IR root must be a JSON object")
        return decode(root, json, migrator)
    }

    fun decode(
        root: JsonObject,
        json: Json = DocumentIrJson,
        migrator: IrMigrator = IrMigrator.DEFAULT,
    ): DocumentIr {
        val version = (root["schemaVersion"] as? JsonPrimitive)?.intOrNull
            ?: throw MissingSchemaVersionException()
        val migrated = migrator.migrate(root, version)
        return try {
            json.decodeFromJsonElement(DocumentIr.serializer(), migrated)
        } catch (error: SerializationException) {
            throw InvalidIrDocumentException("Document IR could not be decoded", error)
        } catch (error: IllegalArgumentException) {
            throw InvalidIrDocumentException("Document IR contains invalid values", error)
        }
    }
}

private fun JsonObject.withSchemaVersion(version: Int): JsonObject =
    JsonObject(this.toMutableMap().apply { put("schemaVersion", JsonPrimitive(version)) })
