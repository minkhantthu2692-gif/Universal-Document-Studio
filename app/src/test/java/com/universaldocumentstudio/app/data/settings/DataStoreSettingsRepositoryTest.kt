package com.universaldocumentstudio.app.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.universaldocumentstudio.app.domain.settings.AppIconVariant
import com.universaldocumentstudio.app.domain.settings.AppSettings
import com.universaldocumentstudio.app.domain.settings.MotionPreference
import com.universaldocumentstudio.app.domain.settings.ShapePreference
import com.universaldocumentstudio.app.domain.settings.ThemePreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DataStoreSettingsRepositoryTest {
    private val dataStore = FakeDataStore()
    private val repository = DataStoreSettingsRepository(dataStore, Dispatchers.Unconfined)

    @Test
    fun `an empty store emits defaults`() = runTest {
        assertEquals(AppSettings.Default, repository.settings.first())
    }

    @Test
    fun `update persists values and the flow emits them`() = runTest {
        val updated = repository.update { current ->
            current.copy(
                themeMode = ThemePreference.DARK,
                appIconVariant = AppIconVariant.PAPER,
                shapeProfile = ShapePreference.ROUNDED,
                motionProfile = MotionPreference.EXPRESSIVE,
                notificationsEnabled = true,
            )
        }

        assertEquals(ThemePreference.DARK, updated.themeMode)
        assertEquals(updated, repository.settings.first())
        assertEquals(AppIconVariant.PAPER, repository.settings.first().appIconVariant)
        assertEquals(ShapePreference.ROUNDED, repository.settings.first().shapeProfile)
    }

    @Test
    fun `update receives the currently persisted values`() = runTest {
        repository.update { it.copy(soundEffectsEnabled = true) }

        val updated = repository.update { it.copy(hapticsEnabled = false) }

        assertTrue(updated.soundEffectsEnabled)
        assertEquals(false, updated.hapticsEnabled)
    }

    @Test
    fun `a throwing transform leaves the stored settings untouched`() = runTest {
        repository.update { it.copy(themeMode = ThemePreference.LIGHT) }

        val failure = runCatching {
            repository.update { throw IllegalStateException("boom") }
        }

        assertTrue(failure.isFailure)
        assertEquals(ThemePreference.LIGHT, repository.settings.first().themeMode)
    }

    @Test
    fun `reset restores every default`() = runTest {
        repository.update {
            it.copy(
                themeMode = ThemePreference.DARK,
                appIconVariant = AppIconVariant.MIDNIGHT,
                dynamicColorEnabled = false,
                shapeProfile = ShapePreference.EXPRESSIVE,
                notificationsEnabled = true,
            )
        }

        val reset = repository.reset()

        assertEquals(AppSettings.Default, reset)
        assertEquals(AppSettings.Default, repository.settings.first())
    }

    @Test
    fun `corrupt stored json falls back to defaults and can be repaired`() = runTest {
        dataStore.seedRaw("{not json")

        assertEquals(AppSettings.Default, repository.settings.first())

        val repaired = repository.update { it.copy(themeMode = ThemePreference.LIGHT) }

        assertEquals(ThemePreference.LIGHT, repaired.themeMode)
        assertEquals(ThemePreference.LIGHT, repository.settings.first().themeMode)
    }

    private fun FakeDataStore.seedRaw(json: String) {
        val preferences = emptyPreferences().toMutablePreferences().apply {
            this[SettingsKeys.JSON] = json
        }
        seed(preferences)
    }

    private class FakeDataStore(initial: Preferences = emptyPreferences()) : DataStore<Preferences> {
        private val state = MutableStateFlow(initial)

        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val updated = transform(state.value)
            state.value = updated
            return updated
        }

        fun seed(preferences: Preferences) {
            state.value = preferences
        }
    }
}
