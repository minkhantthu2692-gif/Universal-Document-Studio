package com.universaldocumentstudio.app.ui.settings.ai

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.domain.ai.AiCapability
import com.universaldocumentstudio.app.domain.ai.AiSelectionSource
import com.universaldocumentstudio.app.domain.ai.AiTaskKind
import com.universaldocumentstudio.app.domain.ai.AiUsageGuardrailSettings
import com.universaldocumentstudio.app.domain.ai.ApiKeyHealthStatus
import com.universaldocumentstudio.app.ui.theme.ShapeProfile
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

@PreviewTest
@Preview(
    name = "ai settings no providers light",
    showBackground = true,
    widthDp = 412,
    heightDp = 1500,
)
@Composable
fun AiSettingsNoProvidersLightPreview() {
    AiSettingsPreviewFrame(
        themeMode = ThemeMode.LIGHT,
        state = AiProvidersSettingsUiState(
            routing = AiRoutingUiState(isLoading = false),
            guardrails = AiGuardrailsUiState(
                isLoading = false,
                saved = AiUsageGuardrailSettings(),
                maxOutputTokensInput =
                    AiUsageGuardrailSettings.DEFAULT_MAX_OUTPUT_TOKENS.toString(),
            ),
        ),
    )
}

@PreviewTest
@Preview(
    name = "ai settings configured dark",
    showBackground = true,
    widthDp = 412,
    heightDp = 3600,
)
@Composable
fun AiSettingsConfiguredDarkPreview() {
    val provider = AiProviderSettingsInfo(
        providerId = "sample",
        displayName = "Sample provider",
        capabilities = listOf(AiCapability.TEXT, AiCapability.VISION),
        supportsModelDiscovery = true,
    )
    val workKey = AiKeySettingsInfo(
        credentialId = "cred-work",
        providerId = "sample",
        label = "Work key",
        selectedAsDefault = true,
        healthStatus = ApiKeyHealthStatus.UNKNOWN,
        lastTestedAtEpochMillis = null,
    )
    val personalKey = AiKeySettingsInfo(
        credentialId = "cred-personal",
        providerId = "sample",
        label = "Personal key",
        selectedAsDefault = false,
        healthStatus = ApiKeyHealthStatus.VALID,
        lastTestedAtEpochMillis = 1_700_000_000_000L,
    )
    val selection = AiSelectionUi(
        providerId = "sample",
        modelId = "sample-large",
        credentialId = "cred-work",
    )
    val state = AiProvidersSettingsUiState(
        providers = listOf(provider),
        selectedProviderId = "sample",
        keys = listOf(workKey, personalKey),
        catalog = AiCatalogUiState(
            providerId = "sample",
            models = listOf(
                AiCatalogModelInfo(
                    modelId = "sample-large",
                    displayName = "Sample Large",
                    capabilities = listOf(AiCapability.TEXT, AiCapability.VISION),
                    isUserEntered = false,
                ),
                AiCatalogModelInfo(
                    modelId = "custom-model",
                    displayName = null,
                    capabilities = null,
                    isUserEntered = true,
                ),
            ),
            fetchedAtEpochMillis = 1_700_000_000_000L,
            expiresAtEpochMillis = 1_700_086_400_000L,
            expired = false,
        ),
        routing = AiRoutingUiState(
            isLoading = false,
            globalDefault = selection,
            taskRoutes = AiTaskKind.entries.associateWith { kind ->
                if (kind == AiTaskKind.TRANSLATION) {
                    AiTaskRouteUiState.Resolved(
                        selection = selection.copy(credentialId = "cred-personal"),
                        source = AiSelectionSource.TASK_OVERRIDE,
                        credentialLabel = "Personal key",
                    )
                } else {
                    AiTaskRouteUiState.Resolved(
                        selection = selection,
                        source = AiSelectionSource.GLOBAL_DEFAULT,
                        credentialLabel = "Work key",
                    )
                }
            },
            draft = AiRouteDraftUi(
                credentialId = "cred-work",
                modelId = "sample-large",
                target = AiRouteTarget.GlobalDefault,
            ),
        ),
        guardrails = AiGuardrailsUiState(
            isLoading = false,
            saved = AiUsageGuardrailSettings(
                maxOutputTokens = 4096,
                sessionRequestBudget = 50,
                dailyRequestBudget = 200,
            ),
            maxOutputTokensInput = "4096",
            sessionBudgetInput = "50",
            dailyBudgetInput = "200",
        ),
    )
    AiSettingsPreviewFrame(themeMode = ThemeMode.DARK, state = state)
}

@Composable
private fun AiSettingsPreviewFrame(
    themeMode: ThemeMode,
    state: AiProvidersSettingsUiState,
) {
    UniversalDocumentStudioTheme(
        themeMode = themeMode,
        dynamicColor = false,
        shapeProfile = ShapeProfile.ROUNDED,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            AiProvidersSettingsScreen(
                state = state,
                actions = AiProvidersSettingsActions(),
            )
        }
    }
}
