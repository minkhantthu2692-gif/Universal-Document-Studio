package com.universaldocumentstudio.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.domain.settings.LanguagePreference
import com.universaldocumentstudio.app.ui.components.StudioErrorState
import com.universaldocumentstudio.app.ui.components.StudioLoadingState
import com.universaldocumentstudio.app.ui.components.StudioSectionHeader
import com.universaldocumentstudio.app.ui.theme.StudioSpacing

object LanguageSettingsTestTags {
    const val SCREEN = "language-screen"
    const val LOADING = "language-loading"
    const val LOAD_ERROR = "language-load-error"
    const val RETRY = "language-retry"
    const val SAVING = "language-saving"
    const val SAVE_ERROR = "language-save-error"
    const val OPTION_PREFIX = "language-option"

    fun option(language: LanguagePreference): String = "$OPTION_PREFIX-${language.name}"
}

data class LanguageSettingsActions(
    val onSelectLanguage: (LanguagePreference) -> Unit = {},
    val onRetryLoad: () -> Unit = {},
)

@Composable
fun LanguageSettingsRoute(
    modifier: Modifier = Modifier,
    viewModel: LanguageSettingsViewModel = viewModel(
        factory = LanguageSettingsViewModel.factory(LocalContext.current.applicationContext),
    ),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LanguageSettingsScreen(
        state = state,
        actions = LanguageSettingsActions(
            onSelectLanguage = viewModel::selectLanguage,
            onRetryLoad = viewModel::retryLoad,
        ),
        modifier = modifier,
    )
}

/**
 * Content-only app language section backed by persisted settings.
 *
 * The screen does not create its own Scaffold so the Settings destination can host it inside the
 * shell's single Scaffold. Choices save immediately and apply to app screens without a restart.
 */
@Composable
fun LanguageSettingsScreen(
    state: LanguageSettingsUiState,
    actions: LanguageSettingsActions,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = StudioSpacing.content, vertical = StudioSpacing.large)
            .testTag(LanguageSettingsTestTags.SCREEN),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.large),
    ) {
        Text(
            text = stringResource(R.string.language_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when {
            state.isLoading -> StudioLoadingState(
                label = stringResource(R.string.language_loading),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(LanguageSettingsTestTags.LOADING),
            )

            state.loadFailed -> StudioErrorState(
                message = stringResource(R.string.language_load_error),
                messageModifier = Modifier.testTag(LanguageSettingsTestTags.LOAD_ERROR),
                retryLabel = stringResource(R.string.language_retry),
                onRetry = actions.onRetryLoad,
                retryModifier = Modifier.testTag(LanguageSettingsTestTags.RETRY),
                modifier = Modifier.fillMaxWidth(),
            )

            else -> {
                StudioSectionHeader(
                    title = stringResource(R.string.language_section_app_language),
                )
                LanguagePreference.entries.forEach { option ->
                    LanguageOptionRow(
                        option = option,
                        selected = state.selectedLanguage == option,
                        enabled = state.canChoose,
                        onSelect = { actions.onSelectLanguage(option) },
                    )
                }
                Text(
                    text = stringResource(R.string.language_applies_immediately),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.isSaving) {
                    StudioLoadingState(
                        label = stringResource(R.string.language_saving),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(LanguageSettingsTestTags.SAVING),
                    )
                }
                if (state.saveFailed) {
                    Text(
                        text = stringResource(R.string.language_save_error),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .testTag(LanguageSettingsTestTags.SAVE_ERROR)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        }
    }
}

@Composable
private fun LanguageOptionRow(
    option: LanguagePreference,
    selected: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val supportingColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(containerColor)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onSelect,
            )
            .padding(horizontal = StudioSpacing.medium, vertical = StudioSpacing.small)
            .testTag(LanguageSettingsTestTags.option(option)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall),
        ) {
            Text(
                text = stringResource(option.titleRes()),
                style = MaterialTheme.typography.titleMedium,
                color = contentColor,
            )
            Text(
                text = stringResource(option.summaryRes()),
                style = MaterialTheme.typography.bodySmall,
                color = supportingColor,
            )
        }
        RadioButton(
            selected = selected,
            onClick = null,
            enabled = enabled,
        )
    }
}

private fun LanguagePreference.titleRes(): Int = when (this) {
    LanguagePreference.SYSTEM -> R.string.language_option_system_title
    LanguagePreference.ENGLISH -> R.string.language_option_english_title
    LanguagePreference.MYANMAR -> R.string.language_option_myanmar_title
}

private fun LanguagePreference.summaryRes(): Int = when (this) {
    LanguagePreference.SYSTEM -> R.string.language_option_system_summary
    LanguagePreference.ENGLISH -> R.string.language_option_english_summary
    LanguagePreference.MYANMAR -> R.string.language_option_myanmar_summary
}
