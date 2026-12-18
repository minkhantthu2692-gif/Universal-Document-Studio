package com.universaldocumentstudio.app.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.domain.settings.AppIconVariant
import com.universaldocumentstudio.app.domain.settings.ShapePreference
import com.universaldocumentstudio.app.ui.theme.StudioSpacing
import com.universaldocumentstudio.app.ui.theme.studioShapes
import com.universaldocumentstudio.app.ui.theme.toShapeProfile

object AppearancePreferencesTestTags {
    const val SCREEN = "appearance-screen"
    const val LOADING = "appearance-loading"
    const val LOAD_ERROR = "appearance-load-error"
    const val RETRY = "appearance-retry"
    const val MONOCHROME_PREVIEW = "appearance-monochrome-preview"
    const val SHAPE_PREVIEW = "appearance-shape-preview"
    const val RESET = "appearance-reset"
    const val CANCEL = "appearance-cancel"
    const val APPLY = "appearance-apply"
    const val SAVE_ERROR = "appearance-save-error"
    const val ICON_SWITCH_ERROR = "appearance-icon-switch-error"
    const val ICON_SWITCH_RETRY = "appearance-icon-switch-retry"
    const val ICON_OPTION_PREFIX = "appearance-icon-option"
    const val SHAPE_OPTION_PREFIX = "appearance-shape-option"

    fun iconOption(variant: AppIconVariant): String = "$ICON_OPTION_PREFIX-${variant.name}"

    fun shapeOption(profile: ShapePreference): String = "$SHAPE_OPTION_PREFIX-${profile.name}"
}

data class AppearancePreferencesActions(
    val onIconSelect: (AppIconVariant) -> Unit,
    val onShapeSelect: (ShapePreference) -> Unit,
    val onReset: () -> Unit,
    val onCancel: () -> Unit,
    val onApply: () -> Unit,
    val onRetryIconSwitch: () -> Unit,
    val onRetryLoad: () -> Unit,
)

@Composable
fun AppearancePreferencesRoute(
    modifier: Modifier = Modifier,
    viewModel: AppearancePreferencesViewModel = viewModel(
        factory = AppearancePreferencesViewModel.factory(LocalContext.current.applicationContext),
    ),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    AppearancePreferencesScreen(
        state = state,
        actions = AppearancePreferencesActions(
            onIconSelect = viewModel::selectAppIcon,
            onShapeSelect = viewModel::selectShapeProfile,
            onReset = viewModel::resetToDefaults,
            onCancel = viewModel::cancelChanges,
            onApply = viewModel::applyChanges,
            onRetryIconSwitch = viewModel::retryIconSwitch,
            onRetryLoad = viewModel::retryLoad,
        ),
        modifier = modifier,
    )
}

/**
 * Content-only appearance section backed by persisted settings.
 *
 * Draft controls update only the preview until Apply. The screen does not create its own Scaffold
 * so a future Settings destination can host it inside the shell's single Scaffold.
 */
@Composable
fun AppearancePreferencesScreen(
    state: AppearancePreferencesUiState,
    actions: AppearancePreferencesActions,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = StudioSpacing.content, vertical = StudioSpacing.large)
            .testTag(AppearancePreferencesTestTags.SCREEN),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.large),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
            Text(
                text = stringResource(R.string.appearance_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(R.string.appearance_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        when {
            state.isLoading -> LoadingState()
            state.loadFailed -> LoadErrorState(onRetry = actions.onRetryLoad)
            else -> {
                AppIconSection(
                    selected = state.draft.appIconVariant,
                    enabled = !state.isSaving,
                    onSelect = actions.onIconSelect,
                )
                ShapeSection(
                    selected = state.draft.shapeProfile,
                    enabled = !state.isSaving,
                    onSelect = actions.onShapeSelect,
                )
                if (state.saveFailed) {
                    Message(
                        text = stringResource(R.string.appearance_save_error),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag(AppearancePreferencesTestTags.SAVE_ERROR),
                    )
                }
                if (state.iconSwitchFailed) {
                    IconSwitchError(
                        enabled = !state.isSaving,
                        onRetry = actions.onRetryIconSwitch,
                    )
                }
                AppearanceActions(state = state, actions = actions)
            }
        }
    }
}

@Composable
private fun LoadingState() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(AppearancePreferencesTestTags.LOADING),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
        Text(
            text = stringResource(R.string.appearance_loading),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun LoadErrorState(onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(AppearancePreferencesTestTags.LOAD_ERROR),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        Message(
            text = stringResource(R.string.appearance_load_error),
            color = MaterialTheme.colorScheme.error,
        )
        Button(
            onClick = onRetry,
            modifier = Modifier.testTag(AppearancePreferencesTestTags.RETRY),
        ) {
            Text(stringResource(R.string.appearance_retry))
        }
    }
}

@Composable
private fun AppIconSection(
    selected: AppIconVariant,
    enabled: Boolean,
    onSelect: (AppIconVariant) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium)) {
        SectionHeading(stringResource(R.string.appearance_icon_section))
        Text(
            text = stringResource(R.string.appearance_icon_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        AppIconVariant.entries.forEach { variant ->
            AppIconOptionRow(
                variant = variant,
                selected = selected == variant,
                enabled = enabled,
                onSelect = { onSelect(variant) },
            )
        }
        MonochromePreview()
    }
}

@Composable
private fun AppIconOptionRow(
    variant: AppIconVariant,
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
            .testTag(AppearancePreferencesTestTags.iconOption(variant)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIconPreview(variant = variant)
        Spacer(modifier = Modifier.width(StudioSpacing.medium))
        Text(
            text = stringResource(variant.labelRes()),
            style = MaterialTheme.typography.titleMedium,
            color = contentColor,
            modifier = Modifier.weight(1f),
        )
        RadioButton(
            selected = selected,
            onClick = null,
            enabled = enabled,
        )
    }
}

@Composable
private fun AppIconPreview(variant: AppIconVariant) {
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(colorResource(variant.backgroundColorRes())),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(variant.foregroundDrawableRes()),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun MonochromePreview() {
    val description = stringResource(R.string.appearance_icon_monochrome_description)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = StudioSpacing.small)
            .testTag(AppearancePreferencesTestTags.MONOCHROME_PREVIEW),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_launcher_monochrome),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(32.dp),
            )
        }
        Spacer(modifier = Modifier.width(StudioSpacing.medium))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.appearance_icon_monochrome_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShapeSection(
    selected: ShapePreference,
    enabled: Boolean,
    onSelect: (ShapePreference) -> Unit,
) {
    val options = listOf(
        ShapePreference.BALANCED to stringResource(R.string.shape_profile_balanced),
        ShapePreference.ROUNDED to stringResource(R.string.shape_profile_rounded),
        ShapePreference.EXPRESSIVE to stringResource(R.string.shape_profile_expressive),
    )
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium)) {
        SectionHeading(stringResource(R.string.appearance_shape_section))
        Text(
            text = stringResource(R.string.appearance_shape_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = selected == option.first,
                    onClick = { onSelect(option.first) },
                    enabled = enabled,
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    modifier = Modifier.testTag(
                        AppearancePreferencesTestTags.shapeOption(option.first),
                    ),
                    label = {
                        Text(
                            text = option.second,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }
        ShapePreview(shapePreference = selected)
    }
}

@Composable
private fun ShapePreview(shapePreference: ShapePreference) {
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme,
        typography = MaterialTheme.typography,
        shapes = studioShapes(shapePreference.toShapeProfile()),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(AppearancePreferencesTestTags.SHAPE_PREVIEW),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier.padding(StudioSpacing.large),
                verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
            ) {
                Text(
                    text = stringResource(R.string.appearance_preview_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(R.string.appearance_preview_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) {
                        Text(
                            text = stringResource(R.string.appearance_preview_button),
                            style = MaterialTheme.typography.labelLarge,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(
                                horizontal = StudioSpacing.large,
                                vertical = StudioSpacing.medium,
                            ),
                        )
                    }
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    ) {
                        Text(
                            text = stringResource(R.string.appearance_preview_outlined),
                            style = MaterialTheme.typography.labelLarge,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(
                                horizontal = StudioSpacing.large,
                                vertical = StudioSpacing.medium,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IconSwitchError(
    enabled: Boolean,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(AppearancePreferencesTestTags.ICON_SWITCH_ERROR),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.small),
    ) {
        Message(
            text = stringResource(R.string.appearance_icon_switch_error),
            color = MaterialTheme.colorScheme.error,
        )
        TextButton(
            onClick = onRetry,
            enabled = enabled,
            modifier = Modifier.testTag(AppearancePreferencesTestTags.ICON_SWITCH_RETRY),
        ) {
            Text(stringResource(R.string.appearance_icon_switch_retry))
        }
    }
}

@Composable
private fun AppearanceActions(
    state: AppearancePreferencesUiState,
    actions: AppearancePreferencesActions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium)) {
        TextButton(
            onClick = actions.onReset,
            enabled = state.canReset,
            modifier = Modifier.testTag(AppearancePreferencesTestTags.RESET),
        ) {
            Text(stringResource(R.string.appearance_reset))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
        ) {
            OutlinedButton(
                onClick = actions.onCancel,
                enabled = state.canCancel,
                modifier = Modifier
                    .weight(1f)
                    .testTag(AppearancePreferencesTestTags.CANCEL),
            ) {
                Text(stringResource(R.string.appearance_cancel))
            }
            Button(
                onClick = actions.onApply,
                enabled = state.canApply,
                modifier = Modifier
                    .weight(1f)
                    .testTag(AppearancePreferencesTestTags.APPLY),
            ) {
                if (state.isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = LocalContentColor.current,
                    )
                    Spacer(modifier = Modifier.width(StudioSpacing.small))
                    Text(stringResource(R.string.appearance_applying))
                } else {
                    Text(stringResource(R.string.appearance_apply))
                }
            }
        }
    }
}

@Composable
private fun SectionHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun Message(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = color,
        modifier = modifier,
    )
}

private fun AppIconVariant.labelRes(): Int = when (this) {
    AppIconVariant.STUDIO -> R.string.appearance_icon_studio
    AppIconVariant.MIDNIGHT -> R.string.appearance_icon_midnight
    AppIconVariant.PAPER -> R.string.appearance_icon_paper
}

private fun AppIconVariant.backgroundColorRes(): Int = when (this) {
    AppIconVariant.STUDIO -> R.color.ic_launcher_background
    AppIconVariant.MIDNIGHT -> R.color.ic_launcher_midnight_background
    AppIconVariant.PAPER -> R.color.ic_launcher_paper_background
}

private fun AppIconVariant.foregroundDrawableRes(): Int = when (this) {
    AppIconVariant.STUDIO -> R.drawable.ic_launcher_foreground
    AppIconVariant.MIDNIGHT -> R.drawable.ic_launcher_foreground_midnight
    AppIconVariant.PAPER -> R.drawable.ic_launcher_foreground_paper
}
