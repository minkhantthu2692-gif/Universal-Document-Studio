package com.universaldocumentstudio.app.ui.settings

import com.universaldocumentstudio.app.domain.settings.AppIconSwitchFailureReason
import com.universaldocumentstudio.app.domain.settings.AppIconSwitchResult
import com.universaldocumentstudio.app.domain.settings.AppIconSwitcher
import com.universaldocumentstudio.app.domain.settings.AppIconVariant
import com.universaldocumentstudio.app.domain.settings.AppSettings
import com.universaldocumentstudio.app.domain.settings.MotionPreference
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
class AppearancePreferencesViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val repository = FakeSettingsRepository()
    private val switcher = FakeAppIconSwitcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `loads persisted icon and shape without pending changes`() {
        repository.current.value = AppSettings(
            appIconVariant = AppIconVariant.PAPER,
            shapeProfile = ShapePreference.ROUNDED,
        )

        val viewModel = AppearancePreferencesViewModel(repository, switcher)

        val state = viewModel.state.value
        assertFalse(state.isLoading)
        assertFalse(state.loadFailed)
        assertEquals(AppIconVariant.PAPER, state.committed.appIconVariant)
        assertEquals(ShapePreference.ROUNDED, state.draft.shapeProfile)
        assertFalse(state.hasPendingChanges)
        assertFalse(state.canApply)
    }

    @Test
    fun `selecting options updates draft only`() {
        val viewModel = AppearancePreferencesViewModel(repository, switcher)

        viewModel.selectAppIcon(AppIconVariant.MIDNIGHT)
        viewModel.selectShapeProfile(ShapePreference.EXPRESSIVE)

        val state = viewModel.state.value
        assertEquals(AppIconVariant.MIDNIGHT, state.draft.appIconVariant)
        assertEquals(ShapePreference.EXPRESSIVE, state.draft.shapeProfile)
        assertEquals(AppIconVariant.STUDIO, state.committed.appIconVariant)
        assertTrue(state.canApply)
        assertTrue(state.canCancel)
        assertEquals(0, repository.updateCount)
    }

    @Test
    fun `cancel restores the committed draft`() {
        val viewModel = AppearancePreferencesViewModel(repository, switcher)
        viewModel.selectAppIcon(AppIconVariant.MIDNIGHT)
        viewModel.selectShapeProfile(ShapePreference.ROUNDED)

        viewModel.cancelChanges()

        val state = viewModel.state.value
        assertEquals(state.committed, state.draft)
        assertFalse(state.hasPendingChanges)
        assertEquals(0, repository.updateCount)
    }

    @Test
    fun `reset sets draft defaults without persisting`() {
        repository.current.value = AppSettings(
            appIconVariant = AppIconVariant.MIDNIGHT,
            shapeProfile = ShapePreference.EXPRESSIVE,
        )
        val viewModel = AppearancePreferencesViewModel(repository, switcher)

        viewModel.resetToDefaults()

        val state = viewModel.state.value
        assertEquals(AppearanceSelection.Default, state.draft)
        assertEquals(AppIconVariant.MIDNIGHT, state.committed.appIconVariant)
        assertTrue(state.hasPendingChanges)
        assertEquals(0, repository.updateCount)
    }

    @Test
    fun `apply persists only icon and shape and refreshes the launcher`() = runTest(dispatcher) {
        repository.current.value = AppSettings(
            themeMode = ThemePreference.DARK,
            dynamicColorEnabled = false,
            motionProfile = MotionPreference.REDUCED,
            notificationsEnabled = true,
        )
        val viewModel = AppearancePreferencesViewModel(repository, switcher)
        viewModel.selectAppIcon(AppIconVariant.MIDNIGHT)
        viewModel.selectShapeProfile(ShapePreference.EXPRESSIVE)

        viewModel.applyChanges()

        val state = viewModel.state.value
        val persisted = repository.current.value
        assertFalse(state.isSaving)
        assertFalse(state.saveFailed)
        assertFalse(state.iconSwitchFailed)
        assertFalse(state.hasPendingChanges)
        assertEquals(AppIconVariant.MIDNIGHT, persisted.appIconVariant)
        assertEquals(ShapePreference.EXPRESSIVE, persisted.shapeProfile)
        assertEquals(ThemePreference.DARK, persisted.themeMode)
        assertFalse(persisted.dynamicColorEnabled)
        assertEquals(MotionPreference.REDUCED, persisted.motionProfile)
        assertTrue(persisted.notificationsEnabled)
        assertEquals(listOf(AppIconVariant.MIDNIGHT), switcher.applied)
    }

    @Test
    fun `shape-only apply does not refresh the launcher icon`() = runTest(dispatcher) {
        val viewModel = AppearancePreferencesViewModel(repository, switcher)
        viewModel.selectShapeProfile(ShapePreference.ROUNDED)

        viewModel.applyChanges()

        assertEquals(ShapePreference.ROUNDED, repository.current.value.shapeProfile)
        assertTrue(switcher.applied.isEmpty())
        assertFalse(viewModel.state.value.canApply)
    }

    @Test
    fun `save failure keeps the draft and skips the launcher`() = runTest(dispatcher) {
        repository.updateFailure = IOException("disk full")
        val viewModel = AppearancePreferencesViewModel(repository, switcher)
        viewModel.selectAppIcon(AppIconVariant.PAPER)

        viewModel.applyChanges()

        val state = viewModel.state.value
        assertTrue(state.saveFailed)
        assertFalse(state.isSaving)
        assertEquals(AppIconVariant.PAPER, state.draft.appIconVariant)
        assertEquals(AppIconVariant.STUDIO, state.committed.appIconVariant)
        assertEquals(AppIconVariant.STUDIO, repository.current.value.appIconVariant)
        assertTrue(switcher.applied.isEmpty())
    }

    @Test
    fun `icon switch failure persists the preference and retry clears it`() = runTest(dispatcher) {
        switcher.result = AppIconSwitchResult.Failure(AppIconSwitchFailureReason.DENIED)
        val viewModel = AppearancePreferencesViewModel(repository, switcher)
        viewModel.selectAppIcon(AppIconVariant.PAPER)

        viewModel.applyChanges()

        var state = viewModel.state.value
        assertEquals(AppIconVariant.PAPER, repository.current.value.appIconVariant)
        assertTrue(state.iconSwitchFailed)
        assertFalse(state.canApply)

        switcher.result = AppIconSwitchResult.Success
        viewModel.retryIconSwitch()

        state = viewModel.state.value
        assertFalse(state.iconSwitchFailed)
        assertEquals(
            listOf(AppIconVariant.PAPER, AppIconVariant.PAPER),
            switcher.applied,
        )
        assertEquals(1, repository.updateCount)
    }

    @Test
    fun `launcher exception is reported as a switch failure`() = runTest(dispatcher) {
        switcher.failure = IllegalStateException("launcher unavailable")
        val viewModel = AppearancePreferencesViewModel(repository, switcher)
        viewModel.selectAppIcon(AppIconVariant.MIDNIGHT)

        viewModel.applyChanges()

        assertEquals(AppIconVariant.MIDNIGHT, repository.current.value.appIconVariant)
        assertTrue(viewModel.state.value.iconSwitchFailed)
        assertFalse(viewModel.state.value.isSaving)
    }

    @Test
    fun `retry load recovers after a read failure`() {
        val retryRepository = FakeRetryRepository()
        val viewModel = AppearancePreferencesViewModel(retryRepository, switcher)
        assertTrue(viewModel.state.value.loadFailed)
        assertFalse(viewModel.state.value.isLoading)

        viewModel.retryLoad()

        assertFalse(viewModel.state.value.loadFailed)
        assertFalse(viewModel.state.value.isLoading)
        assertEquals(AppIconVariant.STUDIO, viewModel.state.value.draft.appIconVariant)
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

        override val settings: Flow<AppSettings> = flow {
            attempts += 1
            if (attempts == 1) throw IOException("temporary read failure")
            emit(AppSettings.Default)
        }

        override suspend fun update(transform: (AppSettings) -> AppSettings): AppSettings =
            AppSettings.Default

        override suspend fun reset(): AppSettings = AppSettings.Default
    }

    private class FakeAppIconSwitcher : AppIconSwitcher {
        val applied = mutableListOf<AppIconVariant>()
        var result: AppIconSwitchResult = AppIconSwitchResult.Success
        var failure: Exception? = null

        override suspend fun apply(variant: AppIconVariant): AppIconSwitchResult {
            applied += variant
            failure?.let { throw it }
            return result
        }
    }
}
