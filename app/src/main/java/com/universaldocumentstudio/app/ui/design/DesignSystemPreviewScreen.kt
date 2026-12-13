package com.universaldocumentstudio.app.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.ui.theme.ShapeProfile
import com.universaldocumentstudio.app.ui.theme.StudioSpacing
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme
import com.universaldocumentstudio.app.ui.theme.shapeTokensFor

object DesignSystemTestTags {
    const val THEME_MODE_SELECTOR = "theme-mode-selector"
    const val SHAPE_PROFILE_SELECTOR = "shape-profile-selector"
    const val DYNAMIC_COLOR_SWITCH = "dynamic-color-switch"
    const val RESET_BUTTON = "reset-preview-button"

    const val THEME_MODE_OPTION_PREFIX = "theme-mode-option"
    const val SHAPE_PROFILE_OPTION_PREFIX = "shape-profile-option"

    fun themeModeOption(mode: ThemeMode): String = "$THEME_MODE_OPTION_PREFIX-$mode"

    fun shapeProfileOption(profile: ShapeProfile): String =
        "$SHAPE_PROFILE_OPTION_PREFIX-$profile"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DesignSystemPreviewScreen(
    themeMode: ThemeMode,
    shapeProfile: ShapeProfile,
    dynamicColor: Boolean,
    dynamicColorAvailable: Boolean,
    onThemeModeChange: (ThemeMode) -> Unit,
    onShapeProfileChange: (ShapeProfile) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.design_preview_title)) })
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = StudioSpacing.content, vertical = StudioSpacing.large),
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.section),
        ) {
            Text(
                text = stringResource(R.string.design_preview_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            PreviewSection(title = stringResource(R.string.design_theme_section)) {
                PreviewOptionSelector(
                    options = listOf(
                        ThemeMode.SYSTEM to stringResource(R.string.theme_mode_system),
                        ThemeMode.LIGHT to stringResource(R.string.theme_mode_light),
                        ThemeMode.DARK to stringResource(R.string.theme_mode_dark),
                    ),
                    selected = themeMode,
                    onSelected = onThemeModeChange,
                    optionTagPrefix = DesignSystemTestTags.THEME_MODE_OPTION_PREFIX,
                    modifier = Modifier.testTag(DesignSystemTestTags.THEME_MODE_SELECTOR),
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = StudioSpacing.small))
                DynamicColorRow(
                    checked = dynamicColor,
                    available = dynamicColorAvailable,
                    onCheckedChange = onDynamicColorChange,
                )
            }

            PreviewSection(title = stringResource(R.string.design_shape_section)) {
                PreviewOptionSelector(
                    options = listOf(
                        ShapeProfile.BALANCED to stringResource(R.string.shape_profile_balanced),
                        ShapeProfile.ROUNDED to stringResource(R.string.shape_profile_rounded),
                        ShapeProfile.EXPRESSIVE to stringResource(R.string.shape_profile_expressive),
                    ),
                    selected = shapeProfile,
                    onSelected = onShapeProfileChange,
                    optionTagPrefix = DesignSystemTestTags.SHAPE_PROFILE_OPTION_PREFIX,
                    modifier = Modifier.testTag(DesignSystemTestTags.SHAPE_PROFILE_SELECTOR),
                )
            }

            PreviewSection(title = stringResource(R.string.design_color_roles_section)) {
                ColorRoleGrid()
            }

            PreviewSection(title = stringResource(R.string.design_typography_section)) {
                TypographySpecimen()
            }

            PreviewSection(title = stringResource(R.string.design_shape_tokens_section)) {
                ShapeSpecimen(shapeProfile = shapeProfile)
            }

            OutlinedButton(
                onClick = onReset,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(DesignSystemTestTags.RESET_BUTTON),
            ) {
                Text(stringResource(R.string.design_reset))
            }
        }
    }
}

@Composable
private fun PreviewSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        content()
    }
}

@Composable
private fun <T> PreviewOptionSelector(
    options: List<Pair<T, String>>,
    selected: T,
    onSelected: (T) -> Unit,
    optionTagPrefix: String,
    modifier: Modifier = Modifier,
) {
    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = selected == option.first,
                onClick = { onSelected(option.first) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                modifier = Modifier.testTag("$optionTagPrefix-${option.first}"),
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
}

@Composable
private fun DynamicColorRow(
    checked: Boolean,
    available: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val title = stringResource(R.string.design_dynamic_color_title)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(
                    if (available) {
                        R.string.design_dynamic_color_description
                    } else {
                        R.string.design_dynamic_color_unavailable
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(StudioSpacing.medium))
        Switch(
            checked = checked && available,
            onCheckedChange = onCheckedChange,
            enabled = available,
            modifier = Modifier
                .testTag(DesignSystemTestTags.DYNAMIC_COLOR_SWITCH)
                .semantics { contentDescription = title },
        )
    }
}

@Composable
private fun ColorRoleGrid() {
    val scheme = MaterialTheme.colorScheme
    val roles = listOf(
        ColorRoleSwatchSpec(
            label = R.string.color_role_primary,
            onLabel = R.string.color_role_on_primary,
            container = scheme.primary,
            content = scheme.onPrimary,
        ),
        ColorRoleSwatchSpec(
            label = R.string.color_role_primary_container,
            onLabel = R.string.color_role_on_primary_container,
            container = scheme.primaryContainer,
            content = scheme.onPrimaryContainer,
        ),
        ColorRoleSwatchSpec(
            label = R.string.color_role_secondary,
            onLabel = R.string.color_role_on_secondary,
            container = scheme.secondary,
            content = scheme.onSecondary,
        ),
        ColorRoleSwatchSpec(
            label = R.string.color_role_secondary_container,
            onLabel = R.string.color_role_on_secondary_container,
            container = scheme.secondaryContainer,
            content = scheme.onSecondaryContainer,
        ),
        ColorRoleSwatchSpec(
            label = R.string.color_role_tertiary,
            onLabel = R.string.color_role_on_tertiary,
            container = scheme.tertiary,
            content = scheme.onTertiary,
        ),
        ColorRoleSwatchSpec(
            label = R.string.color_role_tertiary_container,
            onLabel = R.string.color_role_on_tertiary_container,
            container = scheme.tertiaryContainer,
            content = scheme.onTertiaryContainer,
        ),
        ColorRoleSwatchSpec(
            label = R.string.color_role_error,
            onLabel = R.string.color_role_on_error,
            container = scheme.error,
            content = scheme.onError,
        ),
        ColorRoleSwatchSpec(
            label = R.string.color_role_error_container,
            onLabel = R.string.color_role_on_error_container,
            container = scheme.errorContainer,
            content = scheme.onErrorContainer,
        ),
        ColorRoleSwatchSpec(
            label = R.string.color_role_surface,
            onLabel = R.string.color_role_on_surface,
            container = scheme.surface,
            content = scheme.onSurface,
        ),
        ColorRoleSwatchSpec(
            label = R.string.color_role_surface_container_high,
            onLabel = R.string.color_role_on_surface,
            container = scheme.surfaceContainerHigh,
            content = scheme.onSurface,
        ),
        ColorRoleSwatchSpec(
            label = R.string.color_role_surface_variant,
            onLabel = R.string.color_role_on_surface_variant,
            container = scheme.surfaceVariant,
            content = scheme.onSurfaceVariant,
        ),
        ColorRoleSwatchSpec(
            label = R.string.color_role_inverse_surface,
            onLabel = R.string.color_role_inverse_on_surface,
            container = scheme.inverseSurface,
            content = scheme.inverseOnSurface,
        ),
    )

    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
        roles.chunked(2).forEach { rowRoles ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
            ) {
                rowRoles.forEach { role ->
                    ColorRoleSwatch(role = role, modifier = Modifier.weight(1f))
                }
                if (rowRoles.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ColorRoleSwatch(
    role: ColorRoleSwatchSpec,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(68.dp)
            .clip(MaterialTheme.shapes.small)
            .background(role.container)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small)
            .padding(StudioSpacing.small),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = stringResource(role.label),
                style = MaterialTheme.typography.labelMedium,
                color = role.content,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(role.onLabel),
                style = MaterialTheme.typography.labelSmall,
                color = role.content,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TypographySpecimen() {
    val rows = listOf(
        R.string.typography_display_large to MaterialTheme.typography.displayLarge,
        R.string.typography_headline_medium to MaterialTheme.typography.headlineMedium,
        R.string.typography_title_large to MaterialTheme.typography.titleLarge,
        R.string.typography_body_large to MaterialTheme.typography.bodyLarge,
        R.string.typography_label_large to MaterialTheme.typography.labelLarge,
    )

    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium)) {
        rows.forEach { (label, style) ->
            TypographyRow(label = label, style = style)
        }
    }
}

@Composable
private fun TypographyRow(
    label: Int,
    style: TextStyle,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.typography_sample_short),
            style = style,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.width(96.dp),
            maxLines = 1,
        )
        Text(
            text = stringResource(label),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ShapeSpecimen(shapeProfile: ShapeProfile) {
    val tokens = shapeTokensFor(shapeProfile)
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
        ShapeTokenRow(
            label = R.string.shape_token_extra_small,
            radius = tokens.extraSmall,
            shape = MaterialTheme.shapes.extraSmall,
        )
        ShapeTokenRow(
            label = R.string.shape_token_small,
            radius = tokens.small,
            shape = MaterialTheme.shapes.small,
        )
        ShapeTokenRow(
            label = R.string.shape_token_medium,
            radius = tokens.medium,
            shape = MaterialTheme.shapes.medium,
        )
        ShapeTokenRow(
            label = R.string.shape_token_large,
            radius = tokens.large,
            shape = MaterialTheme.shapes.large,
        )
        ShapeTokenRow(
            label = R.string.shape_token_extra_large,
            radius = tokens.extraLarge,
            shape = MaterialTheme.shapes.extraLarge,
        )
    }
}

@Composable
private fun ShapeTokenRow(
    label: Int,
    radius: Dp,
    shape: Shape,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(72.dp)
                .height(40.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, shape)
                .border(1.dp, MaterialTheme.colorScheme.outline, shape),
        )
        Spacer(modifier = Modifier.width(StudioSpacing.medium))
        Text(
            text = stringResource(label),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stringResource(R.string.shape_radius_dp, radius.value.toInt()),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private data class ColorRoleSwatchSpec(
    val label: Int,
    val onLabel: Int,
    val container: Color,
    val content: Color,
)

@Preview(showBackground = true, widthDp = 412, heightDp = 2000)
@Composable
private fun DesignSystemPreviewScreenPreview() {
    UniversalDocumentStudioTheme(
        themeMode = ThemeMode.LIGHT,
        dynamicColor = false,
        shapeProfile = ShapeProfile.BALANCED,
    ) {
        DesignSystemPreviewScreen(
            themeMode = ThemeMode.LIGHT,
            shapeProfile = ShapeProfile.BALANCED,
            dynamicColor = false,
            dynamicColorAvailable = false,
            onThemeModeChange = {},
            onShapeProfileChange = {},
            onDynamicColorChange = {},
            onReset = {},
        )
    }
}
