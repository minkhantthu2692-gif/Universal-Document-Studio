package com.universaldocumentstudio.app.data.project

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectSchemaExportTest {
    @Test
    fun `schema version 1 is exported with the projects table`() {
        val root = Json.parseToJsonElement(schemaFile().readText()).jsonObject
        val database = root.getValue("database").jsonObject
        assertEquals(1, database.getValue("version").jsonPrimitive.int)

        val projects = database.getValue("entities").jsonArray
            .map { it.jsonObject }
            .single { it.getValue("tableName").jsonPrimitive.content == "projects" }

        val columns = projects.getValue("fields").jsonArray
            .map { it.jsonObject.getValue("columnName").jsonPrimitive.content }
            .toSet()
        assertEquals(
            setOf("id", "name", "createdAtEpochMillis", "updatedAtEpochMillis"),
            columns,
        )

        val primaryKey = projects.getValue("primaryKey").jsonObject
            .getValue("columnNames").jsonArray
            .map { it.jsonPrimitive.content }
        assertEquals(listOf("id"), primaryKey)

        val indices = projects.getValue("indices").jsonArray
            .map { it.jsonObject.getValue("name").jsonPrimitive.content }
        assertTrue(indices.contains("index_projects_updatedAtEpochMillis"))
    }

    private fun schemaFile(): File {
        val relative = "schemas/com.universaldocumentstudio.app.data.project.StudioDatabase/1.json"
        return listOf(File(relative), File("app/$relative"))
            .firstOrNull(File::isFile)
            ?: error("Exported Room schema not found at $relative; run the build with KSP first")
    }
}
