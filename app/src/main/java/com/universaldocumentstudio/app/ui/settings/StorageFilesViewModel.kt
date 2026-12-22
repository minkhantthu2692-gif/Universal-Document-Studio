package com.universaldocumentstudio.app.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.universaldocumentstudio.app.data.storage.AndroidExportDestinationRepository
import com.universaldocumentstudio.app.data.storage.FileStorageUsageProvider
import com.universaldocumentstudio.app.domain.storage.ExportDestinationFailureReason
import com.universaldocumentstudio.app.domain.storage.ExportDestinationRepository
import com.universaldocumentstudio.app.domain.storage.ExportDestinationResult
import com.universaldocumentstudio.app.domain.storage.ExportDestinationState
import com.universaldocumentstudio.app.domain.storage.StorageUsageProvider
import com.universaldocumentstudio.app.domain.storage.StorageUsageResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * State holder for app-private storage usage and the default SAF export folder.
 *
 * Measuring and SAF permission work run off the main thread inside the data layer. Destination
 * changes are one at a time; failures leave the previous destination untouched.
 */
class StorageFilesViewModel(
    private val usageProvider: StorageUsageProvider,
    private val destinationRepository: ExportDestinationRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(
        StorageFilesUiState(
            isLoadingUsage = true,
            isLoadingDestination = true,
        ),
    )
    val state: StateFlow<StorageFilesUiState> = _state.asStateFlow()

    init {
        loadUsageInternal()
        loadDestination()
    }

    fun refreshUsage() {
        if (_state.value.isLoadingUsage) return
        loadUsageInternal()
    }

    fun refreshDestination() {
        if (_state.value.isLoadingDestination || _state.value.isUpdatingDestination) return
        loadDestination()
    }

    fun onFolderSelected(treeUri: String?) {
        val uri = treeUri?.takeIf { it.isNotBlank() } ?: return
        val current = _state.value
        if (!current.canChangeDestination) return
        _state.update {
            it.copy(
                isUpdatingDestination = true,
                message = null,
            )
        }
        viewModelScope.launch {
            val result = try {
                destinationRepository.select(uri)
            } catch (error: CancellationException) {
                _state.update { it.copy(isUpdatingDestination = false) }
                throw error
            } catch (error: Exception) {
                ExportDestinationResult.Failure(ExportDestinationFailureReason.STORAGE_ERROR)
            }
            when (result) {
                is ExportDestinationResult.Success -> _state.update {
                    it.copy(
                        isUpdatingDestination = false,
                        exportDestination = result.state,
                        message = null,
                    )
                }

                is ExportDestinationResult.Failure -> _state.update {
                    it.copy(
                        isUpdatingDestination = false,
                        message = result.reason.toMessage(),
                    )
                }
            }
        }
    }

    fun removeExportFolder() {
        val current = _state.value
        if (!current.canChangeDestination) return
        if (current.exportDestination == ExportDestinationState.NotSet) return
        _state.update {
            it.copy(
                isUpdatingDestination = true,
                message = null,
            )
        }
        viewModelScope.launch {
            val result = try {
                destinationRepository.clear()
            } catch (error: CancellationException) {
                _state.update { it.copy(isUpdatingDestination = false) }
                throw error
            } catch (error: Exception) {
                ExportDestinationResult.Failure(ExportDestinationFailureReason.STORAGE_ERROR)
            }
            when (result) {
                is ExportDestinationResult.Success -> _state.update {
                    it.copy(
                        isUpdatingDestination = false,
                        exportDestination = result.state,
                        message = null,
                    )
                }

                is ExportDestinationResult.Failure -> _state.update {
                    it.copy(
                        isUpdatingDestination = false,
                        message = result.reason.toMessage(),
                    )
                }
            }
        }
    }

    fun dismissMessage() {
        _state.update { it.copy(message = null) }
    }

    private fun loadUsageInternal() {
        _state.update {
            it.copy(
                isLoadingUsage = true,
                usageFailed = false,
            )
        }
        viewModelScope.launch {
            val result = try {
                usageProvider.measure()
            } catch (error: CancellationException) {
                _state.update { it.copy(isLoadingUsage = false) }
                throw error
            } catch (error: Exception) {
                StorageUsageResult.Failure()
            }
            when (result) {
                is StorageUsageResult.Success -> _state.update {
                    it.copy(
                        isLoadingUsage = false,
                        usage = result.summary,
                        usageFailed = false,
                    )
                }

                is StorageUsageResult.Failure -> _state.update {
                    it.copy(
                        isLoadingUsage = false,
                        usage = null,
                        usageFailed = true,
                    )
                }
            }
        }
    }

    private fun loadDestination() {
        viewModelScope.launch {
            val destination = try {
                destinationRepository.current()
            } catch (error: CancellationException) {
                _state.update { it.copy(isLoadingDestination = false) }
                throw error
            } catch (error: Exception) {
                ExportDestinationState.NotSet
            }
            _state.update {
                it.copy(
                    isLoadingDestination = false,
                    exportDestination = destination,
                )
            }
        }
    }

    private fun ExportDestinationFailureReason.toMessage(): StorageFilesMessage = when (this) {
        ExportDestinationFailureReason.PERMISSION_DENIED ->
            StorageFilesMessage.EXPORT_FOLDER_PERMISSION_DENIED

        ExportDestinationFailureReason.STORAGE_ERROR ->
            StorageFilesMessage.EXPORT_FOLDER_STORAGE_ERROR
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            return viewModelFactory {
                initializer {
                    StorageFilesViewModel(
                        usageProvider = FileStorageUsageProvider.create(appContext),
                        destinationRepository =
                            AndroidExportDestinationRepository.create(appContext),
                    )
                }
            }
        }
    }
}
