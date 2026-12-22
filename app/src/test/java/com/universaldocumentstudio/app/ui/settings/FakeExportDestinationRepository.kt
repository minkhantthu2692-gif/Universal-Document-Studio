package com.universaldocumentstudio.app.ui.settings

import com.universaldocumentstudio.app.domain.storage.ExportDestinationFailureReason
import com.universaldocumentstudio.app.domain.storage.ExportDestinationRepository
import com.universaldocumentstudio.app.domain.storage.ExportDestinationResult
import com.universaldocumentstudio.app.domain.storage.ExportDestinationState
import com.universaldocumentstudio.app.domain.storage.ExportFileWriteResult

internal class FakeExportDestinationRepository(
    var currentState: ExportDestinationState = ExportDestinationState.NotSet,
) : ExportDestinationRepository {
    val selectedUris = mutableListOf<String>()
    var clearCalls = 0
    var writeCalls = 0

    var currentHandler: (() -> ExportDestinationState)? = null
    var selectHandler: (String) -> ExportDestinationResult = { uri ->
        val destination = ExportDestinationState.Available(uri.substringAfterLast('/'))
        currentState = destination
        ExportDestinationResult.Success(destination)
    }
    var clearHandler: () -> ExportDestinationResult = {
        currentState = ExportDestinationState.NotSet
        ExportDestinationResult.Success(ExportDestinationState.NotSet)
    }
    var writeHandler: () -> ExportFileWriteResult = { ExportFileWriteResult.Success }

    override suspend fun current(): ExportDestinationState =
        currentHandler?.invoke() ?: currentState

    override suspend fun select(treeUri: String): ExportDestinationResult {
        selectedUris += treeUri
        return selectHandler(treeUri)
    }

    override suspend fun clear(): ExportDestinationResult {
        clearCalls++
        return clearHandler()
    }

    override suspend fun writeFile(
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
    ): ExportFileWriteResult {
        writeCalls++
        return writeHandler()
    }
}

internal fun permissionDeniedResult(): ExportDestinationResult =
    ExportDestinationResult.Failure(ExportDestinationFailureReason.PERMISSION_DENIED)

internal fun storageErrorResult(): ExportDestinationResult =
    ExportDestinationResult.Failure(ExportDestinationFailureReason.STORAGE_ERROR)
