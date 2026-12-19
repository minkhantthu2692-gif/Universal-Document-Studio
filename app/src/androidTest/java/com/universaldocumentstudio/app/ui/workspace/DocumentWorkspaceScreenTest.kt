package com.universaldocumentstudio.app.ui.workspace

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universaldocumentstudio.app.ui.editor.EquationEditorTestTags
import com.universaldocumentstudio.app.ui.editor.ImageEditorTestTags
import com.universaldocumentstudio.app.ui.editor.RichTextEditorTestTags
import com.universaldocumentstudio.app.ui.editor.TableEditorTestTags
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DocumentWorkspaceScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun tappingTextBlockShowsInlineEditorAndClearSelectionCollapsesIt() {
        setWorkspace()

        composeRule.onAllNodesWithTag(RichTextEditorTestTags.EDITOR).assertCountEquals(0)
        composeRule.onAllNodesWithTag(WorkspaceTestTags.CLEAR_SELECTION).assertCountEquals(0)
        composeRule.onAllNodesWithTag(WorkspaceToolbarTestTags.SURFACE).assertCountEquals(0)

        composeRule.onNodeWithTag(WorkspaceTestTags.block(WorkspaceContentType.TEXT))
            .assertIsDisplayed()
            .performClick()

        composeRule.onNodeWithTag(RichTextEditorTestTags.EDITOR).assertIsDisplayed()
        composeRule.onNodeWithTag(WorkspaceTestTags.CLEAR_SELECTION).assertIsDisplayed()
        composeRule.onNodeWithTag(WorkspaceToolbarTestTags.SURFACE).assertIsDisplayed()
        composeRule.onNodeWithTag(WorkspaceToolbarTestTags.action(WorkspaceToolbarAction.TEXT_BOLD))
            .assertIsDisplayed()
        composeRule.onAllNodesWithTag(RichTextEditorTestTags.BOLD).assertCountEquals(0)
        composeRule.onAllNodesWithTag(RichTextEditorTestTags.UNDO).assertCountEquals(0)
        composeRule.runOnIdle {
            assertTrue(state.selection is WorkspaceSelection.Text)
        }

        composeRule.onNodeWithTag(WorkspaceTestTags.CLEAR_SELECTION).performClick()

        composeRule.onAllNodesWithTag(RichTextEditorTestTags.EDITOR).assertCountEquals(0)
        composeRule.onAllNodesWithTag(WorkspaceTestTags.CLEAR_SELECTION).assertCountEquals(0)
        composeRule.onAllNodesWithTag(WorkspaceToolbarTestTags.SURFACE).assertCountEquals(0)
        composeRule.runOnIdle {
            assertEquals(WorkspaceSelection.None, state.selection)
        }
    }

    @Test
    fun tableToolbarShowsHeaderOverflowAndExpandablePropertiesPanel() {
        setWorkspace()

        scrollToBlock(WorkspaceContentType.TABLE)
        composeRule.onNodeWithTag(WorkspaceTestTags.block(WorkspaceContentType.TABLE)).performClick()
        scrollToTag(TableEditorTestTags.SURFACE)

        composeRule.onNodeWithTag(WorkspaceToolbarTestTags.SURFACE).assertIsDisplayed()
        composeRule.onNodeWithTag(WorkspaceToolbarTestTags.action(WorkspaceToolbarAction.TABLE_HEADER))
            .assertIsDisplayed()
            .assertIsOn()
        composeRule.onAllNodesWithTag(TableEditorTestTags.HEADER).assertCountEquals(0)
        composeRule.onAllNodesWithTag(TableEditorTestTags.ROW_ABOVE).assertCountEquals(0)
        composeRule.onAllNodesWithTag(WorkspaceToolbarTestTags.PANEL).assertCountEquals(0)

        composeRule.onNodeWithTag(WorkspaceToolbarTestTags.action(WorkspaceToolbarAction.TABLE_HEADER))
            .performClick()
            .assertIsOff()

        composeRule.onNodeWithTag(WorkspaceToolbarTestTags.EXPAND).performClick()
        composeRule.onNodeWithTag(WorkspaceToolbarTestTags.PANEL).assertIsDisplayed()
        composeRule.onNodeWithTag(WorkspaceToolbarTestTags.action(WorkspaceToolbarAction.TABLE_ROW_ABOVE))
            .assertIsDisplayed()
        composeRule.onNodeWithTag(WorkspaceToolbarTestTags.action(WorkspaceToolbarAction.TABLE_COLUMN_LEFT))
            .assertIsDisplayed()

        composeRule.onNodeWithTag(WorkspaceToolbarTestTags.EXPAND).performClick()
        composeRule.onAllNodesWithTag(WorkspaceToolbarTestTags.PANEL).assertCountEquals(0)
    }

    @Test
    fun overflowMenuDispatchesActionAndDismisses() {
        setWorkspace()

        scrollToBlock(WorkspaceContentType.TABLE)
        composeRule.onNodeWithTag(WorkspaceTestTags.block(WorkspaceContentType.TABLE)).performClick()
        scrollToTag(TableEditorTestTags.SURFACE)

        composeRule.onNodeWithTag(WorkspaceToolbarTestTags.MORE).performClick()
        composeRule.onNodeWithTag(WorkspaceToolbarTestTags.OVERFLOW).assertIsDisplayed()
        composeRule.onNodeWithTag(WorkspaceToolbarTestTags.action(WorkspaceToolbarAction.LOAD_SAMPLE))
            .assertIsDisplayed()
            .performClick()

        composeRule.onAllNodesWithTag(WorkspaceToolbarTestTags.OVERFLOW).assertCountEquals(0)
        composeRule.onNodeWithTag(WorkspaceToolbarTestTags.SURFACE).assertIsDisplayed()
    }

    @Test
    fun imageToolbarShowsRotationAndOpensAssetPickerSheet() {
        setWorkspace()

        scrollToBlock(WorkspaceContentType.IMAGE)
        composeRule.onNodeWithTag(WorkspaceTestTags.block(WorkspaceContentType.IMAGE)).performClick()
        scrollToTag(ImageEditorTestTags.SURFACE)

        composeRule.onNodeWithTag(WorkspaceToolbarTestTags.SURFACE).assertIsDisplayed()
        composeRule.onNodeWithTag(WorkspaceToolbarTestTags.action(WorkspaceToolbarAction.IMAGE_ROTATE_LEFT))
            .assertIsDisplayed()
        composeRule.onAllNodesWithTag(ImageEditorTestTags.ROTATE_LEFT).assertCountEquals(0)
        composeRule.onAllNodesWithTag(ImageEditorTestTags.CHOOSE_ASSET).assertCountEquals(0)

        composeRule.onNodeWithTag(WorkspaceToolbarTestTags.EXPAND).performClick()
        composeRule.onNodeWithTag(WorkspaceToolbarTestTags.PANEL).assertIsDisplayed()
        composeRule.onNodeWithTag(WorkspaceToolbarTestTags.ROTATION).assertIsDisplayed()
        composeRule.onNodeWithTag(
            WorkspaceToolbarTestTags.action(WorkspaceToolbarAction.IMAGE_FIT_COVER),
        ).assertIsDisplayed()

        composeRule.onNodeWithTag(WorkspaceToolbarTestTags.MORE).performClick()
        composeRule.onNodeWithTag(WorkspaceToolbarTestTags.action(WorkspaceToolbarAction.IMAGE_CHOOSE_ASSET))
            .performClick()
        composeRule.onNodeWithTag(ImageEditorTestTags.ASSET_PICKER).assertIsDisplayed()
        composeRule.onNodeWithTag(ImageEditorTestTags.asset("sample-photo")).performClick()
        composeRule.onAllNodesWithTag(ImageEditorTestTags.ASSET_PICKER).assertCountEquals(0)
        composeRule.runOnIdle {
            assertEquals("sample-photo", state.imageState.image.assetId)
        }
    }

    @Test
    fun tableSpanDialogOpensFromToolbarAndRetainsDomainFailure() {
        setWorkspace()

        scrollToBlock(WorkspaceContentType.TABLE)
        composeRule.onNodeWithTag(WorkspaceTestTags.block(WorkspaceContentType.TABLE)).performClick()
        scrollToTag(TableEditorTestTags.SURFACE)

        composeRule.onAllNodesWithTag(TableEditorTestTags.SPAN).assertCountEquals(0)
        composeRule.onNodeWithTag(WorkspaceToolbarTestTags.action(WorkspaceToolbarAction.TABLE_SET_SPAN))
            .performClick()
        composeRule.onNodeWithTag(TableEditorTestTags.SPAN_DIALOG).assertIsDisplayed()

        composeRule.onNodeWithTag(TableEditorTestTags.SPAN_ROWS).performTextReplacement("2")
        composeRule.onNodeWithTag(TableEditorTestTags.SPAN_COLUMNS).performTextReplacement("3")
        composeRule.onNodeWithTag(TableEditorTestTags.SPAN_APPLY).performClick()

        composeRule.onNodeWithTag(TableEditorTestTags.SPAN_DIALOG).assertIsDisplayed()
        composeRule.onNodeWithTag(TableEditorTestTags.SPAN_ERROR).assertIsDisplayed()
        composeRule.onNodeWithTag(TableEditorTestTags.SPAN_COLUMNS)
            .assertTextContains("3")
        composeRule.onNodeWithTag(TableEditorTestTags.SPAN_CANCEL).performClick()
        composeRule.onAllNodesWithTag(TableEditorTestTags.SPAN_DIALOG).assertCountEquals(0)
    }

    @Test
    fun selectingTableThenImageReplacesTheExpandedBlock() {
        setWorkspace()

        scrollToBlock(WorkspaceContentType.TABLE)
        composeRule.onNodeWithTag(WorkspaceTestTags.block(WorkspaceContentType.TABLE)).performClick()
        scrollToTag(TableEditorTestTags.SURFACE)
        composeRule.onNodeWithTag(TableEditorTestTags.SURFACE).assertIsDisplayed()
        composeRule.runOnIdle {
            assertTrue(state.selection is WorkspaceSelection.TableCell)
        }

        scrollToBlock(WorkspaceContentType.IMAGE)
        composeRule.onNodeWithTag(WorkspaceTestTags.block(WorkspaceContentType.IMAGE)).performClick()
        scrollToTag(ImageEditorTestTags.SURFACE)
        composeRule.onNodeWithTag(ImageEditorTestTags.SURFACE).assertIsDisplayed()
        composeRule.onAllNodesWithTag(TableEditorTestTags.SURFACE).assertCountEquals(0)
        composeRule.runOnIdle {
            assertEquals(WorkspaceSelection.Image, state.selection)
        }
    }

    @Test
    fun selectingEquationHostsEquationEditorAndModelSelection() {
        setWorkspace()

        scrollToBlock(WorkspaceContentType.EQUATION)
        composeRule.onNodeWithTag(WorkspaceTestTags.block(WorkspaceContentType.EQUATION)).performClick()
        scrollToTag(EquationEditorTestTags.SURFACE)

        composeRule.onNodeWithTag(EquationEditorTestTags.SURFACE).assertIsDisplayed()
        composeRule.runOnIdle {
            assertEquals(WorkspaceSelection.Equation, state.selection)
        }
    }

    private var state by mutableStateOf(DocumentWorkspaceState())

    private fun setWorkspace() {
        state = DocumentWorkspaceState()
        composeRule.setContent {
            UniversalDocumentStudioTheme(
                themeMode = ThemeMode.LIGHT,
                dynamicColor = false,
            ) {
                DocumentWorkspaceScreen(state = state)
            }
        }
    }

    private fun scrollToBlock(type: WorkspaceContentType) {
        scrollToTag(WorkspaceTestTags.block(type))
    }

    private fun scrollToTag(tag: String) {
        composeRule.onNodeWithTag(WorkspaceTestTags.CANVAS)
            .performScrollToNode(hasTestTag(tag))
    }
}
