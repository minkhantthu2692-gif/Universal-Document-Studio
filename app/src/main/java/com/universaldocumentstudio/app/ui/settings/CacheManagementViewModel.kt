package com.universaldocumentstudio.app.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.universaldocumentstudio.app.data.cache.FileCacheManager
import com.universaldocumentstudio.app.domain.cache.CacheCategory
import com.universaldocumentstudio.app.domain.cache.CacheClearResult
import com.universaldocumentstudio.app.domain.cache.CacheFailureReason
import com.universaldocumentstudio.app.domain.cache.CacheManager
import com.universaldocumentstudio.app.domain.cache.CacheUsageResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * State holder for cache sizes, category selection and selected-category clearing.
 *
 * Measurement and deletion run off the main thread in the data layer. Only one clear can run at a
 * time, selection survives partial failures for retry, and usage is re-measured after clearing.
 */
class CacheManagementViewModel(
    private val cacheManager: CacheManager,
) : ViewModel() {
    private val _state = MutableStateFlow(CacheManagementUiState(isLoading = true))
    val state: StateFlow<CacheManagementUiState> = _state.asStateFlow()

    init {
        loadUsageInternal()
    }

    fun refreshUsage() {
        val current = _state.value
        if (current.isLoading || current.isClearing) return
        loadUsageInternal()
    }

    fun onToggleCategory(category: CacheCategory, selected: Boolean) {
        val current = _state.value
        if (!current.canModifySelection || !current.isSelectable(category)) return
        _state.update {
            it.copy(
                selectedCategories = if (selected) {
                    it.selectedCategories + category
                } else {
                    it.selectedCategories - category
                },
                message = null,
                clearedNotice = null,
            )
        }
    }

    fun requestClearSelected() {
        val current = _state.value
        if (!current.canClear || current.showClearConfirmation) return
        _state.update {
            it.copy(
                showClearConfirmation = true,
                message = null,
                clearedNotice = null,
            )
        }
    }

    fun dismissClearConfirmation() {
        if (_state.value.isClearing) return
        _state.update { it.copy(showClearConfirmation = false) }
    }

    fun dismissMessage() {
        _state.update { it.copy(message = null) }
    }

    fun dismissClearedNotice() {
        _state.update { it.copy(clearedNotice = null) }
    }

    fun confirmClearSelected() {
        val current = _state.value
        if (!current.canClear) {
            _state.update { it.copy(showClearConfirmation = false) }
            return
        }
        val selected = current.selectedCategories
            .filter { current.isSelectable(it) }
            .toSet()
        if (selected.isEmpty()) {
            _state.update { it.copy(showClearConfirmation = false) }
            return
        }
        _state.update {
            it.copy(
                isClearing = true,
                showClearConfirmation = false,
                message = null,
                clearedNotice = null,
            )
        }
        viewModelScope.launch {
            val result = try {
                cacheManager.clear(selected)
            } catch (cancelled: CancellationException) {
                _state.update { it.copy(isClearing = false, showClearConfirmation = false) }
                throw cancelled
            } catch (error: Exception) {
                CacheClearResult.Failure(CacheFailureReason.UNAVAILABLE)
            }
            when (result) {
                is CacheClearResult.Failure -> _state.update {
                    it.copy(
                        isClearing = false,
                        showClearConfirmation = false,
                        message = CacheManagementMessage.CLEAR_FAILED,
                    )
                }

                is CacheClearResult.Completed -> {
                    val outcome = result.outcome
                    _state.update { state ->
                        state.copy(
                            isClearing = false,
                            showClearConfirmation = false,
                            selectedCategories = if (outcome.isPartialFailure) {
                                selected - outcome.clearedCategories
                            } else {
                                emptySet()
                            },
                            message = if (!outcome.isPartialFailure) {
                                null
                            } else if (outcome.clearedCategories.isEmpty()) {
                                CacheManagementMessage.CLEAR_FAILED
                            } else {
                                CacheManagementMessage.CLEAR_PARTIAL
                            },
                            clearedNotice = if (outcome.isPartialFailure) {
                                null
                            } else {
                                CacheClearedNotice(outcome.freedBytes)
                            },
                        )
                    }
                    loadUsageInternal()
                }
            }
        }
    }

    private fun loadUsageInternal() {
        _state.update { it.copy(isLoading = true, usageFailed = false) }
        viewModelScope.launch {
            val result = try {
                cacheManager.measure()
            } catch (cancelled: CancellationException) {
                _state.update { it.copy(isLoading = false) }
                throw cancelled
            } catch (error: Exception) {
                CacheUsageResult.Failure(CacheFailureReason.UNAVAILABLE)
            }
            when (result) {
                is CacheUsageResult.Success -> _state.update { state ->
                    val selectable = result.usage.items
                        .filterNot { it.isEmpty }
                        .map { it.category }
                        .toSet()
                    state.copy(
                        isLoading = false,
                        usage = result.usage,
                        usageFailed = false,
                        selectedCategories = state.selectedCategories.intersect(selectable),
                    )
                }

                is CacheUsageResult.Failure -> _state.update { state ->
                    state.copy(
                        isLoading = false,
                        usage = null,
                        usageFailed = true,
                        selectedCategories = emptySet(),
                    )
                }
            }
        }
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            return viewModelFactory {
                initializer {
                    CacheManagementViewModel(
                        cacheManager = FileCacheManager.create(appContext),
                    )
                }
            }
        }
    }
}
