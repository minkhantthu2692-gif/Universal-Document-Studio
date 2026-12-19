package com.universaldocumentstudio.app.ui.workspace

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.ui.components.StudioSectionHeader
import com.universaldocumentstudio.app.ui.editor.EquationEditorContent
import com.universaldocumentstudio.app.ui.editor.ImageAssetDialog
import com.universaldocumentstudio.app.ui.editor.ImageEditorContent
import com.universaldocumentstudio.app.ui.editor.RichTextEditorContent
import com.universaldocumentstudio.app.ui.editor.SAMPLE_IMAGE_ASSETS
import com.universaldocumentstudio.app.ui.editor.TableEditorContent
import com.universaldocumentstudio.app.ui.editor.TableSpanDialog
import com.universaldocumentstudio.app.ui.theme.StudioSpacing

object WorkspaceTestTags {
    const val SURFACE = "workspace-surface"
    const val CANVAS = "workspace-canvas"
    const val NOTICE = "workspace-notice"
    const val CLEAR_SELECTION = "workspace-clear-selection"

    fun block(type: WorkspaceContentType): String =
        "workspace-block-${type.name.lowercase()}"
}

internal val WorkspaceMaxCanvasWidth = 560.dp

/**
 * Portrait-first unified sample workspace.
 *
 * All P3.3-P3.6 editors are content blocks in one lazy canvas instead of top-level tabs. Only the
 * selected block expands into its editor; every block and the top bar label the workspace as an
 * unsaved in-memory sample. One selection-driven contextual toolbar is docked above the bottom
 * inset/IME and only renders commands backed by the current content model. This screen is
 * content-only because the shell owns the single top bar and hides primary navigation while the
 * workspace is open.
 */
@Composable
fun DocumentWorkspaceScreen(
    state: DocumentWorkspaceState,
    modifier: Modifier = Modifier,
) {
    DocumentWorkspaceContent(state = state, modifier = modifier)
}

@Composable
internal fun DocumentWorkspaceContent(
    state: DocumentWorkspaceState,
    modifier: Modifier = Modifier,
    initialPanelExpanded: Boolean = false,
) {
    val selectionType = state.selection.selectedType()
    var showSpanDialog by remember(selectionType) { mutableStateOf(false) }
    var showAssetDialog by remember(selectionType) { mutableStateOf(false) }
    val toolbarModel = state.toolbarModel()

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .testTag(WorkspaceTestTags.SURFACE),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = WorkspaceMaxCanvasWidth)
                    .fillMaxSize()
                    .testTag(WorkspaceTestTags.CANVAS),
                contentPadding = PaddingValues(
                    horizontal = StudioSpacing.content,
                    vertical = StudioSpacing.large,
                ),
                verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
            ) {
                item(key = "sample-notice") {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(WorkspaceTestTags.NOTICE),
                    ) {
                        Text(
                            text = stringResource(R.string.workspace_sample_notice),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(StudioSpacing.medium),
                        )
                    }
                }
                item(key = "content-heading") {
                    StudioSectionHeader(
                        title = stringResource(R.string.workspace_content_heading),
                        titleStyle = MaterialTheme.typography.titleMedium,
                        action = if (state.selection != WorkspaceSelection.None) {
                            {
                                TextButton(
                                    onClick = state::clearSelection,
                                    modifier = Modifier.testTag(WorkspaceTestTags.CLEAR_SELECTION),
                                ) {
                                    Text(stringResource(R.string.workspace_clear_selection))
                                }
                            }
                        } else {
                            null
                        },
                    )
                }
                items(
                    items = WorkspaceContentType.entries,
                    key = { type -> type.name },
                ) { type ->
                    WorkspaceBlock(
                        type = type,
                        state = state,
                        selected = state.selection.isSelected(type),
                        onSelect = { state.selectBlock(type) },
                    )
                }
            }
        }
        if (toolbarModel != null) {
            WorkspaceContextualToolbar(
                model = toolbarModel,
                onAction = { action ->
                    when (action) {
                        WorkspaceToolbarAction.TABLE_SET_SPAN -> {
                            if (
                                state.selection is WorkspaceSelection.TableCell &&
                                state.tableState.selectedCell != null
                            ) {
                                showSpanDialog = true
                            }
                        }

                        WorkspaceToolbarAction.IMAGE_CHOOSE_ASSET -> {
                            if (state.selection == WorkspaceSelection.Image) {
                                showAssetDialog = true
                            }
                        }

                        else -> state.performToolbarAction(action)
                    }
                },
                imageRotationDegrees = state.imageState.image.rotationDegrees,
                onImageRotationChange = { value ->
                    state.editImage { edit { withRotation(value) } }
                },
                initialPanelExpanded = initialPanelExpanded,
            )
        }
    }

    if (showSpanDialog && selectionType == WorkspaceContentType.TABLE) {
        val selectedCell = state.tableState.selectedCell
        if (selectedCell != null) {
            TableSpanDialog(
                initialRowSpan = selectedCell.rowSpan,
                initialColumnSpan = selectedCell.columnSpan,
                onDismiss = { showSpanDialog = false },
                onApply = { rowSpan, columnSpan ->
                    showSpanDialog = false
                    state.editTable {
                        val row = selectedRow
                        val column = selectedColumn
                        edit { withCellSpan(row, column, rowSpan, columnSpan) }
                    }
                },
            )
        }
    }

    if (showAssetDialog && selectionType == WorkspaceContentType.IMAGE) {
        ImageAssetDialog(
            assets = SAMPLE_IMAGE_ASSETS,
            selectedAssetId = state.imageState.image.assetId,
            onDismiss = { showAssetDialog = false },
            onSelect = { assetId ->
                showAssetDialog = false
                state.editImage { selectAsset(assetId) }
            },
        )
    }
}

@Composable
private fun WorkspaceBlock(
    type: WorkspaceContentType,
    state: DocumentWorkspaceState,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val shape = MaterialTheme.shapes.large
    val border = if (selected) {
        BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }
    val blockModifier = Modifier
        .fillMaxWidth()
        .testTag(WorkspaceTestTags.block(type))
        .semantics { this.selected = selected }

    if (selected) {
        Surface(
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = border,
            modifier = blockModifier,
        ) {
            Column {
                WorkspaceBlockHeader(type = type, selected = true)
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = StudioSpacing.large),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                WorkspaceEditor(
                    type = type,
                    state = state,
                    modifier = Modifier.padding(
                        start = StudioSpacing.large,
                        end = StudioSpacing.large,
                        top = StudioSpacing.medium,
                        bottom = StudioSpacing.large,
                    ),
                )
            }
        }
    } else {
        Surface(
            onClick = onSelect,
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = border,
            modifier = blockModifier,
        ) {
            Column {
                WorkspaceBlockHeader(type = type, selected = false)
                WorkspaceBlockPreview(type = type, state = state)
            }
        }
    }
}

@Composable
private fun WorkspaceBlockHeader(
    type: WorkspaceContentType,
    selected: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = StudioSpacing.large,
                vertical = StudioSpacing.medium,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall),
        ) {
            Text(
                text = stringResource(type.titleRes),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(
                    if (selected) {
                        R.string.workspace_block_selected
                    } else {
                        R.string.workspace_block_tap_to_edit
                    },
                ),
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
private fun WorkspaceBlockPreview(
    type: WorkspaceContentType,
    state: DocumentWorkspaceState,
) {
    val preview = when (type) {
        WorkspaceContentType.TEXT -> state.richTextState.document.text.trim()
            .ifEmpty { stringResource(R.string.workspace_text_preview_empty) }

        WorkspaceContentType.TABLE -> stringResource(
            R.string.workspace_table_preview,
            state.tableState.table.rows.size,
            state.tableState.table.columnCount,
        )

        WorkspaceContentType.IMAGE -> state.imageState.image.run {
            title?.takeIf { it.isNotBlank() }
                ?: caption?.takeIf { it.isNotBlank() }
                ?: altText.takeIf { it.isNotBlank() }
        } ?: stringResource(R.string.workspace_image_preview_empty)

        WorkspaceContentType.EQUATION -> state.equationState.equation.run {
            plainText.takeIf { it.isNotBlank() }
                ?: latex.takeIf { it.isNotBlank() }
        } ?: stringResource(R.string.equation_editor_preview_empty)
    }
    Text(
        text = preview,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(
            start = StudioSpacing.large,
            end = StudioSpacing.large,
            bottom = StudioSpacing.large,
        ),
    )
}

@Composable
private fun WorkspaceEditor(
    type: WorkspaceContentType,
    state: DocumentWorkspaceState,
    modifier: Modifier = Modifier,
) {
    when (type) {
        WorkspaceContentType.TEXT -> RichTextEditorContent(
            value = state.richTextState.value,
            document = state.richTextState.document,
            canUndo = state.richTextState.canUndo,
            canRedo = state.richTextState.canRedo,
            onValueChange = state::onTextValueChange,
            onToggle = state::toggleText,
            onUndo = state::undoText,
            onRedo = state::redoText,
            onLoadSample = state::loadTextSample,
            onClear = state::clearText,
            showInlineActions = false,
            modifier = modifier,
        )

        WorkspaceContentType.TABLE -> TableEditorContent(
            table = state.tableState.table,
            selectedRow = state.tableState.selectedRow,
            selectedColumn = state.tableState.selectedColumn,
            canUndo = state.tableState.canUndo,
            canRedo = state.tableState.canRedo,
            error = state.tableState.error,
            onSelect = state::selectTableCell,
            onCellTextChange = { row, column, text ->
                state.editTable {
                    edit { withCellText(row, column, text) }
                }
            },
            onToggleHeader = { enabled ->
                state.editTable {
                    val row = selectedRow
                    edit { withRowHeader(row, enabled) }
                }
            },
            onSetSpan = { rowSpan, columnSpan ->
                state.editTable {
                    val row = selectedRow
                    val column = selectedColumn
                    edit { withCellSpan(row, column, rowSpan, columnSpan) }
                }
            },
            onSplit = {
                state.editTable {
                    val row = selectedRow
                    val column = selectedColumn
                    edit { withCellSpan(row, column, 1, 1) }
                }
            },
            onInsertRowAbove = {
                state.editTable {
                    val row = selectedRow
                    edit { insertRow(row) }
                }
            },
            onInsertRowBelow = {
                state.editTable {
                    val row = selectedRow
                    edit { insertRow(row + 1) }
                }
            },
            onDeleteRow = {
                state.editTable {
                    val row = selectedRow
                    edit { removeRow(row) }
                }
            },
            onInsertColumnLeft = {
                state.editTable {
                    val column = selectedColumn
                    edit { insertColumn(column) }
                }
            },
            onInsertColumnRight = {
                state.editTable {
                    val column = selectedColumn
                    edit { insertColumn(column + 1) }
                }
            },
            onDeleteColumn = {
                state.editTable {
                    val column = selectedColumn
                    edit { removeColumn(column) }
                }
            },
            onUndo = { state.editTable { undo() } },
            onRedo = { state.editTable { redo() } },
            onLoadSample = { state.editTable { loadSample() } },
            showInlineActions = false,
            modifier = modifier,
        )

        WorkspaceContentType.IMAGE -> ImageEditorContent(
            image = state.imageState.image,
            assets = SAMPLE_IMAGE_ASSETS,
            canUndo = state.imageState.canUndo,
            canRedo = state.imageState.canRedo,
            error = state.imageState.error,
            onAltTextChange = { value ->
                state.editImage { edit { withAltText(value) } }
            },
            onTitleChange = { value ->
                state.editImage { edit { withTitle(value.ifEmpty { null }) } }
            },
            onCaptionChange = { value ->
                state.editImage { edit { withCaption(value.ifEmpty { null }) } }
            },
            onFitChange = { fit ->
                state.editImage { edit { withFit(fit) } }
            },
            onRotationChange = { value ->
                state.editImage { edit { withRotation(value) } }
            },
            onRotateLeft = {
                state.editImage { edit { withRotation(rotationDegrees - 90.0) } }
            },
            onRotateRight = {
                state.editImage { edit { withRotation(rotationDegrees + 90.0) } }
            },
            onResetRotation = {
                state.editImage { edit { withRotation(sourceRotationDegrees) } }
            },
            onSelectAsset = { assetId ->
                state.editImage { selectAsset(assetId) }
            },
            onUndo = { state.editImage { undo() } },
            onRedo = { state.editImage { redo() } },
            onLoadImageSample = { state.editImage { loadImageSample() } },
            onLoadFigureSample = { state.editImage { loadFigureSample() } },
            showInlineActions = false,
            modifier = modifier,
        )

        WorkspaceContentType.EQUATION -> EquationEditorContent(
            equation = state.equationState.equation,
            canUndo = state.equationState.canUndo,
            canRedo = state.equationState.canRedo,
            onLatexChange = { value ->
                state.editEquation { setLatex(value) }
            },
            onMathMlChange = { value ->
                state.editEquation { setMathMl(value) }
            },
            onPlainTextChange = { value ->
                state.editEquation { setPlainText(value) }
            },
            onUndo = { state.editEquation { undo() } },
            onRedo = { state.editEquation { redo() } },
            onLoadSample = { state.editEquation { loadSample() } },
            onClear = { state.editEquation { clear() } },
            showInlineActions = false,
            modifier = modifier,
        )
    }
}
