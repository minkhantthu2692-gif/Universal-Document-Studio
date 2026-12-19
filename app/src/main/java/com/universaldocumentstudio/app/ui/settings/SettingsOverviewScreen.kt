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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.ui.components.StudioListCard
import com.universaldocumentstudio.app.ui.theme.StudioSpacing

object SettingsOverviewTestTags {
    const val SCREEN = "settings-overview-screen"
    const val APPEARANCE = "settings-overview-appearance"
    const val AI_PROVIDERS = "settings-overview-ai-providers"
}

data class SettingsOverviewActions(
    val onOpenAppearance: () -> Unit = {},
    val onOpenAiProviders: () -> Unit = {},
)

/**
 * Content-only Settings overview listing only backed sections. Dedicated section screens remain
 * nested routes under Settings until UI.11 expands the category list.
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
            modifier = Modifier.semantics { heading() },
        )
        StudioListCard(
            title = stringResource(R.string.appearance_title),
            supportingText = stringResource(R.string.settings_overview_appearance_summary),
            onClick = actions.onOpenAppearance,
            modifier = Modifier.testTag(SettingsOverviewTestTags.APPEARANCE),
        )
        StudioListCard(
            title = stringResource(R.string.ai_settings_title),
            supportingText = stringResource(R.string.settings_overview_ai_summary),
            onClick = actions.onOpenAiProviders,
            modifier = Modifier.testTag(SettingsOverviewTestTags.AI_PROVIDERS),
        )
    }
}
