package com.universaldocumentstudio.app.ui.workspace

import androidx.compose.ui.text.TextRange
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.domain.editor.EditableImageKind
import com.universaldocumentstudio.app.domain.editor.MyanmarText
import com.universaldocumentstudio.app.domain.ir.ImageFit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceToolbarModelTest {

    @Test
    fun noSelectionHasNoToolbar() {
        assertNull(deriveWorkspaceToolbar(WorkspaceSelection.None))
    }

    @Test
    fun textSelectionShowsOnlyImplementedTextFormattingAndOverflow() {
        val model = requireNotNull(
            deriveWorkspaceToolbar(
                selection = WorkspaceSelection.Text(1, 4),
                capabilities = WorkspaceToolbarCapabilities(
                    textCanFormat = true,
                    textBold = true,
                    textItalic = false,
                    canUndo = true,
                    canRedo = false,
                ),
            ),
        )

        assertEquals(WorkspaceContentType.TEXT, model.contentType)
        assertEquals(R.string.workspace_toolbar_label_text, model.labelRes)
        assertEquals(
            listOf(WorkspaceToolbarAction.TEXT_BOLD, WorkspaceToolbarAction.TEXT_ITALIC),
            model.primary.map { it.action },
        )
        assertTrue(model.primary[0].toggled)
        assertFalse(model.primary[1].toggled)
        assertTrue(model.primary.all { it.enabled })
        assertEquals(
            listOf(
                WorkspaceToolbarAction.UNDO,
                WorkspaceToolbarAction.REDO,
                WorkspaceToolbarAction.LOAD_SAMPLE,
                WorkspaceToolbarAction.CLEAR,
            ),
            model.overflow.map { it.action },
        )
        assertEquals(listOf(true, false, true, true), model.overflow.map { it.enabled })
        assertNull(model.panel)
        assertFalse(model.hasPanel)
        assertTrue(model.hasOverflow)
    }

    @Test
    fun textSelectionWithoutRangeDisablesFormattingWithReason() {
        val model = requireNotNull(
            deriveWorkspaceToolbar(
                selection = WorkspaceSelection.Text(2, 2),
                capabilities = WorkspaceToolbarCapabilities(
                    textCanFormat = false,
                    textBold = true,
                    textItalic = true,
                ),
            ),
        )

        model.primary.forEach { item ->
            assertFalse(item.enabled)
            assertTrue(item.toggled)
            assertEquals(R.string.workspace_toolbar_select_text_reason, item.disabledReasonRes)
        }
    }

    @Test
    fun myanmarClusterSelectionEnablesTextToolbarAndFormattingCommand() {
        val state = DocumentWorkspaceState()
        val text = state.richTextState.value.text
        val cluster = requireNotNull(MyanmarText.snapSelection(text, 0, 6))
        state.onTextValueChange(
            state.richTextState.value.copy(selection = TextRange(cluster.start, cluster.end)),
        )
        state.selectBlock(WorkspaceContentType.TEXT)

        val model = requireNotNull(state.toolbarModel())
        assertEquals(WorkspaceContentType.TEXT, model.contentType)
        assertTrue(model.primary.first { it.action == WorkspaceToolbarAction.TEXT_BOLD }.enabled)
        assertTrue(model.primary.first { it.action == WorkspaceToolbarAction.TEXT_ITALIC }.enabled)

        state.performToolbarAction(WorkspaceToolbarAction.TEXT_BOLD)

        assertTrue(state.richTextState.document.styleAt(cluster.start).bold)
        assertTrue(
            requireNotNull(state.toolbarModel())
                .primary
                .first { it.action == WorkspaceToolbarAction.TEXT_BOLD }
                .toggled,
        )
        assertEquals(WorkspaceSelection.Text(cluster.start, cluster.end), state.selection)
    }

    @Test
    fun tableSelectionShowsHeaderSpanSplitAndGroupedRowColumnPanel() {
        val model = requireNotNull(
            deriveWorkspaceToolbar(
                selection = WorkspaceSelection.TableCell(0, 0),
                capabilities = WorkspaceToolbarCapabilities(
                    tableHasSelection = true,
                    tableHeaderSelected = true,
                    canUndo = true,
                    canRedo = false,
                ),
            ),
        )

        assertEquals(WorkspaceContentType.TABLE, model.contentType)
        assertEquals(R.string.workspace_toolbar_label_table, model.labelRes)
        assertEquals(
            listOf(
                WorkspaceToolbarAction.TABLE_HEADER,
                WorkspaceToolbarAction.TABLE_SET_SPAN,
                WorkspaceToolbarAction.TABLE_SPLIT,
            ),
            model.primary.map { it.action },
        )
        assertTrue(model.primary[0].toggled)
        assertTrue(model.primary.all { it.enabled })
        assertEquals(
            listOf(
                WorkspaceToolbarAction.UNDO,
                WorkspaceToolbarAction.REDO,
                WorkspaceToolbarAction.LOAD_SAMPLE,
            ),
            model.overflow.map { it.action },
        )
        assertEquals(listOf(true, false, true), model.overflow.map { it.enabled })

        val panel = requireNotNull(model.panel)
        assertTrue(model.hasPanel)
        assertEquals(
            listOf(R.string.workspace_toolbar_group_rows, R.string.workspace_toolbar_group_columns),
            panel.groups.map { it.titleRes },
        )
        assertEquals(
            listOf(
                WorkspaceToolbarAction.TABLE_ROW_ABOVE,
                WorkspaceToolbarAction.TABLE_ROW_BELOW,
                WorkspaceToolbarAction.TABLE_DELETE_ROW,
            ),
            panel.groups[0].items.map { it.action },
        )
        assertEquals(
            listOf(
                WorkspaceToolbarAction.TABLE_COLUMN_LEFT,
                WorkspaceToolbarAction.TABLE_COLUMN_RIGHT,
                WorkspaceToolbarAction.TABLE_DELETE_COLUMN,
            ),
            panel.groups[1].items.map { it.action },
        )
        assertTrue(panel.groups.flatMap { it.items }.all { it.enabled })
        assertFalse(panel.showRotationControl)
        assertFalse(panel.showUnknownFitNote)
    }

    @Test
    fun tableSelectionWithoutAnchorDisablesContextualActions() {
        val model = requireNotNull(
            deriveWorkspaceToolbar(
                selection = WorkspaceSelection.TableCell(0, 0),
                capabilities = WorkspaceToolbarCapabilities(tableHasSelection = false),
            ),
        )

        assertTrue(model.primary.all { !it.enabled })
        assertTrue(requireNotNull(model.panel).groups.flatMap { it.items }.all { !it.enabled })
    }

    @Test
    fun imageSelectionShowsRotationPrimaryFitPanelAndOverflow() {
        val model = requireNotNull(
            deriveWorkspaceToolbar(
                selection = WorkspaceSelection.Image,
                capabilities = WorkspaceToolbarCapabilities(
                    imageIsImage = true,
                    imageFit = ImageFit.COVER,
                    imageAssetsAvailable = true,
                    canUndo = true,
                    canRedo = true,
                ),
            ),
        )

        assertEquals(WorkspaceContentType.IMAGE, model.contentType)
        assertEquals(R.string.workspace_toolbar_label_image, model.labelRes)
        assertEquals(
            listOf(
                WorkspaceToolbarAction.IMAGE_ROTATE_LEFT,
                WorkspaceToolbarAction.IMAGE_ROTATE_RIGHT,
                WorkspaceToolbarAction.IMAGE_RESET_ROTATION,
            ),
            model.primary.map { it.action },
        )
        assertEquals(
            listOf(
                WorkspaceToolbarAction.UNDO,
                WorkspaceToolbarAction.REDO,
                WorkspaceToolbarAction.IMAGE_CHOOSE_ASSET,
                WorkspaceToolbarAction.IMAGE_LOAD_IMAGE_SAMPLE,
                WorkspaceToolbarAction.IMAGE_LOAD_FIGURE_SAMPLE,
            ),
            model.overflow.map { it.action },
        )
        assertTrue(model.overflow.all { it.enabled })

        val panel = requireNotNull(model.panel)
        assertTrue(panel.showRotationControl)
        assertFalse(panel.showUnknownFitNote)
        assertEquals(listOf(R.string.image_editor_fit), panel.groups.map { it.titleRes })
        val fitItems = panel.groups.single().items
        assertEquals(
            listOf(
                WorkspaceToolbarAction.IMAGE_FIT_CONTAIN,
                WorkspaceToolbarAction.IMAGE_FIT_COVER,
                WorkspaceToolbarAction.IMAGE_FIT_FILL,
                WorkspaceToolbarAction.IMAGE_FIT_NONE,
            ),
            fitItems.map { it.action },
        )
        assertEquals(listOf(false, true, false, false), fitItems.map { it.toggled })
        assertTrue(fitItems.all { it.enabled })
    }

    @Test
    fun missingImageAssetsDisablesAssetChooserOnly() {
        val model = requireNotNull(
            deriveWorkspaceToolbar(
                selection = WorkspaceSelection.Image,
                capabilities = WorkspaceToolbarCapabilities(
                    imageIsImage = true,
                    imageAssetsAvailable = false,
                    canUndo = true,
                    canRedo = true,
                ),
            ),
        )

        val chooser = model.overflow.single {
            it.action == WorkspaceToolbarAction.IMAGE_CHOOSE_ASSET
        }
        assertFalse(chooser.enabled)
        assertTrue(
            model.overflow
                .filter { it.action != WorkspaceToolbarAction.IMAGE_CHOOSE_ASSET }
                .all { it.enabled },
        )
    }

    @Test
    fun figureSelectionKeepsRotationButHidesImageFit() {
        val model = requireNotNull(
            deriveWorkspaceToolbar(
                selection = WorkspaceSelection.Image,
                capabilities = WorkspaceToolbarCapabilities(
                    imageIsImage = false,
                    imageFit = ImageFit.CONTAIN,
                    imageAssetsAvailable = true,
                ),
            ),
        )

        assertEquals(
            listOf(
                WorkspaceToolbarAction.IMAGE_ROTATE_LEFT,
                WorkspaceToolbarAction.IMAGE_ROTATE_RIGHT,
                WorkspaceToolbarAction.IMAGE_RESET_ROTATION,
            ),
            model.primary.map { it.action },
        )
        val panel = requireNotNull(model.panel)
        assertTrue(panel.groups.isEmpty())
        assertTrue(panel.showRotationControl)
        assertFalse(panel.showUnknownFitNote)
        val allActions = model.primary + model.overflow + panel.groups.flatMap { it.items }
        assertTrue(allActions.none { it.action in WorkspaceToolbarAction.imageFitActions })
    }

    @Test
    fun unknownImageFitShowsNoteWithoutToggledFit() {
        val model = requireNotNull(
            deriveWorkspaceToolbar(
                selection = WorkspaceSelection.Image,
                capabilities = WorkspaceToolbarCapabilities(
                    imageIsImage = true,
                    imageFit = ImageFit.UNKNOWN,
                ),
            ),
        )

        val panel = requireNotNull(model.panel)
        assertTrue(panel.showUnknownFitNote)
        assertTrue(panel.groups.single().items.none { it.toggled })
    }

    @Test
    fun equationSelectionHasUndoRedoPrimaryAndOverflowClear() {
        val model = requireNotNull(
            deriveWorkspaceToolbar(
                selection = WorkspaceSelection.Equation,
                capabilities = WorkspaceToolbarCapabilities(
                    canUndo = true,
                    canRedo = false,
                    equationEmpty = false,
                ),
            ),
        )

        assertEquals(WorkspaceContentType.EQUATION, model.contentType)
        assertEquals(R.string.workspace_toolbar_label_equation, model.labelRes)
        assertEquals(
            listOf(
                WorkspaceToolbarAction.UNDO,
                WorkspaceToolbarAction.REDO,
                WorkspaceToolbarAction.EQUATION_LOAD_SAMPLE,
            ),
            model.primary.map { it.action },
        )
        assertEquals(listOf(true, false, true), model.primary.map { it.enabled })
        assertEquals(listOf(WorkspaceToolbarAction.CLEAR), model.overflow.map { it.action })
        assertTrue(model.overflow.single().enabled)
        assertNull(model.panel)
    }

    @Test
    fun emptyEquationDisablesClearWithReason() {
        val model = requireNotNull(
            deriveWorkspaceToolbar(
                selection = WorkspaceSelection.Equation,
                capabilities = WorkspaceToolbarCapabilities(equationEmpty = true),
            ),
        )

        val clear = model.overflow.single()
        assertEquals(WorkspaceToolbarAction.CLEAR, clear.action)
        assertFalse(clear.enabled)
        assertEquals(R.string.workspace_toolbar_nothing_to_clear, clear.disabledReasonRes)
    }

    @Test
    fun initialTextSelectionIsSynchronizedWithTheTextModel() {
        val state = DocumentWorkspaceState(WorkspaceSelection.Text(0, 5))

        val model = requireNotNull(state.toolbarModel())

        assertEquals(WorkspaceSelection.Text(0, 5), state.selection)
        assertTrue(model.primary.first { it.action == WorkspaceToolbarAction.TEXT_BOLD }.enabled)
    }

    @Test
    fun textToolbarCommandsUpdateHistorySampleAndSelection() {
        val state = DocumentWorkspaceState()
        val text = state.richTextState.value.text
        val cluster = requireNotNull(MyanmarText.snapSelection(text, 0, 6))
        state.onTextValueChange(
            state.richTextState.value.copy(selection = TextRange(cluster.start, cluster.end)),
        )
        state.selectBlock(WorkspaceContentType.TEXT)
        state.performToolbarAction(WorkspaceToolbarAction.TEXT_BOLD)

        state.performToolbarAction(WorkspaceToolbarAction.UNDO)
        assertFalse(state.richTextState.document.styleAt(cluster.start).bold)
        assertTrue(
            requireNotNull(state.toolbarModel())
                .overflow
                .first { it.action == WorkspaceToolbarAction.REDO }
                .enabled,
        )

        state.performToolbarAction(WorkspaceToolbarAction.REDO)
        assertTrue(state.richTextState.document.styleAt(cluster.start).bold)

        state.performToolbarAction(WorkspaceToolbarAction.LOAD_SAMPLE)
        assertEquals(text, state.richTextState.value.text)
        assertTrue(state.selection is WorkspaceSelection.Text)

        state.performToolbarAction(WorkspaceToolbarAction.CLEAR)
        assertEquals("", state.richTextState.value.text)
        assertTrue(state.selection is WorkspaceSelection.Text)
    }

    @Test
    fun tableToolbarCommandsMutateHeaderRowsColumnsSpanAndHistory() {
        val state = DocumentWorkspaceState()
        state.selectBlock(WorkspaceContentType.TABLE)
        assertTrue(state.tableState.selectedIsHeader)

        state.performToolbarAction(WorkspaceToolbarAction.TABLE_HEADER)
        assertFalse(state.tableState.selectedIsHeader)
        state.performToolbarAction(WorkspaceToolbarAction.UNDO)
        assertTrue(state.tableState.selectedIsHeader)

        state.performToolbarAction(WorkspaceToolbarAction.TABLE_SPLIT)
        val splitCell = requireNotNull(state.tableState.table.anchorAt(0, 0))
        assertEquals(1, splitCell.columnSpan)

        val rowsBefore = state.tableState.table.rows.size
        state.performToolbarAction(WorkspaceToolbarAction.TABLE_ROW_ABOVE)
        assertEquals(rowsBefore + 1, state.tableState.table.rows.size)

        val columnsBefore = state.tableState.table.columnCount
        state.performToolbarAction(WorkspaceToolbarAction.TABLE_COLUMN_LEFT)
        assertEquals(columnsBefore + 1, state.tableState.table.columnCount)
        assertTrue(state.selection is WorkspaceSelection.TableCell)
    }

    @Test
    fun imageToolbarCommandsMutateRotationFitKindAndHistory() {
        val state = DocumentWorkspaceState()
        state.selectBlock(WorkspaceContentType.IMAGE)
        assertEquals(0.0, state.imageState.image.rotationDegrees, 0.0)

        state.performToolbarAction(WorkspaceToolbarAction.IMAGE_ROTATE_LEFT)
        assertEquals(270.0, state.imageState.image.rotationDegrees, 0.0)

        state.performToolbarAction(WorkspaceToolbarAction.IMAGE_ROTATE_RIGHT)
        assertEquals(0.0, state.imageState.image.rotationDegrees, 0.0)

        state.performToolbarAction(WorkspaceToolbarAction.IMAGE_FIT_COVER)
        assertEquals(ImageFit.COVER, state.imageState.image.fit)

        state.performToolbarAction(WorkspaceToolbarAction.UNDO)
        assertEquals(ImageFit.CONTAIN, state.imageState.image.fit)
        state.performToolbarAction(WorkspaceToolbarAction.REDO)
        assertEquals(ImageFit.COVER, state.imageState.image.fit)

        val assetId = state.imageState.image.assetId
        state.performToolbarAction(WorkspaceToolbarAction.IMAGE_CHOOSE_ASSET)
        assertEquals(assetId, state.imageState.image.assetId)

        state.performToolbarAction(WorkspaceToolbarAction.IMAGE_LOAD_FIGURE_SAMPLE)
        assertEquals(EditableImageKind.FIGURE, state.imageState.image.kind)
        val figureModel = requireNotNull(state.toolbarModel())
        assertTrue(requireNotNull(figureModel.panel).groups.isEmpty())
        assertTrue(figureModel.panel!!.showRotationControl)
    }

    @Test
    fun equationToolbarCommandsClearUndoAndLoadSample() {
        val state = DocumentWorkspaceState()
        state.selectBlock(WorkspaceContentType.EQUATION)

        state.performToolbarAction(WorkspaceToolbarAction.CLEAR)
        assertTrue(state.equationState.equation.isEmpty)
        val clearedModel = requireNotNull(state.toolbarModel())
        val clear = clearedModel.overflow.single()
        assertFalse(clear.enabled)
        assertEquals(R.string.workspace_toolbar_nothing_to_clear, clear.disabledReasonRes)

        state.performToolbarAction(WorkspaceToolbarAction.UNDO)
        assertFalse(state.equationState.equation.isEmpty)

        state.performToolbarAction(WorkspaceToolbarAction.EQUATION_LOAD_SAMPLE)
        assertFalse(state.equationState.equation.isEmpty)
        assertEquals(WorkspaceSelection.Equation, state.selection)
    }

    @Test
    fun actionsFromAnotherContentTypeOrClearedSelectionAreIgnored() {
        val state = DocumentWorkspaceState()
        state.selectBlock(WorkspaceContentType.TEXT)
        val text = state.richTextState.value.text

        state.performToolbarAction(WorkspaceToolbarAction.TABLE_ROW_ABOVE)
        state.performToolbarAction(WorkspaceToolbarAction.IMAGE_ROTATE_LEFT)
        state.performToolbarAction(WorkspaceToolbarAction.EQUATION_LOAD_SAMPLE)
        assertEquals(text, state.richTextState.value.text)

        state.selectBlock(WorkspaceContentType.TABLE)
        val rowsBefore = state.tableState.table.rows.size
        state.clearSelection()
        state.performToolbarAction(WorkspaceToolbarAction.TABLE_ROW_ABOVE)
        assertEquals(rowsBefore, state.tableState.table.rows.size)
        assertNull(state.toolbarModel())
    }

    @Test
    fun fitActionsMapOnlyToImplementedImageFits() {
        assertEquals(ImageFit.CONTAIN, WorkspaceToolbarAction.IMAGE_FIT_CONTAIN.toImageFitOrNull())
        assertEquals(ImageFit.COVER, WorkspaceToolbarAction.IMAGE_FIT_COVER.toImageFitOrNull())
        assertEquals(ImageFit.FILL, WorkspaceToolbarAction.IMAGE_FIT_FILL.toImageFitOrNull())
        assertEquals(ImageFit.NONE, WorkspaceToolbarAction.IMAGE_FIT_NONE.toImageFitOrNull())
        assertNull(WorkspaceToolbarAction.IMAGE_ROTATE_LEFT.toImageFitOrNull())
        assertNull(WorkspaceToolbarAction.TEXT_BOLD.toImageFitOrNull())
    }
}
