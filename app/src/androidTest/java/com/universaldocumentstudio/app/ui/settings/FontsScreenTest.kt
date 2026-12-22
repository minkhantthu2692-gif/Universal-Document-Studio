package com.universaldocumentstudio.app.ui.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universaldocumentstudio.app.domain.fonts.BuiltInPlatformFonts
import com.universaldocumentstudio.app.domain.fonts.FontCoverage
import com.universaldocumentstudio.app.domain.fonts.FontDescriptor
import com.universaldocumentstudio.app.domain.fonts.FontEmbeddingPermission
import com.universaldocumentstudio.app.domain.fonts.FontFormat
import com.universaldocumentstudio.app.domain.fonts.FontLicense
import com.universaldocumentstudio.app.domain.fonts.FontSource
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FontsScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun populatedStateShowsSectionsPreviewMetadataAndDispatchesActions() {
        var importClicks = 0
        var selectedId = ""
        var requestedRemoval = ""
        setFonts(
            state = FontsUiState(
                isLoading = false,
                fonts = BuiltInPlatformFonts.all + IMPORTED_FONT,
                selectedFontId = IMPORTED_FONT.id,
            ),
            actions = FontsActions(
                onImport = { importClicks++ },
                onSelectFont = { selectedId = it },
                onRequestRemove = { requestedRemoval = it },
            ),
        )

        composeRule.onNodeWithTag(FontsTestTags.SCREEN).assertIsDisplayed()
        composeRule.onNodeWithTag(FontsTestTags.BUILT_IN_SECTION).assertExists()
        composeRule.onNodeWithTag(FontsTestTags.IMPORTED_SECTION).assertExists()
        composeRule.onNodeWithTag(FontsTestTags.PREVIEW_PANEL).assertExists()
        composeRule.onNodeWithTag(FontsTestTags.PREVIEW_ENGLISH).assertExists()
        composeRule.onNodeWithTag(FontsTestTags.PREVIEW_MYANMAR).assertExists()
        composeRule.onNodeWithTag(FontsTestTags.LATIN_COVERAGE).assertExists()
        composeRule.onNodeWithTag(FontsTestTags.MYANMAR_COVERAGE).assertExists()
        composeRule.onNodeWithTag(FontsTestTags.EMBEDDING).assertExists()
        composeRule.onNodeWithTag(FontsTestTags.font(BuiltInPlatformFonts.SANS_SERIF_ID))
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(FontsTestTags.IMPORT).performScrollTo().performClick()
        composeRule.onNodeWithTag(FontsTestTags.remove(IMPORTED_FONT.id))
            .performScrollTo()
            .performClick()

        assertEquals(1, importClicks)
        assertEquals(BuiltInPlatformFonts.SANS_SERIF_ID, selectedId)
        assertEquals(IMPORTED_FONT.id, requestedRemoval)
    }

    @Test
    fun removeDialogDispatchesConfirmAndCancel() {
        var confirms = 0
        var cancels = 0
        setFonts(
            state = FontsUiState(
                isLoading = false,
                fonts = BuiltInPlatformFonts.all + IMPORTED_FONT,
                selectedFontId = IMPORTED_FONT.id,
                pendingRemoval = IMPORTED_FONT,
            ),
            actions = FontsActions(
                onConfirmRemove = { confirms++ },
                onDismissRemoveConfirmation = { cancels++ },
            ),
        )

        composeRule.onNodeWithTag(FontsTestTags.REMOVE_DIALOG).assertExists()
        composeRule.onNodeWithTag(FontsTestTags.CONFIRM_REMOVE).performClick()
        composeRule.onNodeWithTag(FontsTestTags.CANCEL_REMOVE).performClick()

        assertEquals(1, confirms)
        assertEquals(1, cancels)
    }

    @Test
    fun loadErrorOffersRetry() {
        var refreshes = 0
        setFonts(
            state = FontsUiState(isLoading = false, loadFailed = true),
            actions = FontsActions(onRefresh = { refreshes++ }),
        )

        composeRule.onNodeWithTag(FontsTestTags.LOAD_ERROR).assertExists()
        composeRule.onNodeWithTag(FontsTestTags.RETRY).performClick()

        assertEquals(1, refreshes)
    }

    @Test
    fun systemUnavailableAndSkippedFilesShowHonestWarnings() {
        setFonts(
            state = FontsUiState(
                isLoading = false,
                fonts = BuiltInPlatformFonts.all,
                systemFontsAvailable = false,
                skippedImportedFiles = 2,
            ),
            actions = FontsActions(),
        )

        composeRule.onNodeWithTag(FontsTestTags.SYSTEM_UNAVAILABLE).assertExists()
        composeRule.onNodeWithTag(FontsTestTags.SKIPPED_WARNING).assertExists()
    }

    @Test
    fun importIsDisabledAtLimit() {
        val imported = (0 until 32).map { index ->
            IMPORTED_FONT.copy(
                id = "imported:${index.toString().padStart(64, '0')}.ttf",
                displayName = "Font $index",
            )
        }
        setFonts(
            state = FontsUiState(
                isLoading = false,
                fonts = BuiltInPlatformFonts.all + imported,
            ),
            actions = FontsActions(),
        )

        composeRule.onNodeWithTag(FontsTestTags.IMPORT_LIMIT).assertExists()
        composeRule.onNodeWithTag(FontsTestTags.IMPORT).assertIsNotEnabled()
    }

    private fun setFonts(
        state: FontsUiState,
        actions: FontsActions,
    ) {
        composeRule.setContent {
            UniversalDocumentStudioTheme {
                FontsScreen(state = state, actions = actions)
            }
        }
    }

    private companion object {
        val IMPORTED_FONT = FontDescriptor(
            id = "imported:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.ttf",
            displayName = "Myanmar UI",
            familyName = "Myanmar UI",
            styleName = "Regular",
            source = FontSource.IMPORTED,
            format = FontFormat.TTF,
            weight = 400,
            italic = false,
            latinCoverage = FontCoverage.SUPPORTED,
            myanmarCoverage = FontCoverage.SUPPORTED,
            license = FontLicense(name = "SIL Open Font License 1.1"),
            embeddingPermission = FontEmbeddingPermission.PERMITTED,
            canRemove = true,
        )
    }
}
