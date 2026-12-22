package com.universaldocumentstudio.app.ui.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsOverviewScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun overviewListsCategorizedBackedSettingsSectionsAndOpensThem() {
        var appearanceClicks = 0
        var aiClicks = 0
        var storageClicks = 0
        var cacheClicks = 0
        var backupClicks = 0
        var fontsClicks = 0
        var languageClicks = 0
        composeRule.setContent {
            UniversalDocumentStudioTheme {
                SettingsOverviewScreen(
                    actions = SettingsOverviewActions(
                        onOpenAppearance = { appearanceClicks++ },
                        onOpenAiProviders = { aiClicks++ },
                        onOpenStorageFiles = { storageClicks++ },
                        onOpenCacheManagement = { cacheClicks++ },
                        onOpenBackupRestore = { backupClicks++ },
                        onOpenFonts = { fontsClicks++ },
                        onOpenLanguage = { languageClicks++ },
                    ),
                )
            }
        }

        composeRule.onNodeWithTag(SettingsOverviewTestTags.SCREEN).assertIsDisplayed()
        composeRule.onNodeWithTag(SettingsOverviewTestTags.CONTENT_HEADING).assertIsDisplayed()
        composeRule.onNodeWithTag(SettingsOverviewTestTags.PERSONALIZATION_HEADING)
            .assertIsDisplayed()
        composeRule.onNodeWithTag(SettingsOverviewTestTags.AI_HEADING).assertIsDisplayed()
        composeRule.onNodeWithTag(SettingsOverviewTestTags.DATA_HEADING).assertIsDisplayed()
        composeRule.onNodeWithTag(SettingsOverviewTestTags.APPEARANCE).performClick()
        composeRule.onNodeWithTag(SettingsOverviewTestTags.LANGUAGE).performClick()
        composeRule.onNodeWithTag(SettingsOverviewTestTags.AI_PROVIDERS).performClick()
        composeRule.onNodeWithTag(SettingsOverviewTestTags.STORAGE_FILES).performClick()
        composeRule.onNodeWithTag(SettingsOverviewTestTags.CACHE_MANAGEMENT).performClick()
        composeRule.onNodeWithTag(SettingsOverviewTestTags.BACKUP_RESTORE).performClick()
        composeRule.onNodeWithTag(SettingsOverviewTestTags.FONTS).performClick()

        assertEquals(1, appearanceClicks)
        assertEquals(1, aiClicks)
        assertEquals(1, storageClicks)
        assertEquals(1, cacheClicks)
        assertEquals(1, backupClicks)
        assertEquals(1, fontsClicks)
        assertEquals(1, languageClicks)
    }
}
