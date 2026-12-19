package com.universaldocumentstudio.app.ui.workspace

import androidx.annotation.StringRes
import com.universaldocumentstudio.app.R

/** Content blocks hosted by the unified document workspace. */
enum class WorkspaceContentType(
    @get:StringRes val titleRes: Int,
) {
    TEXT(R.string.editor_title),
    TABLE(R.string.table_editor_title),
    IMAGE(R.string.image_editor_title),
    EQUATION(R.string.equation_editor_title),
}

/**
 * One explicit workspace selection at a time.
 *
 * Text ranges and table cells carry the model position the selection refers to; object
 * selections name the selected image/figure or equation block. UI.6 derives contextual toolbar
 * actions from this state and the current content models.
 */
sealed interface WorkspaceSelection {
    data object None : WorkspaceSelection

    data class Text(
        val start: Int,
        val end: Int,
    ) : WorkspaceSelection {
        init {
            require(start >= 0) { "start must be non-negative" }
            require(end >= start) { "end must not precede start" }
        }
    }

    data class TableCell(
        val row: Int,
        val column: Int,
    ) : WorkspaceSelection {
        init {
            require(row >= 0) { "row must be non-negative" }
            require(column >= 0) { "column must be non-negative" }
        }
    }

    data object Image : WorkspaceSelection

    data object Equation : WorkspaceSelection
}

internal fun WorkspaceSelection.selectedType(): WorkspaceContentType? = when (this) {
    WorkspaceSelection.None -> null
    is WorkspaceSelection.Text -> WorkspaceContentType.TEXT
    is WorkspaceSelection.TableCell -> WorkspaceContentType.TABLE
    WorkspaceSelection.Image -> WorkspaceContentType.IMAGE
    WorkspaceSelection.Equation -> WorkspaceContentType.EQUATION
}

internal fun WorkspaceSelection.isSelected(type: WorkspaceContentType): Boolean =
    selectedType() == type
