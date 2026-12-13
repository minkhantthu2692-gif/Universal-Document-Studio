package com.universaldocumentstudio.app.spike.text

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universaldocumentstudio.app.ui.spike.richtext.RichTextSpikeTestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented probe for the debug-only rich text spike (P0.9).
 *
 * The assertions rely on the default English test locale. The probe existed at commit time but could
 * not be executed because no Android device or emulator was attached; see the P0.9 spike document.
 */
@RunWith(AndroidJUnit4::class)
class RichTextSpikeProbeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<RichTextSpikeActivity>()

    private val myanmar = "\u1019\u103C\u1014\u103A\u1019\u102C" // မြန်မာ

    @Test
    fun editorCountsMyanmarGraphemeClusters() {
        composeRule.onNodeWithTag(RichTextSpikeTestTags.CLEAR).performClick()
        composeRule.onNodeWithTag(RichTextSpikeTestTags.EDITOR).performTextInput(myanmar)

        composeRule.onNodeWithText("clusters 3", substring = true).assertExists()
    }

    @Test
    fun boldChipAppliesAcrossASnappedClusterSelection() {
        composeRule.onNodeWithTag(RichTextSpikeTestTags.CLEAR).performClick()
        composeRule.onNodeWithTag(RichTextSpikeTestTags.EDITOR).performTextInput(myanmar)
        composeRule.onNodeWithTag(RichTextSpikeTestTags.EDITOR)
            .performTextInputSelection(TextRange(1, 3))

        composeRule.onNodeWithTag(RichTextSpikeTestTags.BOLD).performClick()
        composeRule.onNodeWithTag(RichTextSpikeTestTags.BOLD).assertIsSelected()

        composeRule.onNodeWithTag(RichTextSpikeTestTags.BOLD).performClick()
        composeRule.onNodeWithTag(RichTextSpikeTestTags.BOLD).assertIsNotSelected()
    }

    @Test
    fun undoDisablesWhenHistoryIsExhaustedAndEnablesRedo() {
        composeRule.onNodeWithTag(RichTextSpikeTestTags.CLEAR).performClick()
        composeRule.onNodeWithTag(RichTextSpikeTestTags.EDITOR).performTextInput("A")

        composeRule.onNodeWithTag(RichTextSpikeTestTags.UNDO).assertIsEnabled().performClick()

        composeRule.onNodeWithTag(RichTextSpikeTestTags.UNDO).assertIsNotEnabled()
        composeRule.onNodeWithTag(RichTextSpikeTestTags.REDO).assertIsEnabled()
    }
}
