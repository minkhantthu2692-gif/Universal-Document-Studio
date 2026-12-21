package com.universaldocumentstudio.app.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.universaldocumentstudio.app.data.settings.AndroidAppIconSwitcher
import com.universaldocumentstudio.app.data.settings.DataStoreSettingsRepository
import com.universaldocumentstudio.app.domain.settings.AppIconSwitchResult
import com.universaldocumentstudio.app.domain.settings.AppIconSwitcher
import com.universaldocumentstudio.app.domain.settings.AppIconVariant
import com.universaldocumentstudio.app.domain.settings.AppSettings
import com.universaldocumentstudio.app.domain.settings.MotionPreference
import com.universaldocumentstudio.app.domain.settings.SettingsRepository
import com.universaldocumentstudio.app.domain.settings.ShapePreference
import com.universaldocumentstudio.app.domain.settings.ThemePreference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * State holder for theme, dynamic color, app icon, shape and motion preferences.
 *
 * Draft edits stay local to the screen preview until Apply. Apply persists only those appearance
 * fields so unrelated settings such as notifications are preserved. Launcher icon refresh happens
 * after persistence and is reported separately because launchers may cache or reject it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AppearancePreferencesViewModel(
    private val repository: SettingsRepository,
    private val iconSwitcher: AppIconSwitcher,
) : ViewModel() {
    private val _state = MutableStateFlow(AppearancePreferencesUiState())
    val state: StateFlow<AppearancePreferencesUiState> = _state.asStateFlow()

    private val reloads = MutableStateFlow(0)

    init {
        viewModelScope.launch {
            reloads
                .flatMapLatest {
                    repository.settings
                        .onStart {
                            _state.update { it.copy(isLoading = true, loadFailed = false) }
                        }
                        .map<AppSettings, Result<AppSettings>> { Result.success(it) }
                        .catch { error ->
                            if (error is CancellationException) throw error
                            emit(Result.failure(error))
                        }
                }
                .collect { result ->
                    result.fold(
                        onSuccess = { settings ->
                            val selection = settings.toSelection()
                            _state.update { state ->
                                when {
                                    state.isSaving -> state.copy(
                                        isLoading = false,
                                        loadFailed = false,
                                    )

                                    state.hasPendingChanges -> state.copy(
                                        committed = selection,
                                        isLoading = false,
                                        loadFailed = false,
                                    )

                                    else -> state.copy(
                                        committed = selection,
                                        draft = selection,
                                        isLoading = false,
                                        loadFailed = false,
                                    )
                                }
                            }
                        },
                        onFailure = {
                            _state.update { it.copy(isLoading = false, loadFailed = true) }
                        },
                    )
                }
        }
    }

    fun retryLoad() {
        reloads.update { it + 1 }
    }

    fun selectAppIcon(variant: AppIconVariant) {
        val current = _state.value
        if (current.isLoading || current.loadFailed || current.isSaving) return
        if (current.draft.appIconVariant == variant) return
        _state.update {
            it.copy(
                draft = it.draft.copy(appIconVariant = variant),
                saveFailed = false,
            )
        }
    }

    fun selectShapeProfile(profile: ShapePreference) {
        val current = _state.value
        if (current.isLoading || current.loadFailed || current.isSaving) return
        if (current.draft.shapeProfile == profile) return
        _state.update {
            it.copy(
                draft = it.draft.copy(shapeProfile = profile),
                saveFailed = false,
            )
        }
    }

    fun selectMotionProfile(profile: MotionPreference) {
        val current = _state.value
        if (current.isLoading || current.loadFailed || current.isSaving) return
        if (current.draft.motionProfile == profile) return
        _state.update {
            it.copy(
                draft = it.draft.copy(motionProfile = profile),
                saveFailed = false,
            )
        }
    }

    fun selectThemeMode(mode: ThemePreference) {
        val current = _state.value
        if (current.isLoading || current.loadFailed || current.isSaving) return
        if (current.draft.themeMode == mode) return
        _state.update {
            it.copy(
                draft = it.draft.copy(themeMode = mode),
                saveFailed = false,
            )
        }
    }

    fun selectDynamicColor(enabled: Boolean) {
        val current = _state.value
        if (current.isLoading || current.loadFailed || current.isSaving) return
        if (current.draft.dynamicColorEnabled == enabled) return
        _state.update {
            it.copy(
                draft = it.draft.copy(dynamicColorEnabled = enabled),
                saveFailed = false,
            )
        }
    }

    fun cancelChanges() {
        val current = _state.value
        if (!current.canCancel) return
        _state.update {
            it.copy(
                draft = it.committed,
                saveFailed = false,
            )
        }
    }

    fun resetToDefaults() {
        val current = _state.value
        if (current.isLoading || current.loadFailed || current.isSaving) return
        _state.update {
            it.copy(
                draft = AppearanceSelection.Default,
                saveFailed = false,
            )
        }
    }

    fun applyChanges() {
        val current = _state.value
        if (!current.canApply) return
        val target = current.draft
        val shouldSyncIcon =
            target.appIconVariant != current.committed.appIconVariant || current.iconSwitchFailed

        _state.update { it.copy(isSaving = true, saveFailed = false) }
        viewModelScope.launch {
            val saved = try {
                repository.update { settings ->
                    settings.copy(
                        appIconVariant = target.appIconVariant,
                        shapeProfile = target.shapeProfile,
                        motionProfile = target.motionProfile,
                        themeMode = target.themeMode,
                        dynamicColorEnabled = target.dynamicColorEnabled,
                    )
                }
            } catch (error: CancellationException) {
                _state.update { it.copy(isSaving = false) }
                throw error
            } catch (error: Exception) {
                _state.update { it.copy(isSaving = false, saveFailed = true) }
                return@launch
            }

            val savedSelection = saved.toSelection()
            _state.update {
                it.copy(
                    committed = savedSelection,
                    draft = savedSelection,
                    saveFailed = false,
                )
            }
            val iconFailed = if (shouldSyncIcon) {
                try {
                    switchIcon(savedSelection.appIconVariant)
                } catch (error: CancellationException) {
                    _state.update { it.copy(isSaving = false) }
                    throw error
                }
            } else {
                false
            }
            _state.update {
                it.copy(
                    isSaving = false,
                    iconSwitchFailed = iconFailed,
                )
            }
        }
    }

    fun retryIconSwitch() {
        val current = _state.value
        if (!current.iconSwitchFailed || current.isLoading || current.isSaving) return
        _state.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            val failed = try {
                switchIcon(current.committed.appIconVariant)
            } catch (error: CancellationException) {
                _state.update { it.copy(isSaving = false) }
                throw error
            }
            _state.update {
                it.copy(
                    isSaving = false,
                    iconSwitchFailed = failed,
                )
            }
        }
    }

    private suspend fun switchIcon(variant: AppIconVariant): Boolean = try {
        iconSwitcher.apply(variant) is AppIconSwitchResult.Failure
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        true
    }

    private fun AppSettings.toSelection(): AppearanceSelection = AppearanceSelection(
        appIconVariant = appIconVariant,
        shapeProfile = shapeProfile,
        motionProfile = motionProfile,
        themeMode = themeMode,
        dynamicColorEnabled = dynamicColorEnabled,
    )

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val appContext = context.applicationContext
                AppearancePreferencesViewModel(
                    repository = DataStoreSettingsRepository.create(appContext),
                    iconSwitcher = AndroidAppIconSwitcher(appContext),
                )
            }
        }
    }
}
