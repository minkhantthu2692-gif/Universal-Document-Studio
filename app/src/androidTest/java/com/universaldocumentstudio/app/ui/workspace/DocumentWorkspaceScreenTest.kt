package com.universaldocumentstudio.app.ui.workspace

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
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

        composeRule.onNodeWithTag(WorkspaceTestTags.block(WorkspaceContentType.TEXT))
            .assertIsDisplayed()
            .performClick()

        composeRule.onNodeWithTag(RichTextEditorTestTags.EDITOR).assertIsDisplayed()
        composeRule.onNodeWithTag(WorkspaceTestTags.CLEAR_SELECTION).assertIsDisplayed()
        composeRule.runOnIdle {
            assertTrue(state.selection is WorkspaceSelection.Text)
        }

        composeRule.onNodeWithTag(WorkspaceTestTags.CLEAR_SELECTION).performClick()

        composeRule.onAllNodesWithTag(RichTextEditorTestTags.EDITOR).assertCountEquals(0)
        composeRule.onAllNodesWithTag(WorkspaceTestTags.CLEAR_SELECTION).assertCountEquals(0)
        composeRule.runOnIdle {
            assertEquals(WorkspaceSelection.None, state.selection)
        }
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
