package com.universaldocumentstudio.app.ui.settings.ai

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universaldocumentstudio.app.domain.ai.AiCapability
import com.universaldocumentstudio.app.domain.ai.AiUsageGuardrailSettings
import com.universaldocumentstudio.app.domain.ai.ApiKeyHealthStatus
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AiProvidersSettingsScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun noProvidersShowsHonestEmptyStateAndLimitsRemainEditable() {
        var saveGuardrailsClicks = 0
        composeRule.setContent {
            UniversalDocumentStudioTheme {
                AiProvidersSettingsScreen(
                    state = AiProvidersSettingsUiState(
                        guardrails = AiGuardrailsUiState(
                            isLoading = false,
                            saved = AiUsageGuardrailSettings(),
                            maxOutputTokensInput = "2048",
                        ),
                    ),
                    actions = AiProvidersSettingsActions(
                        onSaveGuardrails = { saveGuardrailsClicks++ },
                    ),
                )
            }
        }

        composeRule.onNodeWithTag(AiProvidersSettingsTestTags.PROVIDERS_EMPTY)
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(AiProvidersSettingsTestTags.LIMITS_SAVE)
            .performScrollTo().assertIsEnabled().performClick()
        assertEquals(1, saveGuardrailsClicks)
    }

    @Test
    fun configuredProviderCallsKeyModelAndRoutingActions() {
        var savedLabel: String? = null
        var savedSecret: String? = null
        var refreshClicks = 0
        var addedModel: String? = null
        var saveRouteClicks = 0
        val state = AiProvidersSettingsUiState(
            providers = listOf(
                AiProviderSettingsInfo(
                    providerId = "acme",
                    displayName = "Acme AI",
                    capabilities = listOf(AiCapability.TEXT),
                    supportsModelDiscovery = true,
                ),
            ),
            selectedProviderId = "acme",
            keys = listOf(
                AiKeySettingsInfo(
                    credentialId = "cred-1",
                    providerId = "acme",
                    label = "Work",
                    selectedAsDefault = true,
                    healthStatus = ApiKeyHealthStatus.UNKNOWN,
                    lastTestedAtEpochMillis = null,
                ),
            ),
            catalog = AiCatalogUiState(
                providerId = "acme",
                models = listOf(
                    AiCatalogModelInfo(
                        modelId = "acme-model",
                        displayName = "Acme Model",
                        capabilities = listOf(AiCapability.TEXT),
                        isUserEntered = false,
                    ),
                ),
            ),
            routing = AiRoutingUiState(
                isLoading = false,
                draft = AiRouteDraftUi(
                    credentialId = "cred-1",
                    modelId = "acme-model",
                ),
            ),
            guardrails = AiGuardrailsUiState(isLoading = false),
        )
        composeRule.setContent {
            UniversalDocumentStudioTheme {
                AiProvidersSettingsScreen(
                    state = state,
                    actions = AiProvidersSettingsActions(
                        onSaveKey = { label, secret ->
                            savedLabel = label
                            savedSecret = secret
                        },
                        onRefreshModels = { refreshClicks++ },
                        onAddModel = { addedModel = it },
                        onSaveRoute = { saveRouteClicks++ },
                    ),
                )
            }
        }

        composeRule.onNodeWithTag(AiProvidersSettingsTestTags.ADD_KEY)
            .performScrollTo().performClick()
        composeRule.onNodeWithTag(AiProvidersSettingsTestTags.KEY_LABEL_FIELD)
            .performScrollTo().performTextInput("New key")
        composeRule.onNodeWithTag(AiProvidersSettingsTestTags.KEY_SECRET_FIELD)
            .performScrollTo().performTextInput("sk-test-0123456789abcdef")
        composeRule.onNodeWithTag(AiProvidersSettingsTestTags.KEY_SAVE)
            .performScrollTo().performClick()

        assertEquals("New key", savedLabel)
        assertEquals("sk-test-0123456789abcdef", savedSecret)

        composeRule.onNodeWithTag(AiProvidersSettingsTestTags.MODELS_REFRESH)
            .performScrollTo().assertIsEnabled().performClick()
        assertEquals(1, refreshClicks)

        composeRule.onNodeWithTag(AiProvidersSettingsTestTags.MODEL_ADD_FIELD)
            .performScrollTo().performTextInput("manual-model")
        composeRule.onNodeWithTag(AiProvidersSettingsTestTags.MODEL_ADD_BUTTON)
            .performScrollTo().performClick()
        assertEquals("manual-model", addedModel)

        composeRule.onNodeWithTag(AiProvidersSettingsTestTags.ROUTE_SAVE)
            .performScrollTo().assertIsEnabled().performClick()
        assertEquals(1, saveRouteClicks)
    }
}
