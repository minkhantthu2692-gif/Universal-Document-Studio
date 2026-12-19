package com.universaldocumentstudio.app.ui.workspace

import androidx.annotation.StringRes
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.domain.ir.ImageFit

/** Every command the contextual toolbar may display. Only implemented model operations exist here. */
enum class WorkspaceToolbarAction(
    @get:StringRes val labelRes: Int,
    val isToggle: Boolean = false,
) {
    TEXT_BOLD(R.string.editor_bold, isToggle = true),
    TEXT_ITALIC(R.string.editor_italic, isToggle = true),
    UNDO(R.string.editor_undo),
    REDO(R.string.editor_redo),
    LOAD_SAMPLE(R.string.editor_load_sample),
    CLEAR(R.string.editor_clear),
    EQUATION_LOAD_SAMPLE(R.string.equation_editor_load_sample),
    TABLE_HEADER(R.string.table_editor_header_row, isToggle = true),
    TABLE_SET_SPAN(R.string.table_editor_span),
    TABLE_SPLIT(R.string.table_editor_split),
    TABLE_ROW_ABOVE(R.string.table_editor_row_above),
    TABLE_ROW_BELOW(R.string.table_editor_row_below),
    TABLE_DELETE_ROW(R.string.table_editor_delete_row),
    TABLE_COLUMN_LEFT(R.string.table_editor_column_left),
    TABLE_COLUMN_RIGHT(R.string.table_editor_column_right),
    TABLE_DELETE_COLUMN(R.string.table_editor_delete_column),
    IMAGE_ROTATE_LEFT(R.string.image_editor_rotate_left),
    IMAGE_ROTATE_RIGHT(R.string.image_editor_rotate_right),
    IMAGE_RESET_ROTATION(R.string.image_editor_reset_rotation),
    IMAGE_CHOOSE_ASSET(R.string.image_editor_choose_asset),
    IMAGE_LOAD_IMAGE_SAMPLE(R.string.image_editor_load_image_sample),
    IMAGE_LOAD_FIGURE_SAMPLE(R.string.image_editor_load_figure_sample),
    IMAGE_FIT_CONTAIN(R.string.image_editor_fit_contain, isToggle = true),
    IMAGE_FIT_COVER(R.string.image_editor_fit_cover, isToggle = true),
    IMAGE_FIT_FILL(R.string.image_editor_fit_fill, isToggle = true),
    IMAGE_FIT_NONE(R.string.image_editor_fit_none, isToggle = true),
    ;

    fun toImageFitOrNull(): ImageFit? = when (this) {
        IMAGE_FIT_CONTAIN -> ImageFit.CONTAIN
        IMAGE_FIT_COVER -> ImageFit.COVER
        IMAGE_FIT_FILL -> ImageFit.FILL
        IMAGE_FIT_NONE -> ImageFit.NONE
        else -> null
    }

    companion object {
        internal val imageFitActions: List<WorkspaceToolbarAction> = listOf(
            IMAGE_FIT_CONTAIN,
            IMAGE_FIT_COVER,
            IMAGE_FIT_FILL,
            IMAGE_FIT_NONE,
        )
    }
}

data class WorkspaceToolbarItem(
    val action: WorkspaceToolbarAction,
    val enabled: Boolean = true,
    val toggled: Boolean = false,
    @get:StringRes val disabledReasonRes: Int? = null,
)

data class WorkspaceToolbarActionGroup(
    @get:StringRes val titleRes: Int,
    val items: List<WorkspaceToolbarItem>,
)

data class WorkspaceToolbarPanel(
    val groups: List<WorkspaceToolbarActionGroup> = emptyList(),
    val showRotationControl: Boolean = false,
    val showUnknownFitNote: Boolean = false,
)

data class WorkspaceToolbarModel(
    val contentType: WorkspaceContentType,
    @get:StringRes val labelRes: Int,
    val primary: List<WorkspaceToolbarItem>,
    val overflow: List<WorkspaceToolbarItem>,
    val panel: WorkspaceToolbarPanel? = null,
) {
    val hasOverflow: Boolean get() = overflow.isNotEmpty()
    val hasPanel: Boolean get() = panel != null
}

data class WorkspaceToolbarCapabilities(
    val textCanFormat: Boolean = false,
    val textBold: Boolean = false,
    val textItalic: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val tableHasSelection: Boolean = false,
    val tableHeaderSelected: Boolean = false,
    val imageIsImage: Boolean = false,
    val imageFit: ImageFit = ImageFit.UNKNOWN,
    val imageAssetsAvailable: Boolean = false,
    val equationEmpty: Boolean = false,
)

/**
 * Pure selection-to-toolbar derivation.
 *
 * Returns `null` when nothing is selected. Planned formatting, border, crop and formula/symbol
 * commands are intentionally absent until their models exist.
 */
internal fun deriveWorkspaceToolbar(
    selection: WorkspaceSelection,
    capabilities: WorkspaceToolbarCapabilities = WorkspaceToolbarCapabilities(),
): WorkspaceToolbarModel? = when (selection) {
    WorkspaceSelection.None -> null
    is WorkspaceSelection.Text -> textToolbar(capabilities)
    is WorkspaceSelection.TableCell -> tableToolbar(capabilities)
    WorkspaceSelection.Image -> imageToolbar(capabilities)
    WorkspaceSelection.Equation -> equationToolbar(capabilities)
}

private fun textToolbar(capabilities: WorkspaceToolbarCapabilities): WorkspaceToolbarModel {
    val formatReason = R.string.workspace_toolbar_select_text_reason
    return WorkspaceToolbarModel(
        contentType = WorkspaceContentType.TEXT,
        labelRes = R.string.workspace_toolbar_label_text,
        primary = listOf(
            WorkspaceToolbarItem(
                action = WorkspaceToolbarAction.TEXT_BOLD,
                enabled = capabilities.textCanFormat,
                toggled = capabilities.textBold,
                disabledReasonRes = formatReason.takeIf { !capabilities.textCanFormat },
            ),
            WorkspaceToolbarItem(
                action = WorkspaceToolbarAction.TEXT_ITALIC,
                enabled = capabilities.textCanFormat,
                toggled = capabilities.textItalic,
                disabledReasonRes = formatReason.takeIf { !capabilities.textCanFormat },
            ),
        ),
        overflow = listOf(
            WorkspaceToolbarItem(WorkspaceToolbarAction.UNDO, enabled = capabilities.canUndo),
            WorkspaceToolbarItem(WorkspaceToolbarAction.REDO, enabled = capabilities.canRedo),
            WorkspaceToolbarItem(WorkspaceToolbarAction.LOAD_SAMPLE),
            WorkspaceToolbarItem(WorkspaceToolbarAction.CLEAR),
        ),
    )
}

private fun tableToolbar(capabilities: WorkspaceToolbarCapabilities): WorkspaceToolbarModel {
    val enabled = capabilities.tableHasSelection
    val rowItems = listOf(
        WorkspaceToolbarItem(WorkspaceToolbarAction.TABLE_ROW_ABOVE, enabled = enabled),
        WorkspaceToolbarItem(WorkspaceToolbarAction.TABLE_ROW_BELOW, enabled = enabled),
        WorkspaceToolbarItem(WorkspaceToolbarAction.TABLE_DELETE_ROW, enabled = enabled),
    )
    val columnItems = listOf(
        WorkspaceToolbarItem(WorkspaceToolbarAction.TABLE_COLUMN_LEFT, enabled = enabled),
        WorkspaceToolbarItem(WorkspaceToolbarAction.TABLE_COLUMN_RIGHT, enabled = enabled),
        WorkspaceToolbarItem(WorkspaceToolbarAction.TABLE_DELETE_COLUMN, enabled = enabled),
    )
    return WorkspaceToolbarModel(
        contentType = WorkspaceContentType.TABLE,
        labelRes = R.string.workspace_toolbar_label_table,
        primary = listOf(
            WorkspaceToolbarItem(
                action = WorkspaceToolbarAction.TABLE_HEADER,
                enabled = enabled,
                toggled = capabilities.tableHeaderSelected,
            ),
            WorkspaceToolbarItem(WorkspaceToolbarAction.TABLE_SET_SPAN, enabled = enabled),
            WorkspaceToolbarItem(WorkspaceToolbarAction.TABLE_SPLIT, enabled = enabled),
        ),
        overflow = listOf(
            WorkspaceToolbarItem(WorkspaceToolbarAction.UNDO, enabled = capabilities.canUndo),
            WorkspaceToolbarItem(WorkspaceToolbarAction.REDO, enabled = capabilities.canRedo),
            WorkspaceToolbarItem(WorkspaceToolbarAction.LOAD_SAMPLE),
        ),
        panel = WorkspaceToolbarPanel(
            groups = listOf(
                WorkspaceToolbarActionGroup(
                    titleRes = R.string.workspace_toolbar_group_rows,
                    items = rowItems,
                ),
                WorkspaceToolbarActionGroup(
                    titleRes = R.string.workspace_toolbar_group_columns,
                    items = columnItems,
                ),
            ),
        ),
    )
}

private fun imageToolbar(capabilities: WorkspaceToolbarCapabilities): WorkspaceToolbarModel {
    val fitItems = WorkspaceToolbarAction.imageFitActions.map { action ->
        WorkspaceToolbarItem(
            action = action,
            enabled = capabilities.imageIsImage,
            toggled = capabilities.imageIsImage && capabilities.imageFit == action.toImageFitOrNull(),
        )
    }
    val fitGroups = if (capabilities.imageIsImage) {
        listOf(
            WorkspaceToolbarActionGroup(
                titleRes = R.string.image_editor_fit,
                items = fitItems,
            ),
        )
    } else {
        emptyList()
    }
    return WorkspaceToolbarModel(
        contentType = WorkspaceContentType.IMAGE,
        labelRes = R.string.workspace_toolbar_label_image,
        primary = listOf(
            WorkspaceToolbarItem(WorkspaceToolbarAction.IMAGE_ROTATE_LEFT),
            WorkspaceToolbarItem(WorkspaceToolbarAction.IMAGE_ROTATE_RIGHT),
            WorkspaceToolbarItem(WorkspaceToolbarAction.IMAGE_RESET_ROTATION),
        ),
        overflow = listOf(
            WorkspaceToolbarItem(WorkspaceToolbarAction.UNDO, enabled = capabilities.canUndo),
            WorkspaceToolbarItem(WorkspaceToolbarAction.REDO, enabled = capabilities.canRedo),
            WorkspaceToolbarItem(
                action = WorkspaceToolbarAction.IMAGE_CHOOSE_ASSET,
                enabled = capabilities.imageAssetsAvailable,
            ),
            WorkspaceToolbarItem(WorkspaceToolbarAction.IMAGE_LOAD_IMAGE_SAMPLE),
            WorkspaceToolbarItem(WorkspaceToolbarAction.IMAGE_LOAD_FIGURE_SAMPLE),
        ),
        panel = WorkspaceToolbarPanel(
            groups = fitGroups,
            showRotationControl = true,
            showUnknownFitNote = capabilities.imageIsImage && capabilities.imageFit == ImageFit.UNKNOWN,
        ),
    )
}

private fun equationToolbar(capabilities: WorkspaceToolbarCapabilities): WorkspaceToolbarModel =
    WorkspaceToolbarModel(
        contentType = WorkspaceContentType.EQUATION,
        labelRes = R.string.workspace_toolbar_label_equation,
        primary = listOf(
            WorkspaceToolbarItem(WorkspaceToolbarAction.UNDO, enabled = capabilities.canUndo),
            WorkspaceToolbarItem(WorkspaceToolbarAction.REDO, enabled = capabilities.canRedo),
            WorkspaceToolbarItem(WorkspaceToolbarAction.EQUATION_LOAD_SAMPLE),
        ),
        overflow = listOf(
            WorkspaceToolbarItem(
                action = WorkspaceToolbarAction.CLEAR,
                enabled = !capabilities.equationEmpty,
                disabledReasonRes = R.string.workspace_toolbar_nothing_to_clear
                    .takeIf { capabilities.equationEmpty },
            ),
        ),
    )
