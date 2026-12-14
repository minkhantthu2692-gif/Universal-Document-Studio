package com.universaldocumentstudio.app.data.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universaldocumentstudio.app.domain.settings.AppSettings
import com.universaldocumentstudio.app.domain.settings.ShapePreference
import com.universaldocumentstudio.app.domain.settings.ThemePreference
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented coverage for the real preferences DataStore. Compiles as part of
 * `:app:assembleDebugAndroidTest`; executing it requires a device or emulator.
 */
@RunWith(AndroidJUnit4::class)
class DataStoreSettingsPersistenceTest {
    private lateinit var scope: CoroutineScope
    private lateinit var file: File
    private lateinit var repository: DataStoreSettingsRepository

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        file = File(context.cacheDir, "settings-test-${UUID.randomUUID()}.preferences_pb")
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        repository = DataStoreSettingsRepository(dataStore, Dispatchers.IO)
    }

    @After
    fun tearDown() {
        scope.cancel()
        file.delete()
    }

    @Test
    fun defaultsAreEmittedForANewFile() = runBlocking {
        assertEquals(AppSettings.Default, repository.settings.first())
    }

    @Test
    fun updatePersistsToTheDataStoreFile() = runBlocking {
        val updated = repository.update {
            it.copy(themeMode = ThemePreference.DARK, notificationsEnabled = true)
        }

        assertEquals(ThemePreference.DARK, repository.settings.first().themeMode)
        assertTrue(updated.notificationsEnabled)
        assertTrue(file.exists())
    }

    @Test
    fun resetRestoresDefaultsOnDisk() = runBlocking {
        repository.update { it.copy(shapeProfile = ShapePreference.EXPRESSIVE) }

        repository.reset()

        assertEquals(AppSettings.Default, repository.settings.first())
    }
}
