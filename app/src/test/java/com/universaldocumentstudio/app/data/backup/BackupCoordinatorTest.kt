package com.universaldocumentstudio.app.data.backup

import com.universaldocumentstudio.app.domain.backup.BackupCreateResult
import com.universaldocumentstudio.app.domain.backup.BackupDataStore
import com.universaldocumentstudio.app.domain.backup.BackupFailureReason
import com.universaldocumentstudio.app.domain.backup.BackupPreviewResult
import com.universaldocumentstudio.app.domain.backup.BackupRestoreResult
import com.universaldocumentstudio.app.domain.backup.BackupScope
import com.universaldocumentstudio.app.domain.backup.BackupSnapshot
import com.universaldocumentstudio.app.domain.backup.ProjectBackupRecord
import com.universaldocumentstudio.app.domain.backup.RestoreConflictKind
import com.universaldocumentstudio.app.domain.backup.RestoreConflictPolicy
import com.universaldocumentstudio.app.domain.settings.AppSettings
import com.universaldocumentstudio.app.domain.settings.ThemePreference
import java.io.IOException
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BackupCoordinatorTest {
    private val sourceSettings = AppSettings(
        themeMode = ThemePreference.DARK,
        dynamicColorEnabled = false,
    )
    private val conflictSettings = AppSettings(
        themeMode = ThemePreference.LIGHT,
        dynamicColorEnabled = true,
    )
    private val projectA = ProjectBackupRecord("a", "Alpha", 100L, 200L)
    private val projectAChanged = ProjectBackupRecord("a", "Alpha changed", 100L, 300L)
    private val projectB = ProjectBackupRecord("b", "Beta", 400L, 500L)
    private val existingProjectC = ProjectBackupRecord("c", "Gamma", 600L, 700L)

    @Test
    fun `full backup round trips and previews without conflicts on identical data`() = runTest {
        val store = FakeBackupDataStore(
            settings = sourceSettings,
            projects = listOf(projectA, projectB),
        )
        val coordinator = BackupCoordinator(store, clock = { 1_700_000_000_000L })

        val created = coordinator.create(BackupScope.FULL, passphrase = null)
        assertTrue(created is BackupCreateResult.Success)
        created as BackupCreateResult.Success

        assertEquals(BackupScope.FULL, created.manifest.scope)
        assertEquals(
            listOf("settings.json", "projects.json"),
            created.manifest.entries.map { it.path },
        )
        assertEquals(0, store.replacedSnapshots.size)

        val preview = coordinator.preview(created.archive, passphrase = null)
        assertTrue(preview is BackupPreviewResult.Success)
        preview as BackupPreviewResult.Success
        assertEquals(BackupScope.FULL, preview.preview.restoreScope)
        assertTrue(preview.preview.settingsIncluded)
        assertEquals(2, preview.preview.projectCount)
        assertTrue(preview.preview.conflicts.isEmpty())
        assertEquals(0, store.replacedSnapshots.size)

        val restored = coordinator.restore(created.archive, passphrase = null, conflictPolicy = null)
        assertTrue(restored is BackupRestoreResult.Success)
        restored as BackupRestoreResult.Success
        assertTrue(restored.summary.projectsIncluded)
        assertEquals(0, restored.summary.appliedProjects)
        assertEquals(2, restored.summary.skippedProjects)
        assertTrue(restored.summary.settingsSkipped)
        assertFalse(restored.summary.settingsApplied)
    }

    @Test
    fun `settings and projects backups contain only their selected component`() = runTest {
        val store = FakeBackupDataStore(settings = sourceSettings, projects = listOf(projectA))
        val coordinator = BackupCoordinator(store)

        val settingsOnly = coordinator.create(BackupScope.SETTINGS, passphrase = null)
            as BackupCreateResult.Success
        assertEquals(listOf("settings.json"), settingsOnly.manifest.entries.map { it.path })
        val settingsPreview = coordinator.preview(settingsOnly.archive, null)
            as BackupPreviewResult.Success
        assertTrue(settingsPreview.preview.settingsIncluded)
        assertEquals(0, settingsPreview.preview.projectCount)

        val projectsOnly = coordinator.create(BackupScope.PROJECTS, passphrase = null)
            as BackupCreateResult.Success
        assertEquals(listOf("projects.json"), projectsOnly.manifest.entries.map { it.path })
        val projectsPreview = coordinator.preview(projectsOnly.archive, null)
            as BackupPreviewResult.Success
        assertFalse(projectsPreview.preview.settingsIncluded)
        assertEquals(1, projectsPreview.preview.projectCount)

        val target = FakeBackupDataStore(settings = sourceSettings, projects = listOf(projectA))
        val targetCoordinator = BackupCoordinator(target)
        val restored = targetCoordinator.restore(
            projectsOnly.archive,
            passphrase = null,
            conflictPolicy = null,
        ) as BackupRestoreResult.Success
        assertTrue(restored.summary.projectsIncluded)
        assertFalse(restored.summary.settingsApplied)
        assertFalse(restored.summary.settingsSkipped)
        assertEquals(BackupScope.PROJECTS, target.replacedSnapshots.single().scope)
    }

    @Test
    fun `preview detects conflicts and restore requires an explicit policy`() = runTest {
        val source = FakeBackupDataStore(
            settings = sourceSettings,
            projects = listOf(projectA, projectB),
        )
        val archive = (BackupCoordinator(source).create(BackupScope.FULL, null)
            as BackupCreateResult.Success).archive
        val target = FakeBackupDataStore(
            settings = conflictSettings,
            projects = listOf(projectAChanged, existingProjectC),
        )
        val coordinator = BackupCoordinator(target)

        val preview = coordinator.preview(archive, null) as BackupPreviewResult.Success
        assertEquals(
            setOf(RestoreConflictKind.SETTINGS_EXISTING, RestoreConflictKind.PROJECT_ID_EXISTS),
            preview.preview.conflicts.map { it.kind }.toSet(),
        )
        val projectConflict = preview.preview.conflicts.single {
            it.kind == RestoreConflictKind.PROJECT_ID_EXISTS
        }
        assertEquals("a", projectConflict.projectId)
        assertEquals("Alpha", projectConflict.displayName)

        val blocked = coordinator.restore(archive, null, conflictPolicy = null)
        assertTrue(blocked is BackupRestoreResult.ConflictsRequireDecision)
        assertEquals(0, target.replacedSnapshots.size)
        assertEquals(conflictSettings, target.settings)
        assertEquals(listOf(projectAChanged, existingProjectC), target.projects)

        val applied = coordinator.restore(
            archive,
            null,
            conflictPolicy = RestoreConflictPolicy.SKIP_EXISTING,
        ) as BackupRestoreResult.Success
        assertEquals(1, applied.summary.appliedProjects)
        assertEquals(1, applied.summary.skippedProjects)
        assertTrue(applied.summary.settingsSkipped)
        assertEquals(conflictSettings, target.settings)
        assertEquals(setOf("a", "b", "c"), target.projects.map { it.id }.toSet())
        assertEquals(projectAChanged, target.projects.single { it.id == "a" })
        assertEquals(projectB, target.projects.single { it.id == "b" })
        assertEquals(existingProjectC, target.projects.single { it.id == "c" })
    }

    @Test
    fun `replace policy overwrites conflicts and preserves non conflicting projects`() = runTest {
        val source = FakeBackupDataStore(settings = sourceSettings, projects = listOf(projectA))
        val archive = (BackupCoordinator(source).create(BackupScope.FULL, null)
            as BackupCreateResult.Success).archive
        val target = FakeBackupDataStore(
            settings = conflictSettings,
            projects = listOf(projectAChanged, existingProjectC),
        )

        val result = BackupCoordinator(target).restore(
            archive,
            null,
            conflictPolicy = RestoreConflictPolicy.REPLACE_EXISTING,
        ) as BackupRestoreResult.Success

        assertEquals(1, result.summary.appliedProjects)
        assertEquals(0, result.summary.skippedProjects)
        assertTrue(result.summary.settingsApplied)
        assertEquals(sourceSettings, target.settings)
        assertEquals(setOf("a", "c"), target.projects.map { it.id }.toSet())
        assertEquals(projectA, target.projects.single { it.id == "a" })
        assertEquals(existingProjectC, target.projects.single { it.id == "c" })
    }

    @Test
    fun `full archive can restore a selected subset scope`() = runTest {
        val source = FakeBackupDataStore(
            settings = sourceSettings,
            projects = listOf(projectA, projectB),
        )
        val archive = (BackupCoordinator(source).create(BackupScope.FULL, null)
            as BackupCreateResult.Success).archive
        val target = FakeBackupDataStore(
            settings = conflictSettings,
            projects = listOf(existingProjectC),
        )
        val coordinator = BackupCoordinator(target)

        val preview = coordinator.preview(archive, null, restoreScope = BackupScope.PROJECTS)
            as BackupPreviewResult.Success
        assertEquals(BackupScope.PROJECTS, preview.preview.restoreScope)
        assertFalse(preview.preview.settingsIncluded)
        assertEquals(2, preview.preview.projectCount)
        assertTrue(preview.preview.conflicts.isEmpty())

        val restored = coordinator.restore(
            archive,
            null,
            conflictPolicy = null,
            restoreScope = BackupScope.PROJECTS,
        ) as BackupRestoreResult.Success

        assertEquals(BackupScope.PROJECTS, restored.preview.restoreScope)
        assertEquals(conflictSettings, target.settings)
        assertEquals(setOf("a", "b", "c"), target.projects.map { it.id }.toSet())
        assertTrue(restored.summary.projectsIncluded)
        assertEquals(2, restored.summary.appliedProjects)
        assertFalse(restored.summary.settingsApplied)
        assertFalse(restored.summary.settingsSkipped)
        assertEquals(BackupScope.PROJECTS, target.replacedSnapshots.single().scope)
    }

    @Test
    fun `requesting a component absent from the archive fails with invalid scope`() = runTest {
        val store = FakeBackupDataStore(settings = sourceSettings, projects = emptyList())
        val coordinator = BackupCoordinator(store)
        val projectsArchive = (coordinator.create(BackupScope.PROJECTS, null)
            as BackupCreateResult.Success).archive

        val preview = coordinator.preview(projectsArchive, null, restoreScope = BackupScope.SETTINGS)
        assertTrue(preview is BackupPreviewResult.Failure)
        assertEquals(BackupFailureReason.INVALID_SCOPE, (preview as BackupPreviewResult.Failure).reason)

        val restore = coordinator.restore(
            projectsArchive,
            null,
            conflictPolicy = null,
            restoreScope = BackupScope.SETTINGS,
        )
        assertTrue(restore is BackupRestoreResult.Failure)
        restore as BackupRestoreResult.Failure
        assertEquals(BackupFailureReason.INVALID_SCOPE, restore.reason)
        assertFalse(restore.rolledBack)
        assertTrue(store.replacedSnapshots.isEmpty())
    }

    @Test
    fun `failed apply is rolled back to the exact previous snapshot`() = runTest {
        val source = FakeBackupDataStore(settings = sourceSettings, projects = listOf(projectA))
        val archive = (BackupCoordinator(source).create(BackupScope.FULL, null)
            as BackupCreateResult.Success).archive
        val target = FakeBackupDataStore(
            settings = conflictSettings,
            projects = listOf(existingProjectC),
        )
        target.failNextReplace = IOException("disk full")

        val result = BackupCoordinator(target).restore(
            archive,
            null,
            conflictPolicy = RestoreConflictPolicy.REPLACE_EXISTING,
        )

        assertTrue(result is BackupRestoreResult.Failure)
        result as BackupRestoreResult.Failure
        assertEquals(BackupFailureReason.IO, result.reason)
        assertTrue(result.rolledBack)
        assertEquals(conflictSettings, target.settings)
        assertEquals(listOf(existingProjectC), target.projects)
        assertEquals(1, target.replacedSnapshots.size)
        assertEquals(BackupScope.FULL, target.replacedSnapshots.single().scope)
    }

    @Test
    fun `cancelled apply is rolled back and rethrown`() = runTest {
        val source = FakeBackupDataStore(settings = sourceSettings, projects = listOf(projectA))
        val archive = (BackupCoordinator(source).create(BackupScope.FULL, null)
            as BackupCreateResult.Success).archive
        val target = FakeBackupDataStore(
            settings = conflictSettings,
            projects = listOf(existingProjectC),
        )
        target.cancelNextReplace = true

        val error = runCatching {
            BackupCoordinator(target).restore(
                archive,
                null,
                conflictPolicy = RestoreConflictPolicy.REPLACE_EXISTING,
            )
        }.exceptionOrNull()

        assertTrue("Expected CancellationException, got $error", error is CancellationException)
        assertEquals(conflictSettings, target.settings)
        assertEquals(listOf(existingProjectC), target.projects)
        assertEquals(1, target.replacedSnapshots.size)
    }

    @Test
    fun `encrypted archive needs the passphrase for preview and restore`() = runTest {
        val source = FakeBackupDataStore(settings = sourceSettings, projects = emptyList())
        val coordinator = BackupCoordinator(source)
        val archive = (coordinator.create(BackupScope.SETTINGS, "correct horse battery")
            as BackupCreateResult.Success).archive

        assertEquals(
            BackupFailureReason.ENCRYPTION_REQUIRED,
            (coordinator.preview(archive, null) as BackupPreviewResult.Failure).reason,
        )
        assertEquals(
            BackupFailureReason.DECRYPTION_FAILED,
            (coordinator.preview(archive, "wrong passphrase") as BackupPreviewResult.Failure).reason,
        )
        val preview = coordinator.preview(archive, "correct horse battery")
        assertTrue(preview is BackupPreviewResult.Success)

        val target = FakeBackupDataStore(settings = conflictSettings, projects = emptyList())
        val targetCoordinator = BackupCoordinator(target)
        val blocked = targetCoordinator.restore(archive, null, conflictPolicy = null)
        assertTrue(blocked is BackupRestoreResult.Failure)
        assertEquals(
            BackupFailureReason.ENCRYPTION_REQUIRED,
            (blocked as BackupRestoreResult.Failure).reason,
        )
        assertTrue(target.replacedSnapshots.isEmpty())

        val restored = targetCoordinator.restore(
            archive,
            "correct horse battery",
            conflictPolicy = RestoreConflictPolicy.REPLACE_EXISTING,
        ) as BackupRestoreResult.Success
        assertTrue(restored.summary.settingsApplied)
        assertEquals(sourceSettings, target.settings)
    }

    @Test
    fun `invalid passphrase is rejected before reading data`() = runTest {
        val store = FakeBackupDataStore(settings = sourceSettings, projects = emptyList())
        val result = BackupCoordinator(store).create(BackupScope.SETTINGS, "short")

        assertTrue(result is BackupCreateResult.Failure)
        assertEquals(
            BackupFailureReason.INVALID_PASSPHRASE,
            (result as BackupCreateResult.Failure).reason,
        )
        assertTrue(store.snapshotScopes.isEmpty())
    }

    @Test
    fun `corrupt archive never reaches the data store for apply`() = runTest {
        val store = FakeBackupDataStore(settings = sourceSettings, projects = emptyList())
        val result = BackupCoordinator(store).restore(
            "not a backup".encodeToByteArray(),
            passphrase = null,
            conflictPolicy = RestoreConflictPolicy.REPLACE_EXISTING,
        )

        assertTrue(result is BackupRestoreResult.Failure)
        result as BackupRestoreResult.Failure
        assertEquals(BackupFailureReason.NOT_ARCHIVE, result.reason)
        assertFalse(result.rolledBack)
        assertTrue(store.replacedSnapshots.isEmpty())
    }

    @Test
    fun `archive work runs on the injected io dispatcher`() = runTest {
        val executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "backup-io-test")
        }
        val dispatcher = executor.asCoroutineDispatcher()
        try {
            val store = FakeBackupDataStore(settings = sourceSettings, projects = listOf(projectA))
            val coordinator = BackupCoordinator(store, ioDispatcher = dispatcher)

            val created = coordinator.create(BackupScope.FULL, passphrase = "correct horse")
            assertTrue(created is BackupCreateResult.Success)
            created as BackupCreateResult.Success
            val preview = coordinator.preview(created.archive, passphrase = "correct horse")
            assertTrue(preview is BackupPreviewResult.Success)
            val restored = coordinator.restore(
                created.archive,
                passphrase = "correct horse",
                conflictPolicy = RestoreConflictPolicy.REPLACE_EXISTING,
            )
            assertTrue(restored is BackupRestoreResult.Success)
            assertTrue(store.observedThreads.isNotEmpty())
            assertEquals(setOf("backup-io-test"), store.observedThreads.toSet())
        } finally {
            dispatcher.close()
        }
    }

    @Test
    fun `snapshot rejects settings presence that disagrees with scope`() {
        val missingSettings = runCatching {
            BackupSnapshot(scope = BackupScope.SETTINGS, settings = null)
        }.exceptionOrNull()
        assertTrue(missingSettings is IllegalArgumentException)

        val unexpectedProjects = runCatching {
            BackupSnapshot(
                scope = BackupScope.SETTINGS,
                settings = sourceSettings,
                projects = listOf(projectA),
            )
        }.exceptionOrNull()
        assertTrue(unexpectedProjects is IllegalArgumentException)

        val fullAllowed = runCatching {
            BackupSnapshot(
                scope = BackupScope.FULL,
                settings = sourceSettings,
                projects = listOf(projectA),
            )
        }.exceptionOrNull()
        if (fullAllowed != null) {
            fail("Unexpected failure: $fullAllowed")
        }
    }

    private class FakeBackupDataStore(
        var settings: AppSettings? = AppSettings.Default,
        var projects: List<ProjectBackupRecord> = emptyList(),
    ) : BackupDataStore {
        val snapshotScopes = mutableListOf<BackupScope>()
        val replacedSnapshots = mutableListOf<BackupSnapshot>()
        val observedThreads = mutableListOf<String>()
        var failNextReplace: Exception? = null
        var cancelNextReplace: Boolean = false

        override suspend fun snapshot(scope: BackupScope): BackupSnapshot {
            observedThreads += Thread.currentThread().name
            snapshotScopes += scope
            return BackupSnapshot(
                scope = scope,
                settings = if (scope.includesSettings) settings else null,
                projects = if (scope.includesProjects) projects else emptyList(),
            )
        }

        override suspend fun replaceAll(snapshot: BackupSnapshot) {
            observedThreads += Thread.currentThread().name
            if (cancelNextReplace) {
                cancelNextReplace = false
                throw CancellationException("cancelled")
            }
            failNextReplace?.let { failure ->
                failNextReplace = null
                throw failure
            }
            if (snapshot.scope.includesSettings) {
                settings = snapshot.settings
            }
            if (snapshot.scope.includesProjects) {
                projects = snapshot.projects
            }
            replacedSnapshots += snapshot
        }
    }
}
