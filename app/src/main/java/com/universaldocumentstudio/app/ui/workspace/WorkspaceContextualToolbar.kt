package com.universaldocumentstudio.app.ui.workspace

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.ui.theme.StudioSpacing
import kotlin.math.roundToInt

object WorkspaceToolbarTestTags {
    const val SURFACE = "workspace-toolbar"
    const val PRIMARY = "workspace-toolbar-primary"
    const val OVERFLOW = "workspace-toolbar-overflow"
    const val MORE = "workspace-toolbar-more"
    const val EXPAND = "workspace-toolbar-expand"
    const val PANEL = "workspace-toolbar-panel"
    const val ROTATION = "workspace-toolbar-rotation"

    fun action(action: WorkspaceToolbarAction): String =
        "workspace-toolbar-action-${action.name.lowercase()}"
}

/**
 * One selection-driven contextual toolbar for the unified document workspace.
 *
 * The toolbar only renders items supplied by [WorkspaceToolbarModel]; callers derive that model
 * from the explicit workspace selection and current content models. Primary actions stay in a
 * horizontally scrollable row with 48 dp Material controls, secondary commands live in a short
 * overflow menu, and properties open in an inline expandable panel.
 */
@Composable
internal fun WorkspaceContextualToolbar(
    model: WorkspaceToolbarModel,
    onAction: (WorkspaceToolbarAction) -> Unit,
    modifier: Modifier = Modifier,
    imageRotationDegrees: Double = 0.0,
    onImageRotationChange: (Double) -> Unit = {},
    initialPanelExpanded: Boolean = false,
) {
    var overflowExpanded by remember(model.contentType) { mutableStateOf(false) }
    var panelExpanded by remember(model.contentType) { mutableStateOf(initialPanelExpanded) }
    val toolbarLabel = stringResource(model.labelRes)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(WorkspaceToolbarTestTags.SURFACE)
            .semantics { paneTitle = toolbarLabel },
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 3.dp,
    ) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = WorkspaceMaxCanvasWidth)
                        .padding(
                            horizontal = StudioSpacing.small,
                            vertical = StudioSpacing.small,
                        ),
                    verticalArrangement = Arrangement.spacedBy(StudioSpacing.small),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(WorkspaceToolbarTestTags.PRIMARY),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall),
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
                        ) {
                            model.primary.forEach { item ->
                                WorkspaceToolbarItemControl(
                                    item = item,
                                    onAction = onAction,
                                )
                            }
                        }
                        if (model.hasOverflow) {
                            Box {
                                TextButton(
                                    onClick = { overflowExpanded = true },
                                    modifier = Modifier.testTag(WorkspaceToolbarTestTags.MORE),
                                ) {
                                    Text(stringResource(R.string.workspace_toolbar_more))
                                }
                                DropdownMenu(
                                    expanded = overflowExpanded,
                                    onDismissRequest = { overflowExpanded = false },
                                    modifier = Modifier.testTag(WorkspaceToolbarTestTags.OVERFLOW),
                                ) {
                                    model.overflow.forEach { item ->
                                        val reason = item.disabledReasonRes
                                            ?.takeIf { !item.enabled }
                                            ?.let { stringResource(it) }
                                        val itemModifier = Modifier
                                            .testTag(WorkspaceToolbarTestTags.action(item.action))
                                            .then(
                                                if (reason != null) {
                                                    Modifier.semantics { stateDescription = reason }
                                                } else {
                                                    Modifier
                                                },
                                            )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(item.action.labelRes)) },
                                            onClick = {
                                                overflowExpanded = false
                                                onAction(item.action)
                                            },
                                            enabled = item.enabled,
                                            modifier = itemModifier,
                                        )
                                    }
                                }
                            }
                        }
                        val panel = model.panel
                        if (panel != null) {
                            TextButton(
                                onClick = { panelExpanded = !panelExpanded },
                                modifier = Modifier.testTag(WorkspaceToolbarTestTags.EXPAND),
                            ) {
                                Text(
                                    stringResource(
                                        if (panelExpanded) {
                                            R.string.workspace_toolbar_hide_properties
                                        } else {
                                            R.string.workspace_toolbar_show_properties
                                        },
                                    ),
                                )
                            }
                        }
                    }
                    val panel = model.panel
                    if (panel != null && panelExpanded) {
                        WorkspaceToolbarPanelContent(
                            panel = panel,
                            rotationDegrees = imageRotationDegrees,
                            onRotationChange = onImageRotationChange,
                            onAction = onAction,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkspaceToolbarItemControl(
    item: WorkspaceToolbarItem,
    onAction: (WorkspaceToolbarAction) -> Unit,
) {
    val label = stringResource(item.action.labelRes)
    val reason = item.disabledReasonRes
        ?.takeIf { !item.enabled }
        ?.let { stringResource(it) }
    val controlModifier = Modifier
        .testTag(WorkspaceToolbarTestTags.action(item.action))
        .then(
            if (reason != null) {
                Modifier.semantics { stateDescription = reason }
            } else {
                Modifier
            },
        )
    if (item.action.isToggle) {
        FilterChip(
            selected = item.toggled,
            onClick = { onAction(item.action) },
            enabled = item.enabled,
            label = { Text(label) },
            modifier = controlModifier,
        )
    } else {
        TextButton(
            onClick = { onAction(item.action) },
            enabled = item.enabled,
            modifier = controlModifier,
        ) {
            Text(label)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkspaceToolbarPanelContent(
    panel: WorkspaceToolbarPanel,
    rotationDegrees: Double,
    onRotationChange: (Double) -> Unit,
    onAction: (WorkspaceToolbarAction) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(WorkspaceToolbarTestTags.PANEL),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.small),
    ) {
        panel.groups.forEach { group ->
            Text(
                text = stringResource(group.titleRes),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
                verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall),
            ) {
                group.items.forEach { item ->
                    WorkspaceToolbarItemControl(
                        item = item,
                        onAction = onAction,
                    )
                }
            }
        }
        if (panel.showUnknownFitNote) {
            Text(
                text = stringResource(R.string.image_editor_unknown_fit_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (panel.showRotationControl) {
            val rotationLabel = stringResource(
                R.string.image_editor_rotation_value,
                rotationDegrees.roundToInt(),
            )
            Text(
                text = rotationLabel,
                style = MaterialTheme.typography.labelLarge,
            )
            Slider(
                value = rotationDegrees.toFloat(),
                onValueChange = { onRotationChange(it.roundToInt().toDouble()) },
                valueRange = 0f..359f,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(WorkspaceToolbarTestTags.ROTATION)
                    .semantics { contentDescription = rotationLabel },
            )
        }
    }
}
