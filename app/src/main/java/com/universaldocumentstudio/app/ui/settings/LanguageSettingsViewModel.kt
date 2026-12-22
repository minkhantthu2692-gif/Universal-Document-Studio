package com.universaldocumentstudio.app.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.universaldocumentstudio.app.data.settings.DataStoreSettingsRepository
import com.universaldocumentstudio.app.domain.settings.AppSettings
import com.universaldocumentstudio.app.domain.settings.LanguagePreference
import com.universaldocumentstudio.app.domain.settings.SettingsRepository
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
 * State holder for the persisted app language preference.
 *
 * Selecting a language persists only the language field, preserving unrelated settings. The app
 * root observes the same settings flow, so a saved change applies to app screens immediately.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LanguageSettingsViewModel(
    private val repository: SettingsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(LanguageSettingsUiState())
    val state: StateFlow<LanguageSettingsUiState> = _state.asStateFlow()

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
                            _state.update { state ->
                                if (state.isSaving) {
                                    state.copy(isLoading = false, loadFailed = false)
                                } else {
                                    state.copy(
                                        isLoading = false,
                                        loadFailed = false,
                                        selectedLanguage = settings.language,
                                        isSaving = false,
                                    )
                                }
                            }
                        },
                        onFailure = {
                            _state.update {
                                it.copy(
                                    isLoading = false,
                                    loadFailed = true,
                                    isSaving = false,
                                )
                            }
                        },
                    )
                }
        }
    }

    fun retryLoad() {
        reloads.update { it + 1 }
    }

    fun selectLanguage(language: LanguagePreference) {
        val current = _state.value
        if (!current.canChoose || current.selectedLanguage == language) return
        _state.update { it.copy(isSaving = true, saveFailed = false) }
        viewModelScope.launch {
            val saved = try {
                repository.update { settings -> settings.copy(language = language) }
            } catch (error: CancellationException) {
                _state.update { it.copy(isSaving = false) }
                throw error
            } catch (_: Exception) {
                _state.update { it.copy(isSaving = false, saveFailed = true) }
                return@launch
            }
            _state.update {
                it.copy(
                    selectedLanguage = saved.language,
                    isSaving = false,
                    saveFailed = false,
                )
            }
        }
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            return viewModelFactory {
                initializer {
                    LanguageSettingsViewModel(
                        repository = DataStoreSettingsRepository.create(appContext),
                    )
                }
            }
        }
    }
}
