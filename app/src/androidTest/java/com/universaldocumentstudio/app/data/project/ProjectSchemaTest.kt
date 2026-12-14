package com.universaldocumentstudio.app.data.project

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Schema/migration harness for the local database.
 *
 * Version 1 is the initial schema, so there is no historical migration to exercise yet. This test
 * opens the exported schema through [MigrationTestHelper] so a future version bump must add real
 * migration tests instead of relying on destructive fallback.
 */
@RunWith(AndroidJUnit4::class)
class ProjectSchemaTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        StudioDatabase::class.java,
    )

    @After
    fun tearDown() {
        InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(TEST_DB)
    }

    @Test
    fun version1SchemaCreatesTheProjectsTable() {
        helper.createDatabase(TEST_DB, 1).use { database ->
            database.execSQL(
                "INSERT INTO projects (id, name, createdAtEpochMillis, updatedAtEpochMillis) " +
                    "VALUES ('project-1', 'Report', 1000, 1000)",
            )

            database.query("SELECT name FROM projects WHERE id = 'project-1'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Report", cursor.getString(0))
            }

            database.query(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'projects'",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
            }
        }
    }

    private companion object {
        const val TEST_DB = "project-schema-test.db"
    }
}
