package com.universaldocumentstudio.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.universaldocumentstudio.app.data.settings.DataStoreSettingsRepository
import com.universaldocumentstudio.app.domain.settings.AppSettings
import com.universaldocumentstudio.app.ui.dashboard.DashboardRoute
import com.universaldocumentstudio.app.ui.extraction.ExtractionRoute
import com.universaldocumentstudio.app.ui.intake.FileIntakeRoute
import com.universaldocumentstudio.app.ui.localization.ProvideAppLanguage
import com.universaldocumentstudio.app.ui.navigation.DocumentsRoute
import com.universaldocumentstudio.app.ui.navigation.SettingsRoute
import com.universaldocumentstudio.app.ui.navigation.StudioDestination
import com.universaldocumentstudio.app.ui.navigation.StudioNavigationShell
import com.universaldocumentstudio.app.ui.navigation.StudioNavigationState
import com.universaldocumentstudio.app.ui.navigation.StudioNavigationStateSaver
import com.universaldocumentstudio.app.ui.projects.ProjectsRoute
import com.universaldocumentstudio.app.ui.review.ReviewRoute
import com.universaldocumentstudio.app.ui.settings.AppearancePreferencesRoute
import com.universaldocumentstudio.app.ui.settings.BackupRestoreRoute
import com.universaldocumentstudio.app.ui.settings.CacheManagementRoute
import com.universaldocumentstudio.app.ui.settings.FontsRoute
import com.universaldocumentstudio.app.ui.settings.LanguageSettingsRoute
import com.universaldocumentstudio.app.ui.settings.SettingsOverviewActions
import com.universaldocumentstudio.app.ui.settings.SettingsOverviewScreen
import com.universaldocumentstudio.app.ui.settings.StorageFilesRoute
import com.universaldocumentstudio.app.ui.settings.ai.AiProvidersSettingsRoute
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme
import com.universaldocumentstudio.app.ui.theme.toMotionProfile
import com.universaldocumentstudio.app.ui.theme.toShapeProfile
import com.universaldocumentstudio.app.ui.theme.toThemeMode
import com.universaldocumentstudio.app.ui.workspace.DocumentWorkspaceScreen
import com.universaldocumentstudio.app.ui.workspace.DocumentWorkspaceState

@Composable
fun StudioApp(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val settingsRepository = remember {
        DataStoreSettingsRepository.create(context.applicationContext)
    }
    val settings by settingsRepository.settings.collectAsStateWithLifecycle(
        initialValue = AppSettings.Default,
    )

    ProvideAppLanguage(preference = settings.language) {
        UniversalDocumentStudioTheme(
            themeMode = settings.themeMode.toThemeMode(),
            dynamicColor = settings.dynamicColorEnabled,
            shapeProfile = settings.shapeProfile.toShapeProfile(),
            motionProfile = settings.motionProfile.toMotionProfile(),
        ) {
            var navigation by rememberSaveable(stateSaver = StudioNavigationStateSaver) {
                mutableStateOf(StudioNavigationState())
            }
            // The unified sample workspace stays in memory only. Hoisting it in composition
            // preserves edits and selection across destinations while the process is alive; it is
            // not saved across process death.
            val workspaceState = remember { DocumentWorkspaceState() }
            val handleNavigateBack: () -> Unit = {
                navigation = handleStudioBack(navigation, workspaceState)
            }
            BackHandler(enabled = navigation.canNavigateBack) {
                handleNavigateBack()
            }
            StudioNavigationShell(
                state = navigation,
                onSelectDestination = { navigation = navigation.select(it) },
                onNavigateBack = handleNavigateBack,
                modifier = modifier,
            ) { destinationState ->
                when (destinationState.current) {
                    StudioDestination.HOME -> DashboardRoute(
                        onImportDocument = {
                            navigation = navigation.select(StudioDestination.DOCUMENTS)
                        },
                        onOpenDocuments = {
                            navigation = navigation.select(StudioDestination.DOCUMENTS)
                        },
                        onOpenProjects = {
                            navigation = navigation.select(StudioDestination.PROJECTS)
                        },
                    )

                    StudioDestination.DOCUMENTS -> when (destinationState.documentsRoute) {
                        DocumentsRoute.Library -> FileIntakeRoute(
                            onOpenSampleWorkspace = {
                                navigation = navigation.openWorkspace()
                            },
                            onOpenExtraction = {
                                navigation = navigation.openExtraction()
                            },
                        )

                        DocumentsRoute.Workspace -> DocumentWorkspaceScreen(
                            state = workspaceState,
                        )

                        DocumentsRoute.Extraction -> ExtractionRoute(
                            onReviewResult = { documentId ->
                                navigation = navigation.openReview(documentId)
                            },
                        )

                        is DocumentsRoute.Review -> ReviewRoute(
                            sessionId = destinationState.documentsRoute.documentId,
                        )
                    }

                    StudioDestination.PROJECTS -> ProjectsRoute()
                    StudioDestination.SETTINGS -> when (destinationState.settingsRoute) {
                        SettingsRoute.Overview -> SettingsOverviewScreen(
                            actions = SettingsOverviewActions(
                                onOpenAppearance = {
                                    navigation = navigation.openAppearanceSettings()
                                },
                                onOpenLanguage = {
                                    navigation = navigation.openLanguageSettings()
                                },
                                onOpenFonts = {
                                    navigation = navigation.openFontsSettings()
                                },
                                onOpenAiProviders = {
                                    navigation = navigation.openAiProviderSettings()
                                },
                                onOpenStorageFiles = {
                                    navigation = navigation.openStorageFilesSettings()
                                },
                                onOpenCacheManagement = {
                                    navigation = navigation.openCacheManagementSettings()
                                },
                                onOpenBackupRestore = {
                                    navigation = navigation.openBackupRestoreSettings()
                                },
                            ),
                        )

                        SettingsRoute.Appearance -> AppearancePreferencesRoute()
                        SettingsRoute.Language -> LanguageSettingsRoute()
                        SettingsRoute.Fonts -> FontsRoute()
                        SettingsRoute.AiProviders -> AiProvidersSettingsRoute()
                        SettingsRoute.StorageFiles -> StorageFilesRoute()
                        SettingsRoute.CacheManagement -> CacheManagementRoute()
                        SettingsRoute.BackupRestore -> BackupRestoreRoute()
                    }
                }
            }
        }
    }
}

internal fun handleStudioBack(
    navigation: StudioNavigationState,
    workspaceState: DocumentWorkspaceState,
): StudioNavigationState {
    if (navigation.isDocumentWorkspace && workspaceState.clearSelectionIfPresent()) {
        return navigation
    }
    return navigation.navigateBack()
}
