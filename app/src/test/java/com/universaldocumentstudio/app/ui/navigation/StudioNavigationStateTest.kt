package com.universaldocumentstudio.app.ui.navigation

import com.universaldocumentstudio.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioNavigationStateTest {

    @Test
    fun startsOnDashboard() {
        val state = StudioNavigationState()

        assertEquals(StudioDestination.HOME, state.current)
        assertEquals(DocumentsRoute.Library, state.documentsRoute)
        assertFalse(state.canNavigateBack)
    }

    @Test
    fun primaryDestinationsAreHomeDocumentsProjectsSettings() {
        assertEquals(
            listOf(
                StudioDestination.HOME,
                StudioDestination.DOCUMENTS,
                StudioDestination.PROJECTS,
                StudioDestination.SETTINGS,
            ),
            StudioDestination.entries.toList(),
        )
    }

    @Test
    fun selectingDocumentsReplacesDestination() {
        val state = StudioNavigationState().select(StudioDestination.DOCUMENTS)

        assertEquals(StudioDestination.DOCUMENTS, state.current)
        assertTrue(state.canNavigateBack)
    }

    @Test
    fun selectingProjectsAndSettingsIsAllowed() {
        val projects = StudioNavigationState().select(StudioDestination.PROJECTS)
        val settings = projects.select(StudioDestination.SETTINGS)

        assertEquals(StudioDestination.PROJECTS, projects.current)
        assertEquals(StudioDestination.SETTINGS, settings.current)
    }

    @Test
    fun selectingCurrentDestinationKeepsSameInstance() {
        val state = StudioNavigationState()

        assertSame(state, state.select(StudioDestination.HOME))
    }

    @Test
    fun backFromDocumentsReturnsToDashboard() {
        val state = StudioNavigationState(
            current = StudioDestination.DOCUMENTS,
        ).navigateBack()

        assertEquals(StudioDestination.HOME, state.current)
        assertFalse(state.canNavigateBack)
    }

    @Test
    fun backFromProjectsAndSettingsReturnsToHome() {
        assertEquals(
            StudioDestination.HOME,
            StudioNavigationState(current = StudioDestination.PROJECTS).navigateBack().current,
        )
        assertEquals(
            StudioDestination.HOME,
            StudioNavigationState(current = StudioDestination.SETTINGS).navigateBack().current,
        )
    }

    @Test
    fun backOnDashboardIsNoOp() {
        val state = StudioNavigationState()

        assertSame(state, state.navigateBack())
    }

    @Test
    fun openingWorkspaceSelectsDocumentsAndNestedRoute() {
        val state = StudioNavigationState().openWorkspace()

        assertEquals(StudioDestination.DOCUMENTS, state.current)
        assertEquals(DocumentsRoute.Workspace, state.documentsRoute)
        assertTrue(state.isDocumentWorkspace)
        assertTrue(state.canNavigateBack)
        assertEquals("DOCUMENTS:WORKSPACE", state.contentKey())
        assertEquals(R.string.workspace_title, state.titleRes())
    }

    @Test
    fun backFromWorkspaceReturnsToDocumentsLibrary() {
        val state = StudioNavigationState()
            .openWorkspace()
            .navigateBack()

        assertEquals(StudioDestination.DOCUMENTS, state.current)
        assertEquals(DocumentsRoute.Library, state.documentsRoute)
        assertFalse(state.isDocumentWorkspace)
        assertTrue(state.canNavigateBack)
    }

    @Test
    fun selectingAnotherDestinationResetsDocumentsRoute() {
        val nested = StudioNavigationState().openWorkspace()
        val home = nested.select(StudioDestination.HOME)

        assertEquals(DocumentsRoute.Library, home.documentsRoute)
        assertEquals(StudioDestination.HOME, home.current)

        val documents = nested.select(StudioDestination.DOCUMENTS)
        assertEquals(DocumentsRoute.Library, documents.documentsRoute)
    }

    @Test
    fun openingExtractionSelectsDocumentsAndDistinctNestedRoute() {
        val state = StudioNavigationState().openExtraction()

        assertEquals(StudioDestination.DOCUMENTS, state.current)
        assertEquals(DocumentsRoute.Extraction, state.documentsRoute)
        assertFalse(state.isDocumentWorkspace)
        assertTrue(state.isNestedDocumentsRoute)
        assertTrue(state.canNavigateBack)
        assertEquals("DOCUMENTS:EXTRACTION", state.contentKey())
        assertEquals(R.string.extraction_title, state.titleRes())
    }

    @Test
    fun backFromExtractionReturnsToDocumentsLibrary() {
        val state = StudioNavigationState().openExtraction().navigateBack()

        assertEquals(StudioDestination.DOCUMENTS, state.current)
        assertEquals(DocumentsRoute.Library, state.documentsRoute)
        assertFalse(state.isNestedDocumentsRoute)
        assertTrue(state.canNavigateBack)
    }

    @Test
    fun selectingAnotherDestinationResetsExtractionRoute() {
        val nested = StudioNavigationState().openExtraction()

        val home = nested.select(StudioDestination.HOME)
        assertEquals(StudioDestination.HOME, home.current)
        assertEquals(DocumentsRoute.Library, home.documentsRoute)

        val documents = nested.select(StudioDestination.DOCUMENTS)
        assertEquals(StudioDestination.DOCUMENTS, documents.current)
        assertEquals(DocumentsRoute.Library, documents.documentsRoute)
    }

    @Test
    fun openingReviewSelectsDocumentsAndDistinctNestedRoute() {
        val state = StudioNavigationState().openReview("doc-1")

        assertEquals(StudioDestination.DOCUMENTS, state.current)
        assertEquals(DocumentsRoute.Review("doc-1"), state.documentsRoute)
        assertFalse(state.isDocumentWorkspace)
        assertTrue(state.isNestedDocumentsRoute)
        assertTrue(state.canNavigateBack)
        assertEquals("DOCUMENTS:REVIEW:doc-1", state.contentKey())
        assertEquals(R.string.review_title, state.titleRes())
    }

    @Test
    fun backFromReviewReturnsToDocumentsLibrary() {
        val state = StudioNavigationState().openReview("doc-1").navigateBack()

        assertEquals(StudioDestination.DOCUMENTS, state.current)
        assertEquals(DocumentsRoute.Library, state.documentsRoute)
        assertFalse(state.isNestedDocumentsRoute)
        assertTrue(state.canNavigateBack)
    }

    @Test
    fun saverRoundTripsPrimaryWorkspaceExtractionAndReviewRoutes() {
        val nested = StudioNavigationState().openWorkspace()
        val extraction = StudioNavigationState().openExtraction()
        val review = StudioNavigationState().openReview("doc-1")

        assertEquals(nested, decodeStudioNavigationState(nested.encode()))
        assertEquals(extraction, decodeStudioNavigationState(extraction.encode()))
        assertEquals(review, decodeStudioNavigationState(review.encode()))
        assertEquals(StudioDestination.PROJECTS, decodeStudioNavigationState("PROJECTS|LIBRARY")?.current)
        assertEquals(DocumentsRoute.Extraction, decodeStudioNavigationState("DOCUMENTS|EXTRACTION")?.documentsRoute)
        assertEquals(
            DocumentsRoute.Review("doc-1"),
            decodeStudioNavigationState("DOCUMENTS|REVIEW:doc-1")?.documentsRoute,
        )
    }

    @Test
    fun saverRejectsUnknownOrInconsistentValues() {
        assertNull(decodeStudioNavigationState("UNKNOWN|LIBRARY"))
        assertNull(decodeStudioNavigationState("HOME|WORKSPACE"))
        assertNull(decodeStudioNavigationState("HOME|EXTRACTION"))
        assertNull(decodeStudioNavigationState("PROJECTS|EXTRACTION"))
        assertNull(decodeStudioNavigationState("DOCUMENTS|SAMPLE_UNKNOWN"))
        assertNull(decodeStudioNavigationState("HOME|REVIEW:doc-1"))
        assertNull(decodeStudioNavigationState("DOCUMENTS|REVIEW:"))
        assertNull(decodeStudioNavigationState("DOCUMENTS|REVIEW:../bad"))
        assertNull(decodeStudioNavigationState("DOCUMENTS|REVIEW:bad/id"))
        assertNull(decodeStudioNavigationState("DOCUMENTS"))
        assertNull(decodeStudioNavigationState(""))
        assertNull(decodeStudioNavigationState("HOME|SETTINGS_APPEARANCE"))
        assertNull(decodeStudioNavigationState("DOCUMENTS|SETTINGS_AI_PROVIDERS"))
        assertNull(decodeStudioNavigationState("HOME|SETTINGS_BACKUP_RESTORE"))
        assertNull(decodeStudioNavigationState("HOME|SETTINGS_STORAGE_FILES"))
        assertNull(decodeStudioNavigationState("HOME|SETTINGS_CACHE_MANAGEMENT"))
        assertNull(decodeStudioNavigationState("HOME|SETTINGS_FONTS"))
        assertNotNull(decodeStudioNavigationState("DOCUMENTS|WORKSPACE"))
        assertNotNull(decodeStudioNavigationState("DOCUMENTS|EXTRACTION"))
        assertNotNull(decodeStudioNavigationState("SETTINGS|SETTINGS_APPEARANCE"))
        assertNotNull(decodeStudioNavigationState("SETTINGS|SETTINGS_BACKUP_RESTORE"))
        assertNotNull(decodeStudioNavigationState("SETTINGS|SETTINGS_STORAGE_FILES"))
        assertNotNull(decodeStudioNavigationState("SETTINGS|SETTINGS_CACHE_MANAGEMENT"))
        assertNotNull(decodeStudioNavigationState("SETTINGS|SETTINGS_FONTS"))
    }

    @Test
    fun settingsOverviewIsDefaultAndSectionsAreNestedSettingsRoutes() {
        val settings = StudioNavigationState().select(StudioDestination.SETTINGS)

        assertEquals(SettingsRoute.Overview, settings.settingsRoute)
        assertFalse(settings.isNestedSettingsRoute)
        assertFalse(settings.showsBackArrow)
        assertEquals("SETTINGS", settings.contentKey())
        assertEquals(R.string.settings_title, settings.titleRes())

        val appearance = settings.openAppearanceSettings()
        assertEquals(StudioDestination.SETTINGS, appearance.current)
        assertEquals(SettingsRoute.Appearance, appearance.settingsRoute)
        assertTrue(appearance.isNestedSettingsRoute)
        assertTrue(appearance.showsBackArrow)
        assertTrue(appearance.canNavigateBack)
        assertEquals("SETTINGS:Appearance", appearance.contentKey())
        assertEquals(R.string.settings_title, appearance.titleRes())

        val ai = settings.openAiProviderSettings()
        assertEquals(SettingsRoute.AiProviders, ai.settingsRoute)
        assertTrue(ai.isNestedSettingsRoute)
        assertEquals("SETTINGS:AiProviders", ai.contentKey())

        val backup = settings.openBackupRestoreSettings()
        assertEquals(StudioDestination.SETTINGS, backup.current)
        assertEquals(SettingsRoute.BackupRestore, backup.settingsRoute)
        assertTrue(backup.isNestedSettingsRoute)
        assertTrue(backup.showsBackArrow)
        assertEquals("SETTINGS:BackupRestore", backup.contentKey())
        assertEquals(SettingsRoute.Overview, backup.navigateBack().settingsRoute)

        val storageFiles = settings.openStorageFilesSettings()
        assertEquals(StudioDestination.SETTINGS, storageFiles.current)
        assertEquals(SettingsRoute.StorageFiles, storageFiles.settingsRoute)
        assertTrue(storageFiles.isNestedSettingsRoute)
        assertTrue(storageFiles.showsBackArrow)
        assertTrue(storageFiles.canNavigateBack)
        assertEquals("SETTINGS:StorageFiles", storageFiles.contentKey())
        assertEquals(R.string.settings_title, storageFiles.titleRes())
        assertEquals(SettingsRoute.Overview, storageFiles.navigateBack().settingsRoute)

        val cache = settings.openCacheManagementSettings()
        assertEquals(StudioDestination.SETTINGS, cache.current)
        assertEquals(SettingsRoute.CacheManagement, cache.settingsRoute)
        assertTrue(cache.isNestedSettingsRoute)
        assertTrue(cache.showsBackArrow)
        assertTrue(cache.canNavigateBack)
        assertEquals("SETTINGS:CacheManagement", cache.contentKey())
        assertEquals(R.string.settings_title, cache.titleRes())
        assertEquals(SettingsRoute.Overview, cache.navigateBack().settingsRoute)

        val fonts = settings.openFontsSettings()
        assertEquals(StudioDestination.SETTINGS, fonts.current)
        assertEquals(SettingsRoute.Fonts, fonts.settingsRoute)
        assertTrue(fonts.isNestedSettingsRoute)
        assertTrue(fonts.showsBackArrow)
        assertTrue(fonts.canNavigateBack)
        assertEquals("SETTINGS:Fonts", fonts.contentKey())
        assertEquals(R.string.settings_title, fonts.titleRes())
        assertEquals(SettingsRoute.Overview, fonts.navigateBack().settingsRoute)

        val language = settings.openLanguageSettings()
        assertEquals(StudioDestination.SETTINGS, language.current)
        assertEquals(SettingsRoute.Language, language.settingsRoute)
        assertTrue(language.isNestedSettingsRoute)
        assertTrue(language.showsBackArrow)
        assertTrue(language.canNavigateBack)
        assertEquals("SETTINGS:Language", language.contentKey())
        assertEquals(R.string.settings_title, language.titleRes())
        assertEquals(SettingsRoute.Overview, language.navigateBack().settingsRoute)
    }

    @Test
    fun backFromSettingsSectionReturnsToSettingsOverview() {
        val state = StudioNavigationState().openAiProviderSettings().navigateBack()

        assertEquals(StudioDestination.SETTINGS, state.current)
        assertEquals(SettingsRoute.Overview, state.settingsRoute)
        assertFalse(state.isNestedSettingsRoute)
        assertTrue(state.canNavigateBack)
    }

    @Test
    fun selectingAnotherDestinationResetsSettingsRoute() {
        val nested = StudioNavigationState().openAiProviderSettings()
        val home = nested.select(StudioDestination.HOME)

        assertEquals(SettingsRoute.Overview, home.settingsRoute)
        assertEquals(StudioDestination.HOME, home.current)

        val settings = nested.select(StudioDestination.SETTINGS)
        assertEquals(SettingsRoute.Overview, settings.settingsRoute)
    }

    @Test
    fun saverRoundTripsNestedSettingsRoutes() {
        val appearance = StudioNavigationState().openAppearanceSettings()
        val ai = StudioNavigationState().openAiProviderSettings()
        val storageFiles = StudioNavigationState().openStorageFilesSettings()
        val cache = StudioNavigationState().openCacheManagementSettings()
        val backup = StudioNavigationState().openBackupRestoreSettings()
        val fonts = StudioNavigationState().openFontsSettings()
        val language = StudioNavigationState().openLanguageSettings()

        assertEquals(appearance, decodeStudioNavigationState(appearance.encode()))
        assertEquals(language, decodeStudioNavigationState(language.encode()))
        assertEquals(ai, decodeStudioNavigationState(ai.encode()))
        assertEquals(storageFiles, decodeStudioNavigationState(storageFiles.encode()))
        assertEquals(cache, decodeStudioNavigationState(cache.encode()))
        assertEquals(backup, decodeStudioNavigationState(backup.encode()))
        assertEquals(fonts, decodeStudioNavigationState(fonts.encode()))
        assertEquals(
            SettingsRoute.Appearance,
            decodeStudioNavigationState("SETTINGS|SETTINGS_APPEARANCE")?.settingsRoute,
        )
        assertEquals(
            SettingsRoute.AiProviders,
            decodeStudioNavigationState("SETTINGS|SETTINGS_AI_PROVIDERS")?.settingsRoute,
        )
        assertEquals(
            SettingsRoute.StorageFiles,
            decodeStudioNavigationState("SETTINGS|SETTINGS_STORAGE_FILES")?.settingsRoute,
        )
        assertEquals(
            SettingsRoute.CacheManagement,
            decodeStudioNavigationState("SETTINGS|SETTINGS_CACHE_MANAGEMENT")?.settingsRoute,
        )
        assertEquals(
            SettingsRoute.BackupRestore,
            decodeStudioNavigationState("SETTINGS|SETTINGS_BACKUP_RESTORE")?.settingsRoute,
        )
        assertEquals(
            SettingsRoute.Fonts,
            decodeStudioNavigationState("SETTINGS|SETTINGS_FONTS")?.settingsRoute,
        )
        assertEquals(
            SettingsRoute.Language,
            decodeStudioNavigationState("SETTINGS|SETTINGS_LANGUAGE")?.settingsRoute,
        )
        assertEquals(
            SettingsRoute.Overview,
            decodeStudioNavigationState("SETTINGS|LIBRARY")?.settingsRoute,
        )
    }
}
