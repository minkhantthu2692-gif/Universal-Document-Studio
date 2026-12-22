package com.universaldocumentstudio.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.ui.components.StudioListCard
import com.universaldocumentstudio.app.ui.components.StudioSectionHeader
import com.universaldocumentstudio.app.ui.theme.StudioSpacing

object SettingsOverviewTestTags {
    const val SCREEN = "settings-overview-screen"
    const val PERSONALIZATION_HEADING = "settings-overview-personalization-heading"
    const val CONTENT_HEADING = "settings-overview-content-heading"
    const val AI_HEADING = "settings-overview-ai-heading"
    const val DATA_HEADING = "settings-overview-data-heading"
    const val APPEARANCE = "settings-overview-appearance"
    const val LANGUAGE = "settings-overview-language"
    const val FONTS = "settings-overview-fonts"
    const val AI_PROVIDERS = "settings-overview-ai-providers"
    const val STORAGE_FILES = "settings-overview-storage-files"
    const val CACHE_MANAGEMENT = "settings-overview-cache-management"
    const val BACKUP_RESTORE = "settings-overview-backup-restore"
}

data class SettingsOverviewActions(
    val onOpenAppearance: () -> Unit = {},
    val onOpenLanguage: () -> Unit = {},
    val onOpenFonts: () -> Unit = {},
    val onOpenAiProviders: () -> Unit = {},
    val onOpenStorageFiles: () -> Unit = {},
    val onOpenCacheManagement: () -> Unit = {},
    val onOpenBackupRestore: () -> Unit = {},
)

/**
 * Content-only Settings overview grouping backed sections by category.
 *
 * Only categories with implemented settings screens are listed; each category opens a dedicated
 * section screen rather than expanding a single long form. Unimplemented categories stay absent
 * until their settings exist.
 */
@Composable
fun SettingsOverviewScreen(
    actions: SettingsOverviewActions,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = StudioSpacing.content, vertical = StudioSpacing.large)
            .testTag(SettingsOverviewTestTags.SCREEN),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.large),
    ) {
        Text(
            text = stringResource(R.string.settings_overview_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SettingsCategory(
            title = stringResource(R.string.settings_overview_personalization_heading),
            modifier = Modifier.testTag(SettingsOverviewTestTags.PERSONALIZATION_HEADING),
        ) {
            StudioListCard(
                title = stringResource(R.string.appearance_title),
                supportingText = stringResource(R.string.settings_overview_appearance_summary),
                onClick = actions.onOpenAppearance,
                modifier = Modifier.testTag(SettingsOverviewTestTags.APPEARANCE),
            )
            StudioListCard(
                title = stringResource(R.string.language_title),
                supportingText = stringResource(R.string.settings_overview_language_summary),
                onClick = actions.onOpenLanguage,
                modifier = Modifier.testTag(SettingsOverviewTestTags.LANGUAGE),
            )
        }
        SettingsCategory(
            title = stringResource(R.string.settings_overview_content_heading),
            modifier = Modifier.testTag(SettingsOverviewTestTags.CONTENT_HEADING),
        ) {
            StudioListCard(
                title = stringResource(R.string.fonts_title),
                supportingText = stringResource(R.string.settings_overview_fonts_summary),
                onClick = actions.onOpenFonts,
                modifier = Modifier.testTag(SettingsOverviewTestTags.FONTS),
            )
        }
        SettingsCategory(
            title = stringResource(R.string.settings_overview_ai_heading),
            modifier = Modifier.testTag(SettingsOverviewTestTags.AI_HEADING),
        ) {
            StudioListCard(
                title = stringResource(R.string.ai_settings_title),
                supportingText = stringResource(R.string.settings_overview_ai_summary),
                onClick = actions.onOpenAiProviders,
                modifier = Modifier.testTag(SettingsOverviewTestTags.AI_PROVIDERS),
            )
        }
        SettingsCategory(
            title = stringResource(R.string.settings_overview_data_heading),
            modifier = Modifier.testTag(SettingsOverviewTestTags.DATA_HEADING),
        ) {
            StudioListCard(
                title = stringResource(R.string.storage_title),
                supportingText = stringResource(R.string.settings_overview_storage_summary),
                onClick = actions.onOpenStorageFiles,
                modifier = Modifier.testTag(SettingsOverviewTestTags.STORAGE_FILES),
            )
            StudioListCard(
                title = stringResource(R.string.cache_title),
                supportingText = stringResource(R.string.settings_overview_cache_summary),
                onClick = actions.onOpenCacheManagement,
                modifier = Modifier.testTag(SettingsOverviewTestTags.CACHE_MANAGEMENT),
            )
            StudioListCard(
                title = stringResource(R.string.backup_title),
                supportingText = stringResource(R.string.settings_overview_backup_summary),
                onClick = actions.onOpenBackupRestore,
                modifier = Modifier.testTag(SettingsOverviewTestTags.BACKUP_RESTORE),
            )
        }
    }
}

@Composable
private fun SettingsCategory(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium)) {
        StudioSectionHeader(
            title = title,
            modifier = modifier,
            titleStyle = MaterialTheme.typography.titleMedium,
        )
        content()
    }
}
