package com.universaldocumentstudio.app.ui.settings

import com.universaldocumentstudio.app.domain.backup.BACKUP_FORMAT_VERSION
import com.universaldocumentstudio.app.domain.backup.BackupCreateResult
import com.universaldocumentstudio.app.domain.backup.BackupEntryKind
import com.universaldocumentstudio.app.domain.backup.BackupFailureReason
import com.universaldocumentstudio.app.domain.backup.BackupLimits
import com.universaldocumentstudio.app.domain.backup.BackupManifest
import com.universaldocumentstudio.app.domain.backup.BackupManifestEntry
import com.universaldocumentstudio.app.domain.backup.BackupOperations
import com.universaldocumentstudio.app.domain.backup.BackupPreview
import com.universaldocumentstudio.app.domain.backup.BackupPreviewResult
import com.universaldocumentstudio.app.domain.backup.BackupRestoreResult
import com.universaldocumentstudio.app.domain.backup.BackupScope
import com.universaldocumentstudio.app.domain.backup.RestoreApplySummary
import com.universaldocumentstudio.app.domain.backup.RestoreConflict
import com.universaldocumentstudio.app.domain.backup.RestoreConflictKind
import com.universaldocumentstudio.app.domain.backup.RestoreConflictPolicy
import com.universaldocumentstudio.app.domain.storage.ExportDestinationState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BackupRestoreViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val operations = FakeBackupOperations()
    private val viewModel = BackupRestoreViewModel(operations)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `passphrase validation enforces required and length bounds`() {
        assertEquals(BackupPassphraseError.REQUIRED, validateBackupPassphrase(""))
        assertEquals(
            BackupPassphraseError.TOO_SHORT,
            validateBackupPassphrase("a".repeat(BackupLimits.MIN_PASSPHRASE_LENGTH - 1)),
        )
        assertNull(validateBackupPassphrase("a".repeat(BackupLimits.MIN_PASSPHRASE_LENGTH)))
        assertEquals(
            BackupPassphraseError.TOO_LONG,
            validateBackupPassphrase("a".repeat(BackupLimits.MAX_PASSPHRASE_LENGTH + 1)),
        )
    }

    @Test
    fun `create requires a valid passphrase when encryption is enabled`() {
        viewModel.setEncryptBackup(true)
        viewModel.setPassphrase("short")
        var received: ByteArray? = null

        viewModel.createBackup { received = it }

        assertTrue(operations.createCalls.isEmpty())
        assertNull(received)
        assertEquals(BackupPassphraseError.TOO_SHORT, viewModel.state.value.passphraseError)
        assertFalse(viewModel.state.value.isCreating)
        assertFalse(viewModel.state.value.createSucceeded)
    }

    @Test
    fun `create success exposes archive bytes and resets busy state`() {
        var received: ByteArray? = null
        viewModel.selectScope(BackupScope.PROJECTS)

        viewModel.createBackup { received = it }

        assertEquals(1, operations.createCalls.size)
        assertEquals(BackupScope.PROJECTS, operations.createCalls.single().scope)
        assertNull(operations.createCalls.single().passphrase)
        assertArrayEquals(byteArrayOf(1, 2, 3), received)
        assertTrue(viewModel.state.value.createSucceeded)
        assertFalse(viewModel.state.value.isCreating)
        assertNull(viewModel.state.value.error)
    }

    @Test
    fun `create passes the passphrase only when encryption is enabled`() {
        viewModel.setEncryptBackup(true)
        viewModel.setPassphrase("correct horse battery")
        viewModel.createBackup {}

        assertEquals("correct horse battery", operations.createCalls.single().passphrase)
    }

    @Test
    fun `create failure and write failure surface typed errors`() {
        operations.createResultProvider = {
            BackupCreateResult.Failure(BackupFailureReason.IO)
        }
        viewModel.createBackup {}
        assertEquals(BackupFailureReason.IO, viewModel.state.value.error)
        assertFalse(viewModel.state.value.createSucceeded)

        viewModel.clearNotice()
        operations.createResultProvider = {
            BackupCreateResult.Success(byteArrayOf(9), manifest())
        }
        viewModel.createBackup {}
        assertTrue(viewModel.state.value.createSucceeded)

        viewModel.onArchiveWriteFailed()
        assertFalse(viewModel.state.value.createSucceeded)
        assertEquals(BackupFailureReason.IO, viewModel.state.value.error)
    }

    @Test
    fun `preview reports contents and makes restore available`() {
        viewModel.previewArchive(byteArrayOf(1, 2, 3))

        val state = viewModel.state.value
        assertNotNull(state.preview)
        assertEquals(BackupScope.FULL, state.preview?.restoreScope)
        assertEquals(BackupScope.FULL, state.restoreScope)
        assertTrue(state.canRestore)
        assertTrue(state.preview!!.conflicts.isEmpty())
        assertFalse(state.isPreviewing)
        assertNull(state.error)
    }

    @Test
    fun `conflicts block restore until a policy is selected`() {
        operations.previewProvider = { _, _, _ ->
            BackupPreviewResult.Success(
                preview(
                    conflicts = listOf(
                        RestoreConflict(RestoreConflictKind.PROJECT_ID_EXISTS, "p1", "Project 1"),
                    ),
                ),
            )
        }
        viewModel.previewArchive(byteArrayOf(1))

        assertTrue(viewModel.state.value.requiresConflictDecision)
        assertFalse(viewModel.state.value.canRestore)

        viewModel.selectConflictPolicy(RestoreConflictPolicy.SKIP_EXISTING)
        assertTrue(viewModel.state.value.canRestore)
        assertEquals(RestoreConflictPolicy.SKIP_EXISTING, viewModel.state.value.selectedPolicy)
    }

    @Test
    fun `restore passes the selected scope and policy then reports the summary`() {
        operations.previewProvider = { _, _, scope ->
            BackupPreviewResult.Success(
                preview(
                    restoreScope = scope ?: BackupScope.FULL,
                    conflicts = listOf(
                        RestoreConflict(RestoreConflictKind.SETTINGS_EXISTING),
                    ),
                ),
            )
        }
        viewModel.previewArchive(byteArrayOf(1, 2))
        viewModel.selectRestoreScope(BackupScope.SETTINGS)
        viewModel.selectConflictPolicy(RestoreConflictPolicy.REPLACE_EXISTING)
        assertEquals(BackupScope.SETTINGS, operations.previewCalls.last().scope)

        viewModel.restore()

        val restoreCall = operations.restoreCalls.single()
        assertEquals(BackupScope.SETTINGS, restoreCall.scope)
        assertEquals(RestoreConflictPolicy.REPLACE_EXISTING, restoreCall.policy)
        val state = viewModel.state.value
        assertNotNull(state.restoreSummary)
        assertTrue(state.restoreSummary!!.settingsApplied)
        assertEquals(2, state.restoreSummary!!.appliedProjects)
        assertFalse(state.isRestoring)
        assertFalse(state.hasPendingArchive)
        assertNull(state.preview)
        assertNull(state.restoreScope)
        assertFalse(state.canRestore)
    }

    @Test
    fun `restore conflict response updates preview and clears pending policy`() {
        operations.restoreProvider = { _, _, _, _ ->
            BackupRestoreResult.ConflictsRequireDecision(
                preview(conflicts = listOf(RestoreConflict(RestoreConflictKind.SETTINGS_EXISTING))),
            )
        }
        viewModel.previewArchive(byteArrayOf(1))
        viewModel.selectConflictPolicy(RestoreConflictPolicy.SKIP_EXISTING)

        viewModel.restore()

        val state = viewModel.state.value
        assertTrue(state.requiresConflictDecision)
        assertNull(state.selectedPolicy)
        assertFalse(state.isRestoring)
        assertNull(state.restoreSummary)
    }

    @Test
    fun `preview failure keeps the archive for retry with the current passphrase`() {
        operations.previewProvider = { _, passphrase, _ ->
            if (passphrase == null) {
                BackupPreviewResult.Failure(BackupFailureReason.ENCRYPTION_REQUIRED)
            } else {
                BackupPreviewResult.Success(preview())
            }
        }
        viewModel.previewArchive(byteArrayOf(1))

        assertTrue(viewModel.state.value.canRetryPreview)
        assertEquals(BackupFailureReason.ENCRYPTION_REQUIRED, viewModel.state.value.error)
        assertNull(viewModel.state.value.preview)

        viewModel.setPassphrase("correct horse battery")
        viewModel.retryPreview()

        assertEquals("correct horse battery", operations.previewCalls.last().passphrase)
        assertNotNull(viewModel.state.value.preview)
        assertNull(viewModel.state.value.error)
        assertFalse(viewModel.state.value.canRetryPreview)
    }

    @Test
    fun `read failure clears the preview and retry state`() {
        viewModel.previewArchive(byteArrayOf(1))
        assertNotNull(viewModel.state.value.preview)

        viewModel.onArchiveReadFailed(BackupFailureReason.TOO_LARGE)

        val state = viewModel.state.value
        assertNull(state.preview)
        assertNull(state.restoreScope)
        assertFalse(state.hasPendingArchive)
        assertFalse(state.canRetryPreview)
        assertEquals(BackupFailureReason.TOO_LARGE, state.error)
    }

    @Test
    fun `oversized bytes are rejected before preview`() {
        operations.previewProvider = { _, _, _ -> error("should not be called") }
        val huge = ByteArray((BackupLimits.MAX_ARCHIVE_BYTES + 1L).toInt())

        viewModel.previewArchive(huge)

        assertEquals(BackupFailureReason.TOO_LARGE, viewModel.state.value.error)
        assertTrue(operations.previewCalls.isEmpty())
        assertFalse(viewModel.state.value.canRetryPreview)
    }

    @Test
    fun `clear preview resets preview state`() {
        viewModel.previewArchive(byteArrayOf(1))
        viewModel.clearPreview()

        val state = viewModel.state.value
        assertNull(state.preview)
        assertNull(state.restoreScope)
        assertFalse(state.hasPendingArchive)
        assertNull(state.error)
    }

    @Test
    fun `restore cancellation resets busy state`() = runTest(dispatcher) {
        viewModel.previewArchive(byteArrayOf(1))
        operations.restoreCancellation = CancellationException("cancelled")

        viewModel.restore()

        assertFalse(viewModel.state.value.isRestoring)
        assertNotNull(viewModel.state.value.preview)
        assertTrue(viewModel.state.value.hasPendingArchive)
    }

    @Test
    fun `create cancellation resets busy state`() = runTest(dispatcher) {
        operations.createCancellation = CancellationException("cancelled")

        viewModel.createBackup {}

        assertFalse(viewModel.state.value.isCreating)
        assertFalse(viewModel.state.value.createSucceeded)
    }

    @Test
    fun `export folder name loads when an available destination is configured`() = runTest(dispatcher) {
        val destination = FakeExportDestinationRepository(
            currentState = ExportDestinationState.Available("Backups"),
        )

        val viewModel = BackupRestoreViewModel(operations, destination)

        assertEquals("Backups", viewModel.state.value.exportFolderName)
    }

    @Test
    fun `export folder name is hidden when access is revoked or not configured`() =
        runTest(dispatcher) {
            val destination = FakeExportDestinationRepository(
                currentState = ExportDestinationState.PermissionRevoked("Backups"),
            )
            val viewModel = BackupRestoreViewModel(operations, destination)

            assertNull(viewModel.state.value.exportFolderName)

            destination.currentState = ExportDestinationState.Available("Backups")
            viewModel.refreshExportDestination()
            assertEquals("Backups", viewModel.state.value.exportFolderName)

            destination.currentState = ExportDestinationState.NotSet
            viewModel.refreshExportDestination()
            assertNull(viewModel.state.value.exportFolderName)
        }

    @Test
    fun `export folder lookup failure does not block backup`() = runTest(dispatcher) {
        val destination = FakeExportDestinationRepository().apply {
            currentHandler = { error("unavailable") }
        }

        val viewModel = BackupRestoreViewModel(operations, destination)

        assertNull(viewModel.state.value.exportFolderName)
        assertNull(viewModel.state.value.error)
        assertFalse(viewModel.state.value.isCreating)
    }

    private fun manifest(scope: BackupScope = BackupScope.FULL): BackupManifest =
        BackupManifest(
            formatVersion = BACKUP_FORMAT_VERSION,
            scope = scope,
            createdAtEpochMillis = 1_700_000_000_000L,
            appVersionName = "test",
            entries = BackupEntryKind.fromScope(scope).map {
                BackupManifestEntry(
                    path = it.expectedPath,
                    kind = it,
                    sizeBytes = 1,
                    sha256 = "0".repeat(64),
                )
            },
        )

    private fun preview(
        restoreScope: BackupScope = BackupScope.FULL,
        conflicts: List<RestoreConflict> = emptyList(),
    ): BackupPreview = BackupPreview(
        manifest = manifest(),
        restoreScope = restoreScope,
        settingsIncluded = restoreScope.includesSettings,
        projectCount = if (restoreScope.includesProjects) 1 else 0,
        conflicts = conflicts,
    )

    private data class CreateCall(val scope: BackupScope, val passphrase: String?)

    private data class PreviewCall(
        val bytes: ByteArray,
        val passphrase: String?,
        val scope: BackupScope?,
    )

    private data class RestoreCall(
        val bytes: ByteArray,
        val passphrase: String?,
        val policy: RestoreConflictPolicy?,
        val scope: BackupScope?,
    )

    private class FakeBackupOperations : BackupOperations {
        val createCalls = mutableListOf<CreateCall>()
        val previewCalls = mutableListOf<PreviewCall>()
        val restoreCalls = mutableListOf<RestoreCall>()

        var createResultProvider: () -> BackupCreateResult = {
            BackupCreateResult.Success(byteArrayOf(1, 2, 3), manifestFor())
        }
        var previewProvider: (ByteArray, String?, BackupScope?) -> BackupPreviewResult =
            { _, _, scope ->
                val resolved = scope ?: BackupScope.FULL
                BackupPreviewResult.Success(
                    BackupPreview(
                        manifest = manifestFor(),
                        restoreScope = resolved,
                        settingsIncluded = resolved.includesSettings,
                        projectCount = if (resolved.includesProjects) 1 else 0,
                        conflicts = emptyList(),
                    ),
                )
            }
        var restoreProvider: (
            ByteArray,
            String?,
            RestoreConflictPolicy?,
            BackupScope?,
        ) -> BackupRestoreResult = { _, _, _, _ ->
            BackupRestoreResult.Success(
                preview = BackupPreview(
                    manifest = manifestFor(),
                    restoreScope = BackupScope.FULL,
                    settingsIncluded = true,
                    projectCount = 1,
                    conflicts = emptyList(),
                ),
                summary = RestoreApplySummary(
                    projectsIncluded = true,
                    appliedProjects = 2,
                    skippedProjects = 0,
                    settingsApplied = true,
                    settingsSkipped = false,
                ),
            )
        }

        var createCancellation: CancellationException? = null
        var restoreCancellation: CancellationException? = null

        override suspend fun create(scope: BackupScope, passphrase: String?): BackupCreateResult {
            createCalls += CreateCall(scope, passphrase)
            createCancellation?.let { throw it }
            return createResultProvider()
        }

        override suspend fun preview(
            archive: ByteArray,
            passphrase: String?,
            restoreScope: BackupScope?,
        ): BackupPreviewResult {
            previewCalls += PreviewCall(archive, passphrase, restoreScope)
            return previewProvider(archive, passphrase, restoreScope)
        }

        override suspend fun restore(
            archive: ByteArray,
            passphrase: String?,
            conflictPolicy: RestoreConflictPolicy?,
            restoreScope: BackupScope?,
        ): BackupRestoreResult {
            restoreCalls += RestoreCall(archive, passphrase, conflictPolicy, restoreScope)
            restoreCancellation?.let { throw it }
            return restoreProvider(archive, passphrase, conflictPolicy, restoreScope)
        }

        private companion object {
            fun manifestFor(): BackupManifest = BackupManifest(
                formatVersion = BACKUP_FORMAT_VERSION,
                scope = BackupScope.FULL,
                createdAtEpochMillis = 1_700_000_000_000L,
                appVersionName = "test",
                entries = BackupEntryKind.fromScope(BackupScope.FULL).map {
                    BackupManifestEntry(
                        path = it.expectedPath,
                        kind = it,
                        sizeBytes = 1,
                        sha256 = "0".repeat(64),
                    )
                },
            )
        }
    }
}
