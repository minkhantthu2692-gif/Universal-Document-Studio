package com.universaldocumentstudio.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.ui.dashboard.DashboardActions
import com.universaldocumentstudio.app.ui.dashboard.DashboardScreen
import com.universaldocumentstudio.app.ui.dashboard.DashboardUiState
import com.universaldocumentstudio.app.ui.extraction.ExtractionActions
import com.universaldocumentstudio.app.ui.extraction.ExtractionScreen
import com.universaldocumentstudio.app.ui.extraction.ExtractionUiState
import com.universaldocumentstudio.app.ui.intake.FileIntakeScreen
import com.universaldocumentstudio.app.ui.intake.FileIntakeUiState
import com.universaldocumentstudio.app.ui.projects.ProjectsActions
import com.universaldocumentstudio.app.ui.review.ReviewActions
import com.universaldocumentstudio.app.ui.review.ReviewScreen
import com.universaldocumentstudio.app.ui.review.ReviewUiState
import com.universaldocumentstudio.app.ui.projects.ProjectsScreen
import com.universaldocumentstudio.app.ui.projects.ProjectsUiState
import com.universaldocumentstudio.app.ui.settings.AppearancePreferencesActions
import com.universaldocumentstudio.app.ui.settings.AppearancePreferencesScreen
import com.universaldocumentstudio.app.ui.settings.AppearancePreferencesUiState
import com.universaldocumentstudio.app.ui.settings.AppearanceSelection
import com.universaldocumentstudio.app.ui.settings.BackupRestoreActions
import com.universaldocumentstudio.app.ui.settings.BackupRestoreScreen
import com.universaldocumentstudio.app.ui.settings.BackupRestoreUiState
import com.universaldocumentstudio.app.ui.settings.CacheManagementActions
import com.universaldocumentstudio.app.ui.settings.CacheManagementScreen
import com.universaldocumentstudio.app.ui.settings.CacheManagementUiState
import com.universaldocumentstudio.app.ui.settings.FontsActions
import com.universaldocumentstudio.app.ui.settings.FontsScreen
import com.universaldocumentstudio.app.ui.settings.FontsUiState
import com.universaldocumentstudio.app.ui.settings.LanguageSettingsActions
import com.universaldocumentstudio.app.ui.settings.LanguageSettingsScreen
import com.universaldocumentstudio.app.ui.settings.LanguageSettingsUiState
import com.universaldocumentstudio.app.domain.settings.LanguagePreference
import com.universaldocumentstudio.app.ui.settings.StorageFilesActions
import com.universaldocumentstudio.app.ui.settings.StorageFilesScreen
import com.universaldocumentstudio.app.ui.settings.StorageFilesUiState
import com.universaldocumentstudio.app.ui.settings.SettingsOverviewActions
import com.universaldocumentstudio.app.ui.settings.SettingsOverviewScreen
import com.universaldocumentstudio.app.domain.fonts.BuiltInPlatformFonts
import com.universaldocumentstudio.app.domain.cache.CacheCategory
import com.universaldocumentstudio.app.domain.cache.CacheCategoryUsage
import com.universaldocumentstudio.app.domain.cache.CacheUsage
import com.universaldocumentstudio.app.domain.storage.ExportDestinationState
import com.universaldocumentstudio.app.domain.storage.StorageCategory
import com.universaldocumentstudio.app.domain.storage.StorageUsageItem
import com.universaldocumentstudio.app.domain.storage.StorageUsageSummary
import com.universaldocumentstudio.app.ui.settings.ai.AiGuardrailsUiState
import com.universaldocumentstudio.app.ui.settings.ai.AiProvidersSettingsActions
import com.universaldocumentstudio.app.ui.settings.ai.AiProvidersSettingsScreen
import com.universaldocumentstudio.app.ui.settings.ai.AiProvidersSettingsUiState
import com.universaldocumentstudio.app.ui.settings.ai.AiRoutingUiState
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme
import com.universaldocumentstudio.app.ui.workspace.DocumentWorkspaceScreen
import com.universaldocumentstudio.app.ui.workspace.DocumentWorkspaceState

@PreviewTest
@Preview(name = "home compact", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun NavigationHomeCompactPreview() {
    ShellPreview(StudioNavigationState(current = StudioDestination.HOME))
}

@PreviewTest
@Preview(name = "documents compact", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun NavigationDocumentsCompactPreview() {
    ShellPreview(StudioNavigationState(current = StudioDestination.DOCUMENTS))
}

@PreviewTest
@Preview(name = "projects compact", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun NavigationProjectsCompactPreview() {
    ShellPreview(StudioNavigationState(current = StudioDestination.PROJECTS))
}

@PreviewTest
@Preview(name = "settings compact", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun NavigationSettingsCompactPreview() {
    ShellPreview(StudioNavigationState(current = StudioDestination.SETTINGS))
}

@PreviewTest
@Preview(name = "settings appearance compact", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun NavigationSettingsAppearanceCompactPreview() {
    ShellPreview(StudioNavigationState().openAppearanceSettings())
}

@PreviewTest
@Preview(name = "settings ai compact", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun NavigationSettingsAiCompactPreview() {
    ShellPreview(StudioNavigationState().openAiProviderSettings())
}

@PreviewTest
@Preview(name = "settings storage compact", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun NavigationSettingsStorageCompactPreview() {
    ShellPreview(StudioNavigationState().openStorageFilesSettings())
}

@PreviewTest
@Preview(name = "settings cache compact", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun NavigationSettingsCacheCompactPreview() {
    ShellPreview(StudioNavigationState().openCacheManagementSettings())
}

@PreviewTest
@Preview(name = "settings backup compact", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun NavigationSettingsBackupCompactPreview() {
    ShellPreview(StudioNavigationState().openBackupRestoreSettings())
}

@PreviewTest
@Preview(name = "settings fonts compact", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun NavigationSettingsFontsCompactPreview() {
    ShellPreview(StudioNavigationState().openFontsSettings())
}

@PreviewTest
@Preview(name = "settings language compact", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun NavigationSettingsLanguageCompactPreview() {
    ShellPreview(StudioNavigationState().openLanguageSettings())
}

@PreviewTest
@Preview(name = "workspace compact", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun NavigationWorkspaceCompactPreview() {
    ShellPreview(StudioNavigationState().openWorkspace())
}

@PreviewTest
@Preview(name = "extraction compact", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun NavigationExtractionCompactPreview() {
    ShellPreview(StudioNavigationState().openExtraction())
}

@PreviewTest
@Preview(name = "home wide", showBackground = true, widthDp = 840, heightDp = 800)
@Composable
fun NavigationHomeWidePreview() {
    ShellPreview(StudioNavigationState(current = StudioDestination.HOME))
}

private fun previewStorageUsage(): StorageUsageSummary = StorageUsageSummary(
    listOf(
        StorageUsageItem(StorageCategory.SOURCES, 12_582_912L, 4),
        StorageUsageItem(StorageCategory.REGENERABLE_CACHE, 3_145_728L, 9),
    ),
)

@Composable
private fun ShellPreview(state: StudioNavigationState) {
    UniversalDocumentStudioTheme(
        themeMode = ThemeMode.LIGHT,
        dynamicColor = false,
    ) {
        val workspaceState = remember { DocumentWorkspaceState() }
        StudioNavigationShell(
            state = state,
            onSelectDestination = {},
            onNavigateBack = {},
        ) { destinationState ->
            when (destinationState.current) {
                StudioDestination.HOME -> DashboardScreen(
                    state = DashboardUiState(
                        isLoadingDocuments = false,
                        isLoadingProjects = false,
                    ),
                    actions = DashboardActions(),
                )

                StudioDestination.DOCUMENTS -> when (destinationState.documentsRoute) {
                    DocumentsRoute.Library -> FileIntakeScreen(
                        state = FileIntakeUiState(),
                        onChooseFile = {},
                        onRefresh = {},
                    )

                    DocumentsRoute.Workspace -> DocumentWorkspaceScreen(state = workspaceState)

                    DocumentsRoute.Extraction -> ExtractionScreen(
                        state = ExtractionUiState(
                            isLoadingSources = false,
                            isLoadingPacks = false,
                        ),
                        actions = ExtractionActions(),
                    )

                    is DocumentsRoute.Review -> ReviewScreen(
                        state = ReviewUiState(isLoading = false),
                        actions = ReviewActions(),
                    )
                }

                StudioDestination.PROJECTS -> ProjectsScreen(
                    state = ProjectsUiState(isLoading = false),
                    actions = ProjectsActions(),
                )

                StudioDestination.SETTINGS -> when (destinationState.settingsRoute) {
                    SettingsRoute.Overview -> SettingsOverviewScreen(
                        actions = SettingsOverviewActions(),
                    )

                    SettingsRoute.Language -> LanguageSettingsScreen(
                        state = LanguageSettingsUiState(
                            isLoading = false,
                            selectedLanguage = LanguagePreference.SYSTEM,
                        ),
                        actions = LanguageSettingsActions(),
                    )

                    SettingsRoute.Appearance -> AppearancePreferencesScreen(
                        state = AppearancePreferencesUiState(
                            isLoading = false,
                            committed = AppearanceSelection.Default,
                            draft = AppearanceSelection.Default,
                        ),
                        actions = AppearancePreferencesActions(
                            onIconSelect = {},
                            onShapeSelect = {},
                            onMotionSelect = {},
                            onThemeSelect = {},
                            onDynamicColorChange = {},
                            onReset = {},
                            onCancel = {},
                            onApply = {},
                            onRetryIconSwitch = {},
                            onRetryLoad = {},
                        ),
                    )

                    SettingsRoute.AiProviders -> AiProvidersSettingsScreen(
                        state = AiProvidersSettingsUiState(
                            routing = AiRoutingUiState(isLoading = false),
                            guardrails = AiGuardrailsUiState(isLoading = false),
                        ),
                        actions = AiProvidersSettingsActions(),
                    )

                    SettingsRoute.BackupRestore -> BackupRestoreScreen(
                        state = BackupRestoreUiState(),
                        actions = BackupRestoreActions(),
                    )

                    SettingsRoute.StorageFiles -> StorageFilesScreen(
                        state = StorageFilesUiState(
                            usage = previewStorageUsage(),
                            exportDestination = ExportDestinationState.Available("Downloads"),
                        ),
                        actions = StorageFilesActions(),
                    )

                    SettingsRoute.CacheManagement -> CacheManagementScreen(
                        state = CacheManagementUiState(
                            usage = CacheUsage(
                                listOf(
                                    CacheCategoryUsage(
                                        CacheCategory.OCR_WORKING_FILES,
                                        3_145_728L,
                                        9,
                                    ),
                                    CacheCategoryUsage(
                                        CacheCategory.OTHER_TEMPORARY_FILES,
                                        524_288L,
                                        2,
                                    ),
                                ),
                            ),
                        ),
                        actions = CacheManagementActions(),
                    )

                    SettingsRoute.Fonts -> FontsScreen(
                        state = FontsUiState(
                            isLoading = false,
                            fonts = BuiltInPlatformFonts.all,
                        ),
                        actions = FontsActions(),
                    )
                }
            }
        }
    }
}
