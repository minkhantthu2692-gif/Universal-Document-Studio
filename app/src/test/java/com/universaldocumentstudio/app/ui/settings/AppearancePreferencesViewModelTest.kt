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
import kotlinx.coroutines.CancellationException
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
    fun `loads persisted theme dynamic color icon shape and motion without pending changes`() {
        repository.current.value = AppSettings(
            themeMode = ThemePreference.DARK,
            dynamicColorEnabled = false,
            appIconVariant = AppIconVariant.PAPER,
            shapeProfile = ShapePreference.ROUNDED,
            motionProfile = MotionPreference.EXPRESSIVE,
        )

        val viewModel = AppearancePreferencesViewModel(repository, switcher)

        val state = viewModel.state.value
        assertFalse(state.isLoading)
        assertFalse(state.loadFailed)
        assertEquals(ThemePreference.DARK, state.draft.themeMode)
        assertFalse(state.draft.dynamicColorEnabled)
        assertEquals(AppIconVariant.PAPER, state.committed.appIconVariant)
        assertEquals(ShapePreference.ROUNDED, state.draft.shapeProfile)
        assertEquals(MotionPreference.EXPRESSIVE, state.draft.motionProfile)
        assertFalse(state.hasPendingChanges)
        assertFalse(state.canApply)
    }

    @Test
    fun `selecting options updates draft only`() {
        val viewModel = AppearancePreferencesViewModel(repository, switcher)

        viewModel.selectThemeMode(ThemePreference.DARK)
        viewModel.selectDynamicColor(false)
        viewModel.selectAppIcon(AppIconVariant.MIDNIGHT)
        viewModel.selectShapeProfile(ShapePreference.EXPRESSIVE)
        viewModel.selectMotionProfile(MotionPreference.REDUCED)

        val state = viewModel.state.value
        assertEquals(ThemePreference.DARK, state.draft.themeMode)
        assertFalse(state.draft.dynamicColorEnabled)
        assertEquals(AppIconVariant.MIDNIGHT, state.draft.appIconVariant)
        assertEquals(ShapePreference.EXPRESSIVE, state.draft.shapeProfile)
        assertEquals(MotionPreference.REDUCED, state.draft.motionProfile)
        assertEquals(ThemePreference.SYSTEM, state.committed.themeMode)
        assertTrue(state.committed.dynamicColorEnabled)
        assertEquals(AppIconVariant.STUDIO, state.committed.appIconVariant)
        assertEquals(MotionPreference.SYSTEM, state.committed.motionProfile)
        assertTrue(state.canApply)
        assertTrue(state.canCancel)
        assertEquals(0, repository.updateCount)
    }

    @Test
    fun `selecting the current theme or dynamic color is a no-op`() {
        val viewModel = AppearancePreferencesViewModel(repository, switcher)

        viewModel.selectThemeMode(ThemePreference.SYSTEM)
        viewModel.selectDynamicColor(true)

        val state = viewModel.state.value
        assertFalse(state.hasPendingChanges)
        assertFalse(state.canApply)
        assertFalse(state.canCancel)
    }

    @Test
    fun `cancel restores the committed draft`() {
        val viewModel = AppearancePreferencesViewModel(repository, switcher)
        viewModel.selectThemeMode(ThemePreference.DARK)
        viewModel.selectDynamicColor(false)
        viewModel.selectAppIcon(AppIconVariant.MIDNIGHT)
        viewModel.selectShapeProfile(ShapePreference.ROUNDED)
        viewModel.selectMotionProfile(MotionPreference.REDUCED)

        viewModel.cancelChanges()

        val state = viewModel.state.value
        assertEquals(state.committed, state.draft)
        assertEquals(ThemePreference.SYSTEM, state.draft.themeMode)
        assertTrue(state.draft.dynamicColorEnabled)
        assertEquals(MotionPreference.SYSTEM, state.draft.motionProfile)
        assertFalse(state.hasPendingChanges)
        assertEquals(0, repository.updateCount)
    }

    @Test
    fun `reset sets draft defaults without persisting`() {
        repository.current.value = AppSettings(
            themeMode = ThemePreference.DARK,
            dynamicColorEnabled = false,
            appIconVariant = AppIconVariant.MIDNIGHT,
            shapeProfile = ShapePreference.EXPRESSIVE,
            motionProfile = MotionPreference.EXPRESSIVE,
        )
        val viewModel = AppearancePreferencesViewModel(repository, switcher)

        viewModel.resetToDefaults()

        val state = viewModel.state.value
        assertEquals(AppearanceSelection.Default, state.draft)
        assertEquals(ThemePreference.DARK, state.committed.themeMode)
        assertFalse(state.committed.dynamicColorEnabled)
        assertEquals(AppIconVariant.MIDNIGHT, state.committed.appIconVariant)
        assertEquals(MotionPreference.EXPRESSIVE, state.committed.motionProfile)
        assertTrue(state.hasPendingChanges)
        assertEquals(0, repository.updateCount)
    }

    @Test
    fun `apply persists theme dynamic color icon shape and motion and refreshes the launcher`() =
        runTest(dispatcher) {
            repository.current.value = AppSettings(
                themeMode = ThemePreference.LIGHT,
                dynamicColorEnabled = true,
                motionProfile = MotionPreference.REDUCED,
                soundEffectsEnabled = true,
                hapticsEnabled = false,
                notificationsEnabled = true,
            )
            val viewModel = AppearancePreferencesViewModel(repository, switcher)
            viewModel.selectThemeMode(ThemePreference.DARK)
            viewModel.selectDynamicColor(false)
            viewModel.selectAppIcon(AppIconVariant.MIDNIGHT)
            viewModel.selectShapeProfile(ShapePreference.EXPRESSIVE)
            viewModel.selectMotionProfile(MotionPreference.EXPRESSIVE)

            viewModel.applyChanges()

            val state = viewModel.state.value
            val persisted = repository.current.value
            assertFalse(state.isSaving)
            assertFalse(state.saveFailed)
            assertFalse(state.iconSwitchFailed)
            assertFalse(state.hasPendingChanges)
            assertEquals(ThemePreference.DARK, persisted.themeMode)
            assertFalse(persisted.dynamicColorEnabled)
            assertEquals(AppIconVariant.MIDNIGHT, persisted.appIconVariant)
            assertEquals(ShapePreference.EXPRESSIVE, persisted.shapeProfile)
            assertEquals(MotionPreference.EXPRESSIVE, persisted.motionProfile)
            assertTrue(persisted.soundEffectsEnabled)
            assertFalse(persisted.hapticsEnabled)
            assertTrue(persisted.notificationsEnabled)
            assertEquals(listOf(AppIconVariant.MIDNIGHT), switcher.applied)
        }

    @Test
    fun `theme and dynamic color only apply persists without refreshing the launcher`() =
        runTest(dispatcher) {
            repository.current.value = AppSettings(
                notificationsEnabled = true,
                soundEffectsEnabled = true,
                hapticsEnabled = false,
            )
            val viewModel = AppearancePreferencesViewModel(repository, switcher)
            viewModel.selectThemeMode(ThemePreference.DARK)
            viewModel.selectDynamicColor(false)

            viewModel.applyChanges()

            val state = viewModel.state.value
            val persisted = repository.current.value
            assertFalse(state.isSaving)
            assertFalse(state.hasPendingChanges)
            assertFalse(state.canApply)
            assertEquals(ThemePreference.DARK, persisted.themeMode)
            assertFalse(persisted.dynamicColorEnabled)
            assertEquals(AppIconVariant.STUDIO, persisted.appIconVariant)
            assertTrue(persisted.notificationsEnabled)
            assertTrue(persisted.soundEffectsEnabled)
            assertFalse(persisted.hapticsEnabled)
            assertTrue(switcher.applied.isEmpty())
            assertEquals(1, repository.updateCount)
        }

    @Test
    fun `shape and motion only apply does not refresh the launcher`() = runTest(dispatcher) {
        val viewModel = AppearancePreferencesViewModel(repository, switcher)
        viewModel.selectShapeProfile(ShapePreference.ROUNDED)
        viewModel.selectMotionProfile(MotionPreference.REDUCED)

        viewModel.applyChanges()

        assertEquals(ShapePreference.ROUNDED, repository.current.value.shapeProfile)
        assertEquals(MotionPreference.REDUCED, repository.current.value.motionProfile)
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
    fun `theme save failure keeps the draft and skips the launcher`() = runTest(dispatcher) {
        repository.updateFailure = IOException("disk full")
        val viewModel = AppearancePreferencesViewModel(repository, switcher)
        viewModel.selectThemeMode(ThemePreference.DARK)
        viewModel.selectDynamicColor(false)

        viewModel.applyChanges()

        val state = viewModel.state.value
        assertTrue(state.saveFailed)
        assertFalse(state.isSaving)
        assertEquals(ThemePreference.DARK, state.draft.themeMode)
        assertFalse(state.draft.dynamicColorEnabled)
        assertEquals(ThemePreference.SYSTEM, state.committed.themeMode)
        assertTrue(state.committed.dynamicColorEnabled)
        assertEquals(AppSettings.Default, repository.current.value)
        assertTrue(switcher.applied.isEmpty())
    }

    @Test
    fun `cancellation during save is not reported as a save failure`() = runTest(dispatcher) {
        repository.updateFailure = CancellationException("cancelled")
        val viewModel = AppearancePreferencesViewModel(repository, switcher)
        viewModel.selectThemeMode(ThemePreference.DARK)

        viewModel.applyChanges()

        val state = viewModel.state.value
        assertFalse(state.saveFailed)
        assertFalse(state.isSaving)
        assertEquals(ThemePreference.DARK, state.draft.themeMode)
        assertEquals(ThemePreference.SYSTEM, state.committed.themeMode)
        assertEquals(AppSettings.Default, repository.current.value)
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
