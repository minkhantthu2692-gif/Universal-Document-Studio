package com.universaldocumentstudio.app.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.universaldocumentstudio.app.data.fonts.AndroidFontCatalog
import com.universaldocumentstudio.app.domain.fonts.FontCatalog
import com.universaldocumentstudio.app.domain.fonts.FontCatalogFailureReason
import com.universaldocumentstudio.app.domain.fonts.FontCatalogResult
import com.universaldocumentstudio.app.domain.fonts.FontCatalogSnapshot
import com.universaldocumentstudio.app.domain.fonts.FontImportFailureReason
import com.universaldocumentstudio.app.domain.fonts.FontImportResult
import com.universaldocumentstudio.app.domain.fonts.FontRemoveFailureReason
import com.universaldocumentstudio.app.domain.fonts.FontRemoveResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class FontsViewModel(
    private val catalog: FontCatalog,
) : ViewModel() {
    private val _state = MutableStateFlow(FontsUiState(isLoading = true))
    val state: StateFlow<FontsUiState> = _state.asStateFlow()

    init {
        loadFonts()
    }

    fun refresh() {
        val current = _state.value
        if (current.isLoading || current.isImporting || current.isRemoving) return
        loadFonts()
    }

    fun selectFont(fontId: String) {
        val current = _state.value
        if (!current.canSelect || current.fonts.none { it.id == fontId }) return
        _state.update {
            it.copy(
                selectedFontId = fontId,
                notice = null,
                message = null,
            )
        }
    }

    fun onFontPicked(uri: String?) {
        if (uri == null) return
        val current = _state.value
        if (!current.canImport) return
        _state.update {
            it.copy(
                isImporting = true,
                pendingRemoval = null,
                notice = null,
                message = null,
            )
        }
        viewModelScope.launch {
            val result = try {
                catalog.importFont(uri)
            } catch (cancelled: CancellationException) {
                _state.update { it.copy(isImporting = false) }
                throw cancelled
            } catch (_: Exception) {
                FontImportResult.Failure(FontImportFailureReason.STORAGE_ERROR)
            }
            when (result) {
                is FontImportResult.Failure -> _state.update {
                    it.copy(
                        isImporting = false,
                        message = result.reason.toMessage(),
                    )
                }

                is FontImportResult.Success -> {
                    val notice = if (result.alreadyImported) {
                        FontsNotice.AlreadyImported(result.font.displayName)
                    } else {
                        FontsNotice.Imported(result.font.displayName)
                    }
                    reloadAfterChange(
                        selectFontId = result.font.id,
                        notice = notice,
                    )
                }
            }
        }
    }

    fun requestRemove(fontId: String) {
        val current = _state.value
        if (!current.canRequestRemove) return
        val font = current.fonts.firstOrNull { it.id == fontId } ?: return
        if (!font.canRemove) return
        _state.update {
            it.copy(
                pendingRemoval = font,
                notice = null,
                message = null,
            )
        }
    }

    fun dismissRemoveConfirmation() {
        if (!_state.value.canDismissRemoval) return
        _state.update { it.copy(pendingRemoval = null) }
    }

    fun confirmRemove() {
        val current = _state.value
        if (current.isImporting || current.isRemoving) return
        val font = current.pendingRemoval
            ?: return
        if (!font.canRemove || current.fonts.none { it.id == font.id }) {
            _state.update {
                it.copy(
                    pendingRemoval = null,
                    message = FontsMessage.REMOVE_NOT_REMOVABLE,
                )
            }
            return
        }
        _state.update {
            it.copy(
                isRemoving = true,
                pendingRemoval = null,
                notice = null,
                message = null,
            )
        }
        viewModelScope.launch {
            val result = try {
                catalog.removeFont(font.id)
            } catch (cancelled: CancellationException) {
                _state.update { it.copy(isRemoving = false) }
                throw cancelled
            } catch (_: Exception) {
                FontRemoveResult.Failure(FontRemoveFailureReason.STORAGE_ERROR)
            }
            when (result) {
                is FontRemoveResult.Failure -> _state.update {
                    it.copy(
                        isRemoving = false,
                        message = result.reason.toMessage(),
                    )
                }

                FontRemoveResult.Success -> reloadAfterChange(
                    selectFontId = null,
                    removedFontId = font.id,
                    notice = FontsNotice.Removed(font.displayName),
                )
            }
        }
    }

    fun dismissNotice() {
        _state.update { it.copy(notice = null) }
    }

    fun dismissMessage() {
        _state.update { it.copy(message = null) }
    }

    private fun loadFonts() {
        _state.update {
            it.copy(
                isLoading = true,
                loadFailed = false,
                pendingRemoval = null,
                message = null,
            )
        }
        viewModelScope.launch {
            when (val result = fetchSnapshot()) {
                is FontCatalogResult.Success -> applySnapshot(
                    snapshot = result.snapshot,
                    selectFontId = _state.value.selectedFontId,
                    removedFontId = null,
                    notice = _state.value.notice,
                )

                is FontCatalogResult.Failure -> _state.update {
                    it.copy(
                        isLoading = false,
                        loadFailed = true,
                        fonts = emptyList(),
                        selectedFontId = null,
                        pendingRemoval = null,
                        notice = null,
                        isImporting = false,
                        isRemoving = false,
                    )
                }
            }
        }
    }

    private suspend fun reloadAfterChange(
        selectFontId: String?,
        notice: FontsNotice,
        removedFontId: String? = null,
    ) {
        when (val result = fetchSnapshot()) {
            is FontCatalogResult.Success -> applySnapshot(
                snapshot = result.snapshot,
                selectFontId = selectFontId,
                removedFontId = removedFontId,
                notice = notice,
            )

            is FontCatalogResult.Failure -> _state.update {
                it.copy(
                    isLoading = false,
                    loadFailed = true,
                    fonts = emptyList(),
                    selectedFontId = null,
                    pendingRemoval = null,
                    notice = null,
                    isImporting = false,
                    isRemoving = false,
                )
            }
        }
    }

    private fun applySnapshot(
        snapshot: FontCatalogSnapshot,
        selectFontId: String?,
        removedFontId: String?,
        notice: FontsNotice?,
    ) {
        _state.update { state ->
            val preservedSelection = state.selectedFontId
                ?.takeIf { it != removedFontId }
                ?.takeIf { id -> snapshot.fonts.any { it.id == id } }
            val requestedSelection = selectFontId
                ?.takeIf { id -> snapshot.fonts.any { it.id == id } }
            val selected = requestedSelection
                ?: preservedSelection
                ?: snapshot.fonts.firstOrNull()?.id
            state.copy(
                isLoading = false,
                loadFailed = false,
                fonts = snapshot.fonts,
                systemFontsAvailable = snapshot.systemFontsAvailable,
                skippedImportedFiles = snapshot.skippedImportedFiles,
                selectedFontId = selected,
                isImporting = false,
                isRemoving = false,
                pendingRemoval = null,
                notice = notice,
                message = null,
            )
        }
    }

    private suspend fun fetchSnapshot(): FontCatalogResult = try {
        catalog.list()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        FontCatalogResult.Failure(FontCatalogFailureReason.UNAVAILABLE)
    }

    private fun FontImportFailureReason.toMessage(): FontsMessage = when (this) {
        FontImportFailureReason.EMPTY_FILE -> FontsMessage.IMPORT_EMPTY
        FontImportFailureReason.TOO_LARGE -> FontsMessage.IMPORT_TOO_LARGE
        FontImportFailureReason.UNSUPPORTED_FORMAT -> FontsMessage.IMPORT_UNSUPPORTED_FORMAT
        FontImportFailureReason.INVALID_FONT -> FontsMessage.IMPORT_INVALID_FONT
        FontImportFailureReason.LIMIT_REACHED -> FontsMessage.IMPORT_LIMIT
        FontImportFailureReason.UNREADABLE -> FontsMessage.IMPORT_UNREADABLE
        FontImportFailureReason.STORAGE_ERROR -> FontsMessage.IMPORT_STORAGE
    }

    private fun FontRemoveFailureReason.toMessage(): FontsMessage = when (this) {
        FontRemoveFailureReason.NOT_REMOVABLE -> FontsMessage.REMOVE_NOT_REMOVABLE
        FontRemoveFailureReason.STORAGE_ERROR -> FontsMessage.REMOVE_STORAGE
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            return viewModelFactory {
                initializer {
                    FontsViewModel(catalog = AndroidFontCatalog(appContext))
                }
            }
        }
    }
}
