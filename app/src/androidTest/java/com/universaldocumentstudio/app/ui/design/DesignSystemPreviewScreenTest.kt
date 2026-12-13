package com.universaldocumentstudio.app.ui.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universaldocumentstudio.app.ui.theme.ShapeProfile
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DesignSystemPreviewScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun themeModeSelectorUpdatesSelection() {
        setScreen()

        composeRule.onNodeWithTag(DesignSystemTestTags.themeModeOption(ThemeMode.LIGHT))
            .performClick()
            .assertIsSelected()
        composeRule.onNodeWithTag(DesignSystemTestTags.themeModeOption(ThemeMode.DARK))
            .performClick()
            .assertIsSelected()
    }

    @Test
    fun shapeProfileSelectorUpdatesSelection() {
        setScreen()

        composeRule.onNodeWithTag(
            DesignSystemTestTags.shapeProfileOption(ShapeProfile.EXPRESSIVE),
        ).performClick().assertIsSelected()
        composeRule.onNodeWithTag(
            DesignSystemTestTags.shapeProfileOption(ShapeProfile.BALANCED),
        ).performClick().assertIsSelected()
    }

    @Test
    fun dynamicColorSwitchTogglesWhenAvailable() {
        setScreen(dynamicColorAvailable = true, initialDynamicColor = true)

        composeRule.onNodeWithTag(DesignSystemTestTags.DYNAMIC_COLOR_SWITCH)
            .assertIsOn()
            .performClick()
            .assertIsOff()
    }

    @Test
    fun dynamicColorSwitchIsDisabledWhenUnavailable() {
        setScreen(dynamicColorAvailable = false)

        composeRule.onNodeWithTag(DesignSystemTestTags.DYNAMIC_COLOR_SWITCH)
            .assertIsNotEnabled()
    }

    @Test
    fun resetRestoresPreviewDefaults() {
        setScreen()

        composeRule.onNodeWithTag(DesignSystemTestTags.themeModeOption(ThemeMode.DARK))
            .performClick()
        composeRule.onNodeWithTag(
            DesignSystemTestTags.shapeProfileOption(ShapeProfile.EXPRESSIVE),
        ).performClick()
        composeRule.onNodeWithTag(DesignSystemTestTags.DYNAMIC_COLOR_SWITCH).performClick()
        composeRule.onNodeWithTag(DesignSystemTestTags.RESET_BUTTON)
            .performScrollTo()
            .performClick()

        composeRule.onNodeWithTag(DesignSystemTestTags.themeModeOption(ThemeMode.SYSTEM))
            .assertIsSelected()
        composeRule.onNodeWithTag(
            DesignSystemTestTags.shapeProfileOption(ShapeProfile.BALANCED),
        ).assertIsSelected()
        composeRule.onNodeWithTag(DesignSystemTestTags.DYNAMIC_COLOR_SWITCH).assertIsOn()
    }

    @Test
    fun colorRoleAndTypographyTokensAreRendered() {
        setScreen()

        composeRule.onNodeWithText("primary").assertExists()
        composeRule.onNodeWithText("onPrimary").assertExists()
        composeRule.onNodeWithText("Display large").assertExists()
        composeRule.onNodeWithText("Extra large").assertExists()
    }

    private fun setScreen(
        initialThemeMode: ThemeMode = ThemeMode.SYSTEM,
        initialShapeProfile: ShapeProfile = ShapeProfile.BALANCED,
        initialDynamicColor: Boolean = true,
        dynamicColorAvailable: Boolean = true,
    ) {
        composeRule.setContent {
            PreviewStateHost(
                initialThemeMode = initialThemeMode,
                initialShapeProfile = initialShapeProfile,
                initialDynamicColor = initialDynamicColor,
                dynamicColorAvailable = dynamicColorAvailable,
            )
        }
    }
}

@Composable
private fun PreviewStateHost(
    initialThemeMode: ThemeMode,
    initialShapeProfile: ShapeProfile,
    initialDynamicColor: Boolean,
    dynamicColorAvailable: Boolean,
) {
    var themeMode by remember { mutableStateOf(initialThemeMode) }
    var shapeProfile by remember { mutableStateOf(initialShapeProfile) }
    var dynamicColor by remember { mutableStateOf(initialDynamicColor) }

    UniversalDocumentStudioTheme(
        themeMode = themeMode,
        dynamicColor = false,
        shapeProfile = shapeProfile,
    ) {
        DesignSystemPreviewScreen(
            themeMode = themeMode,
            shapeProfile = shapeProfile,
            dynamicColor = dynamicColor,
            dynamicColorAvailable = dynamicColorAvailable,
            onThemeModeChange = { themeMode = it },
            onShapeProfileChange = { shapeProfile = it },
            onDynamicColorChange = { dynamicColor = it },
            onReset = {
                themeMode = ThemeMode.SYSTEM
                shapeProfile = ShapeProfile.BALANCED
                dynamicColor = true
            },
        )
    }
}
