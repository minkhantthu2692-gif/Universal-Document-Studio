package com.universaldocumentstudio.app.domain.ir

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DocumentIrVersioningTest {
    private val fixture = DocumentIrTestFixtures.sampleDocument()

    @Test
    fun `newer schema version is rejected`() {
        val root = withSchemaVersion(IR_SCHEMA_VERSION + 1)

        val error = assertThrows(UnsupportedSchemaVersionException::class.java) {
            DocumentIrCodec.decode(root)
        }

        assertEquals(IR_SCHEMA_VERSION + 1, error.foundVersion)
    }

    @Test
    fun `missing schema version is rejected`() {
        val root = Json.parseToJsonElement(DocumentIrCodec.encode(fixture)).jsonObject
        val withoutVersion = JsonObject(root - "schemaVersion")

        assertThrows(MissingSchemaVersionException::class.java) {
            DocumentIrCodec.decode(withoutVersion)
        }
    }

    @Test
    fun `invalid json is rejected`() {
        assertThrows(InvalidIrDocumentException::class.java) {
            DocumentIrCodec.decode("not-json")
        }
    }

    @Test
    fun `non object root is rejected`() {
        assertThrows(InvalidIrDocumentException::class.java) {
            DocumentIrCodec.decode("[]")
        }
    }

    @Test
    fun `missing required fields are reported as invalid`() {
        assertThrows(InvalidIrDocumentException::class.java) {
            DocumentIrCodec.decode("""{"schemaVersion":$IR_SCHEMA_VERSION}""")
        }
    }

    @Test
    fun `older version without a migration is rejected`() {
        val root = withSchemaVersion(IR_SCHEMA_VERSION - 1)

        assertThrows(MissingSchemaMigrationException::class.java) {
            DocumentIrCodec.decode(root)
        }
    }

    @Test
    fun `registered migration upgrades an older document`() {
        val root = withSchemaVersion(0)
        val migrator = IrMigrator(
            listOf(
                object : SchemaMigration {
                    override val fromVersion: Int = 0
                    override val toVersion: Int = IR_SCHEMA_VERSION

                    override fun migrate(document: JsonObject): JsonObject =
                        JsonObject(
                            document.toMutableMap().apply {
                                put("title", JsonPrimitive("Migrated title"))
                            },
                        )
                },
            ),
        )

        val decoded = DocumentIrCodec.decode(root, migrator = migrator)

        assertEquals(IR_SCHEMA_VERSION, decoded.schemaVersion)
        assertEquals("Migrated title", decoded.title)
    }

    @Test
    fun `duplicate migrations are rejected`() {
        val duplicate = object : SchemaMigration {
            override val fromVersion: Int = 0
            override val toVersion: Int = IR_SCHEMA_VERSION
            override fun migrate(document: JsonObject): JsonObject = document
        }

        assertThrows(IllegalArgumentException::class.java) {
            IrMigrator(listOf(duplicate, duplicate))
        }
    }

    @Test
    fun `migration must advance the schema version`() {
        val stalled = object : SchemaMigration {
            override val fromVersion: Int = IR_SCHEMA_VERSION
            override val toVersion: Int = IR_SCHEMA_VERSION
            override fun migrate(document: JsonObject): JsonObject = document
        }

        assertThrows(IllegalArgumentException::class.java) {
            IrMigrator(listOf(stalled))
        }
    }

    @Test
    fun `migration cannot exceed the supported version`() {
        val tooFar = object : SchemaMigration {
            override val fromVersion: Int = 0
            override val toVersion: Int = IR_SCHEMA_VERSION + 1
            override fun migrate(document: JsonObject): JsonObject = document
        }

        assertThrows(IllegalArgumentException::class.java) {
            IrMigrator(listOf(tooFar))
        }
    }

    private fun withSchemaVersion(version: Int): JsonObject {
        val root = Json.parseToJsonElement(DocumentIrCodec.encode(fixture)).jsonObject
        return JsonObject(
            root.toMutableMap().apply {
                put("schemaVersion", JsonPrimitive(version))
            },
        )
    }
}
