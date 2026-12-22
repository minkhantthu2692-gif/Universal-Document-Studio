package com.universaldocumentstudio.app.ui.settings

import com.universaldocumentstudio.app.domain.storage.ExportDestinationResult
import com.universaldocumentstudio.app.domain.storage.ExportDestinationState
import com.universaldocumentstudio.app.domain.storage.StorageCategory
import com.universaldocumentstudio.app.domain.storage.StorageUsageItem
import com.universaldocumentstudio.app.domain.storage.StorageUsageProvider
import com.universaldocumentstudio.app.domain.storage.StorageUsageResult
import com.universaldocumentstudio.app.domain.storage.StorageUsageSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StorageFilesViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `init loads usage and an available destination`() = runTest {
        val usage = FakeUsageProvider(StorageUsageResult.Success(summary()))
        val destination = FakeExportDestinationRepository(
            currentState = ExportDestinationState.Available("Downloads"),
        )

        val viewModel = StorageFilesViewModel(usage, destination)
        val state = viewModel.state.value

        assertEquals(1, usage.calls)
        assertFalse(state.isLoadingUsage)
        assertFalse(state.usageFailed)
        assertEquals(3072L, state.usage?.totalBytes)
        assertFalse(state.isLoadingDestination)
        assertEquals(ExportDestinationState.Available("Downloads"), state.exportDestination)
        assertTrue(state.canChangeDestination)
    }

    @Test
    fun `init reports a revoked destination without exposing a uri`() = runTest {
        val destination = FakeExportDestinationRepository(
            currentState = ExportDestinationState.PermissionRevoked("Backups"),
        )

        val state = StorageFilesViewModel(
            FakeUsageProvider(StorageUsageResult.Success(summary())),
            destination,
        ).state.value

        assertEquals(ExportDestinationState.PermissionRevoked("Backups"), state.exportDestination)
        assertTrue(state.canChangeDestination)
    }

    @Test
    fun `current destination failure falls back to not set`() = runTest {
        val destination = FakeExportDestinationRepository().apply {
            currentHandler = { error("storage unavailable") }
        }

        val state = StorageFilesViewModel(
            FakeUsageProvider(StorageUsageResult.Success(summary())),
            destination,
        ).state.value

        assertEquals(ExportDestinationState.NotSet, state.exportDestination)
        assertFalse(state.isLoadingDestination)
    }

    @Test
    fun `usage failure can be retried`() = runTest {
        val usage = FakeUsageProvider(StorageUsageResult.Failure())
        val viewModel = StorageFilesViewModel(usage, FakeExportDestinationRepository())

        assertTrue(viewModel.state.value.usageFailed)
        assertNull(viewModel.state.value.usage)
        assertFalse(viewModel.state.value.isLoadingUsage)

        usage.result = StorageUsageResult.Success(summary())
        viewModel.refreshUsage()

        assertEquals(2, usage.calls)
        assertFalse(viewModel.state.value.usageFailed)
        assertEquals(3072L, viewModel.state.value.usage?.totalBytes)
    }

    @Test
    fun `selecting a folder stores it and enables direct exports`() = runTest {
        val destination = FakeExportDestinationRepository()
        val viewModel = StorageFilesViewModel(
            FakeUsageProvider(StorageUsageResult.Success(summary())),
            destination,
        )

        viewModel.onFolderSelected("content://provider/tree/Download")

        assertEquals(listOf("content://provider/tree/Download"), destination.selectedUris)
        val state = viewModel.state.value
        assertEquals(ExportDestinationState.Available("Download"), state.exportDestination)
        assertFalse(state.isUpdatingDestination)
        assertNull(state.message)
    }

    @Test
    fun `blank or cancelled folder selection is ignored`() = runTest {
        val destination = FakeExportDestinationRepository(
            currentState = ExportDestinationState.Available("Old"),
        )
        val viewModel = StorageFilesViewModel(
            FakeUsageProvider(StorageUsageResult.Success(summary())),
            destination,
        )

        viewModel.onFolderSelected(null)
        viewModel.onFolderSelected("   ")

        assertTrue(destination.selectedUris.isEmpty())
        assertEquals(
            ExportDestinationState.Available("Old"),
            viewModel.state.value.exportDestination,
        )
    }

    @Test
    fun `folder selection failures keep the previous destination and surface typed messages`() =
        runTest {
            val destination = FakeExportDestinationRepository(
                currentState = ExportDestinationState.Available("Old"),
            )
            destination.selectHandler = { permissionDeniedResult() }
            val viewModel = StorageFilesViewModel(
                FakeUsageProvider(StorageUsageResult.Success(summary())),
                destination,
            )

            viewModel.onFolderSelected("content://provider/tree/Denied")

            var state = viewModel.state.value
            assertEquals(ExportDestinationState.Available("Old"), state.exportDestination)
            assertEquals(
                StorageFilesMessage.EXPORT_FOLDER_PERMISSION_DENIED,
                state.message,
            )
            assertFalse(state.isUpdatingDestination)

            destination.selectHandler = { storageErrorResult() }
            viewModel.onFolderSelected("content://provider/tree/Failure")

            state = viewModel.state.value
            assertEquals(StorageFilesMessage.EXPORT_FOLDER_STORAGE_ERROR, state.message)
            assertEquals(ExportDestinationState.Available("Old"), state.exportDestination)

            viewModel.dismissMessage()
            assertNull(viewModel.state.value.message)
        }

    @Test
    fun `folder repository exception becomes a storage message`() = runTest {
        val destination = FakeExportDestinationRepository().apply {
            selectHandler = { error("unexpected") }
        }
        val viewModel = StorageFilesViewModel(
            FakeUsageProvider(StorageUsageResult.Success(summary())),
            destination,
        )

        viewModel.onFolderSelected("content://provider/tree/Download")

        assertEquals(StorageFilesMessage.EXPORT_FOLDER_STORAGE_ERROR, viewModel.state.value.message)
        assertEquals(ExportDestinationState.NotSet, viewModel.state.value.exportDestination)
    }

    @Test
    fun `removing the destination clears it and keeps errors on failure`() = runTest {
        val destination = FakeExportDestinationRepository(
            currentState = ExportDestinationState.PermissionRevoked("Backups"),
        )
        val viewModel = StorageFilesViewModel(
            FakeUsageProvider(StorageUsageResult.Success(summary())),
            destination,
        )

        destination.clearHandler = { storageErrorResult() }
        viewModel.removeExportFolder()
        assertEquals(1, destination.clearCalls)
        assertEquals(
            ExportDestinationState.PermissionRevoked("Backups"),
            viewModel.state.value.exportDestination,
        )
        assertEquals(StorageFilesMessage.EXPORT_FOLDER_STORAGE_ERROR, viewModel.state.value.message)

        destination.clearHandler = {
            destination.currentState = ExportDestinationState.NotSet
            ExportDestinationResult.Success(ExportDestinationState.NotSet)
        }
        viewModel.removeExportFolder()

        assertEquals(2, destination.clearCalls)
        assertEquals(ExportDestinationState.NotSet, viewModel.state.value.exportDestination)
        assertNull(viewModel.state.value.message)
    }

    @Test
    fun `removing when not set is a no-op`() = runTest {
        val destination = FakeExportDestinationRepository()
        val viewModel = StorageFilesViewModel(
            FakeUsageProvider(StorageUsageResult.Success(summary())),
            destination,
        )

        viewModel.removeExportFolder()

        assertEquals(0, destination.clearCalls)
    }

    private fun summary(): StorageUsageSummary = StorageUsageSummary(
        items = listOf(
            StorageUsageItem(StorageCategory.SOURCES, 1024L, 1),
            StorageUsageItem(StorageCategory.REGENERABLE_CACHE, 2048L, 2),
        ),
    )

    private class FakeUsageProvider(
        var result: StorageUsageResult,
    ) : StorageUsageProvider {
        var calls = 0

        override suspend fun measure(): StorageUsageResult {
            calls++
            return result
        }
    }
}
