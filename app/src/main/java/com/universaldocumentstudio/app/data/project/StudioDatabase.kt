package com.universaldocumentstudio.app.data.project

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Local SQLite database.
 *
 * Migrations are explicit: destructive fallback is intentionally not configured, so a missing
 * migration fails loudly instead of deleting user projects. Every schema version is exported to
 * `app/schemas` and committed.
 */
@Database(
    entities = [ProjectEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class StudioDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao

    companion object {
        const val FILE_NAME = "studio.db"

        @Volatile
        private var instance: StudioDatabase? = null

        fun create(context: Context): StudioDatabase = Room.databaseBuilder(
            context.applicationContext,
            StudioDatabase::class.java,
            FILE_NAME,
        ).build()

        /**
         * Process-wide database instance.
         *
         * Room recommends a single instance per process; sharing one avoids duplicate connection
         * pools and keeps Flow invalidation consistent across the UI. Tests keep using
         * [Room.inMemoryDatabaseBuilder] and never touch this holder.
         */
        fun getInstance(context: Context): StudioDatabase =
            instance ?: synchronized(this) {
                instance ?: create(context).also { instance = it }
            }
    }
}
