package com.universaldocumentstudio.app.ui.settings

import com.universaldocumentstudio.app.domain.settings.AppSettings
import com.universaldocumentstudio.app.domain.settings.LanguagePreference
import com.universaldocumentstudio.app.domain.settings.SettingsRepository
import com.universaldocumentstudio.app.domain.settings.ShapePreference
import com.universaldocumentstudio.app.domain.settings.ThemePreference
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LanguageSettingsViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val repository = FakeSettingsRepository()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `loads persisted language without errors`() {
        repository.current.value = AppSettings(language = LanguagePreference.ENGLISH)

        val viewModel = LanguageSettingsViewModel(repository)

        val state = viewModel.state.value
        assertFalse(state.isLoading)
        assertFalse(state.loadFailed)
        assertEquals(LanguagePreference.ENGLISH, state.selectedLanguage)
        assertTrue(state.canChoose)
    }

    @Test
    fun `defaults to system language when nothing is stored`() {
        val viewModel = LanguageSettingsViewModel(repository)

        assertEquals(LanguagePreference.SYSTEM, viewModel.state.value.selectedLanguage)
    }

    @Test
    fun `selecting language persists only the language field`() {
        repository.current.value = AppSettings(
            themeMode = ThemePreference.DARK,
            shapeProfile = ShapePreference.ROUNDED,
            language = LanguagePreference.SYSTEM,
        )
        val viewModel = LanguageSettingsViewModel(repository)

        viewModel.selectLanguage(LanguagePreference.MYANMAR)

        val state = viewModel.state.value
        assertEquals(LanguagePreference.MYANMAR, state.selectedLanguage)
        assertFalse(state.isSaving)
        assertFalse(state.saveFailed)
        assertEquals(1, repository.updateCount)
        val persisted = repository.current.value
        assertEquals(LanguagePreference.MYANMAR, persisted.language)
        assertEquals(ThemePreference.DARK, persisted.themeMode)
        assertEquals(ShapePreference.ROUNDED, persisted.shapeProfile)
    }

    @Test
    fun `selecting the current language does nothing`() {
        repository.current.value = AppSettings(language = LanguagePreference.SYSTEM)
        val viewModel = LanguageSettingsViewModel(repository)

        viewModel.selectLanguage(LanguagePreference.SYSTEM)

        assertEquals(0, repository.updateCount)
        assertFalse(viewModel.state.value.isSaving)
    }

    @Test
    fun `save failure keeps the previous selection and retry succeeds`() {
        repository.updateFailure = IOException("disk full")
        val viewModel = LanguageSettingsViewModel(repository)

        viewModel.selectLanguage(LanguagePreference.ENGLISH)

        val failed = viewModel.state.value
        assertFalse(failed.isSaving)
        assertTrue(failed.saveFailed)
        assertEquals(LanguagePreference.SYSTEM, failed.selectedLanguage)
        assertEquals(1, repository.updateCount)

        repository.updateFailure = null
        viewModel.selectLanguage(LanguagePreference.ENGLISH)

        val recovered = viewModel.state.value
        assertEquals(LanguagePreference.ENGLISH, recovered.selectedLanguage)
        assertFalse(recovered.saveFailed)
        assertEquals(2, repository.updateCount)
    }

    @Test
    fun `load failure blocks selection and retry recovers`() {
        val retryRepository = FakeRetryRepository()
        val viewModel = LanguageSettingsViewModel(retryRepository)

        assertTrue(viewModel.state.value.loadFailed)
        assertFalse(viewModel.state.value.canChoose)

        viewModel.selectLanguage(LanguagePreference.MYANMAR)

        assertEquals(0, retryRepository.updateCount)

        viewModel.retryLoad()

        val recovered = viewModel.state.value
        assertFalse(recovered.isLoading)
        assertFalse(recovered.loadFailed)
        assertEquals(LanguagePreference.SYSTEM, recovered.selectedLanguage)
        assertTrue(recovered.canChoose)
    }

    private class FakeSettingsRepository : SettingsRepository {
        val current = MutableStateFlow(AppSettings.Default)
        var updateFailure: Exception? = null
        var updateCount: Int = 0

        override val settings: Flow<AppSettings> = current

        override suspend fun update(transform: (AppSettings) -> AppSettings): AppSettings {
            updateCount += 1
            updateFailure?.let { throw it }
            val updated = transform(current.value)
            current.value = updated
            return updated
        }

        override suspend fun reset(): AppSettings {
            current.value = AppSettings.Default
            return AppSettings.Default
        }
    }

    private class FakeRetryRepository : SettingsRepository {
        private var attempts = 0
        var updateCount: Int = 0

        override val settings: Flow<AppSettings> = flow {
            attempts += 1
            if (attempts == 1) throw IOException("temporary read failure")
            emit(AppSettings.Default)
        }

        override suspend fun update(transform: (AppSettings) -> AppSettings): AppSettings {
            updateCount += 1
            return AppSettings.Default
        }

        override suspend fun reset(): AppSettings = AppSettings.Default
    }
}
