package com.universaldocumentstudio.app.domain.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiRequestPreviewModelsTest {

    @Test
    fun `content scopes report counts and privacy safe summaries`() {
        val selected = AiContentScope(
            kind = AiContentScopeKind.SELECTED_TEXT,
            itemCount = 1,
            textCharacters = 120,
        )
        val fullDocument = AiContentScope(
            kind = AiContentScopeKind.FULL_DOCUMENT,
            itemCount = 4,
            textCharacters = 5_000,
            pageNumbers = listOf(0, 1, 2, 3),
        )
        val image = AiContentScope(
            kind = AiContentScopeKind.IMAGE,
            itemCount = 1,
            imageCount = 2,
            imageBytes = 4_096L,
        )
        val vision = AiContentScope(
            kind = AiContentScopeKind.VISION_CONTENT,
            itemCount = 1,
            textCharacters = 20,
            imageCount = 1,
            imageBytes = 1_024L,
            pageNumbers = listOf(2),
        )

        assertEquals(
            "SELECTED_TEXT: items=1, characters=120",
            selected.summary().format(),
        )
        assertTrue(selected.includesDocumentText)
        assertFalse(selected.includesImageContent)
        assertFalse(selected.isPrivacySensitive)

        assertEquals(
            "FULL_DOCUMENT: items=4, characters=5000, pages=0,1,2,3 [privacy-sensitive]",
            fullDocument.summary().format(),
        )
        assertTrue(fullDocument.summary().privacySensitive)

        assertEquals("IMAGE: items=1, images=2, imageBytes=4096 [privacy-sensitive]", image.summary().format())
        assertTrue(image.includesImageContent)
        assertFalse(image.includesDocumentText)

        assertEquals(
            "VISION_CONTENT: items=1, characters=20, images=1, imageBytes=1024, pages=2 [privacy-sensitive]",
            vision.summary().format(),
        )
        assertTrue(vision.includesDocumentText)
        assertTrue(vision.includesImageContent)

        val invalidSelections = listOf(
            { AiContentScope(AiContentScopeKind.SELECTED_TEXT, itemCount = 0, textCharacters = 10) },
            { AiContentScope(AiContentScopeKind.SELECTED_TEXT, itemCount = 1) },
            { AiContentScope(AiContentScopeKind.IMAGE, itemCount = 1) },
            {
                AiContentScope(
                    AiContentScopeKind.IMAGE,
                    itemCount = 1,
                    imageBytes = 100L,
                )
            },
            {
                AiContentScope(
                    AiContentScopeKind.SELECTED_TEXT,
                    itemCount = 1,
                    textCharacters = 10,
                    imageCount = 1,
                )
            },
            {
                AiContentScope(
                    AiContentScopeKind.CURRENT_PAGE,
                    itemCount = 1,
                    textCharacters = 10,
                    pageNumbers = listOf(2, 0),
                )
            },
            {
                AiContentScope(
                    AiContentScopeKind.CURRENT_PAGE,
                    itemCount = 1,
                    textCharacters = 10,
                    pageNumbers = listOf(1, 1),
                )
            },
            {
                AiContentScope(
                    AiContentScopeKind.CURRENT_PAGE,
                    itemCount = 1,
                    textCharacters = 10,
                    pageNumbers = listOf(-1),
                )
            },
            {
                AiContentScope(
                    AiContentScopeKind.SELECTED_TEXT,
                    itemCount = 1,
                    textCharacters = AiContentScope.MAX_TEXT_CHARACTERS + 1,
                )
            },
        )
        invalidSelections.forEach { create ->
            assertTrue(runCatching { create() }.exceptionOrNull() is IllegalArgumentException)
        }
    }

    @Test
    fun `context estimator returns character heuristic or explicit unknown`() {
        val textOnly = AiContextEstimator.estimate(
            scopes = listOf(
                AiContentScope(
                    kind = AiContentScopeKind.SELECTED_TEXT,
                    itemCount = 1,
                    textCharacters = 800,
                ),
            ),
            promptCharacters = 1,
        )
        assertEquals(
            AiContextEstimate.CharacterBased(
                textCharacters = 801,
                estimatedTextTokens = 201,
                imageCount = 0,
                imageContentUnestimated = false,
            ),
            textOnly,
        )
        assertEquals(
            AiContextEstimateMethod.CHARACTER_HEURISTIC,
            (textOnly as AiContextEstimate.CharacterBased).method,
        )

        val imageOnly = AiContextEstimator.estimate(
            scopes = listOf(
                AiContentScope(
                    kind = AiContentScopeKind.IMAGE,
                    itemCount = 1,
                    imageCount = 2,
                    imageBytes = 1_000L,
                ),
            ),
            promptCharacters = 0,
        )
        assertEquals(AiContextEstimate.Unknown, imageOnly)

        val textAndImage = AiContextEstimator.estimate(
            scopes = listOf(
                AiContentScope(
                    kind = AiContentScopeKind.SELECTED_TEXT,
                    itemCount = 1,
                    textCharacters = 400,
                ),
                AiContentScope(
                    kind = AiContentScopeKind.IMAGE,
                    itemCount = 1,
                    imageCount = 1,
                    imageBytes = 2_048L,
                ),
            ),
            promptCharacters = 0,
        )
        assertEquals(
            AiContextEstimate.CharacterBased(
                textCharacters = 400,
                estimatedTextTokens = 100,
                imageCount = 1,
                imageContentUnestimated = true,
            ),
            textAndImage,
        )

        assertTrue(
            runCatching {
                AiContextEstimator.estimate(
                    scopes = emptyList(),
                    promptCharacters = AiRequestPreview.MAX_TOTAL_TEXT_CHARACTERS + 1,
                )
            }.exceptionOrNull() is IllegalArgumentException,
        )
        assertTrue(
            runCatching {
                AiContextEstimate.CharacterBased(
                    textCharacters = 10,
                    estimatedTextTokens = 3,
                    imageCount = 0,
                    imageContentUnestimated = true,
                )
            }.exceptionOrNull() is IllegalArgumentException,
        )
    }

    @Test
    fun `context preflight reports known limits and explicit unknown states`() {
        val textEstimate = AiContextEstimate.CharacterBased(
            textCharacters = 400,
            estimatedTextTokens = 100,
            imageCount = 0,
            imageContentUnestimated = false,
        )
        val imageEstimate = AiContextEstimate.CharacterBased(
            textCharacters = 400,
            estimatedTextTokens = 100,
            imageCount = 1,
            imageContentUnestimated = true,
        )
        val hugeTextEstimate = AiContextEstimate.CharacterBased(
            textCharacters = 1_000,
            estimatedTextTokens = 250,
            imageCount = 1,
            imageContentUnestimated = true,
        )

        assertEquals(
            AiContextCheck.WithinLimit(100, 100),
            AiContextPreflight.check(textEstimate, AiContextLimit.Known(100)),
        )
        assertEquals(
            AiContextCheck.ExceedsLimit(100, 99),
            AiContextPreflight.check(textEstimate, AiContextLimit.Known(99)),
        )
        assertEquals(
            AiContextCheck.NotChecked(AiContextCheckUnknownReason.ESTIMATE_UNKNOWN),
            AiContextPreflight.check(AiContextEstimate.Unknown, AiContextLimit.Known(100)),
        )
        assertEquals(
            AiContextCheck.NotChecked(AiContextCheckUnknownReason.CONTEXT_LIMIT_UNKNOWN),
            AiContextPreflight.check(textEstimate, AiContextLimit.Unknown),
        )
        assertEquals(
            AiContextCheck.NotChecked(AiContextCheckUnknownReason.BOTH_UNKNOWN),
            AiContextPreflight.check(AiContextEstimate.Unknown, AiContextLimit.Unknown),
        )
        assertEquals(
            AiContextCheck.NotChecked(AiContextCheckUnknownReason.IMAGE_CONTENT_UNESTIMATED),
            AiContextPreflight.check(imageEstimate, AiContextLimit.Known(1_000)),
        )
        assertEquals(
            AiContextCheck.ExceedsLimit(250, 200),
            AiContextPreflight.check(hugeTextEstimate, AiContextLimit.Known(200)),
        )

        assertTrue(
            runCatching { AiContextLimit.Known(0) }.exceptionOrNull() is IllegalArgumentException,
        )
        assertTrue(
            runCatching {
                AiContextLimit.Known(AiContextLimit.Known.MAX_INPUT_TOKENS + 1)
            }.exceptionOrNull() is IllegalArgumentException,
        )
    }

    @Test
    fun `preview builder produces scope summaries confirmation reasons and max output`() {
        val smallRequest = request(
            scopes = listOf(
                AiContentScope(
                    kind = AiContentScopeKind.SELECTED_TEXT,
                    itemCount = 1,
                    textCharacters = 100,
                ),
            ),
            promptCharacters = 20,
        )
        val small = built(AiRequestPreviewBuilder.build(smallRequest, AiUsageGuardrailSettings()))
        assertEquals(AiTaskKind.REWRITE, small.taskKind)
        assertEquals("openai", small.providerId.value)
        assertEquals("gpt-4o", small.modelId.value)
        assertEquals("cred-1", small.credentialId.value)
        assertEquals("My key", small.credentialLabel)
        assertEquals(2_048, small.maxOutputTokens)
        assertEquals(120L, small.totalTextCharacters)
        assertEquals(0, small.totalImageCount)
        assertFalse(small.requiresConfirmation)
        assertTrue(small.confirmationReasons.isEmpty())
        assertEquals(
            AiContextEstimate.CharacterBased(120, 30, 0, false),
            small.contextEstimate,
        )
        assertEquals(
            AiContextCheck.NotChecked(AiContextCheckUnknownReason.CONTEXT_LIMIT_UNKNOWN),
            small.contextCheck,
        )
        assertEquals(
            "SELECTED_TEXT: items=1, characters=100",
            small.formattedScopeSummary(),
        )
        assertFalse(small.toString().contains("My key"))
        assertFalse(small.toString().contains("secret", ignoreCase = true))

        val fullDocument = built(
            AiRequestPreviewBuilder.build(
                request(
                    scopes = listOf(
                        AiContentScope(
                            kind = AiContentScopeKind.FULL_DOCUMENT,
                            itemCount = 4,
                            textCharacters = 5_000,
                            pageNumbers = listOf(0, 1, 2, 3),
                        ),
                    ),
                    contextLimit = AiContextLimit.Known(10_000),
                ),
                AiUsageGuardrailSettings(),
            ),
        )
        assertTrue(fullDocument.includesFullDocument)
        assertTrue(fullDocument.requiresConfirmation)
        assertEquals(
            setOf(AiConfirmationReason.FULL_DOCUMENT_SCOPE),
            fullDocument.confirmationReasons,
        )
        assertEquals(
            AiContextCheck.WithinLimit(1_250, 10_000),
            fullDocument.contextCheck,
        )

        val image = built(
            AiRequestPreviewBuilder.build(
                request(
                    scopes = listOf(
                        AiContentScope(
                            kind = AiContentScopeKind.IMAGE,
                            itemCount = 1,
                            imageCount = 1,
                            imageBytes = 4_096L,
                        ),
                    ),
                ),
                AiUsageGuardrailSettings(),
            ),
        )
        assertTrue(image.includesImageContent)
        assertEquals(1, image.totalImageCount)
        assertEquals(4_096L, image.totalImageBytes)
        assertEquals(AiContextEstimate.Unknown, image.contextEstimate)
        assertEquals(
            AiContextCheck.NotChecked(AiContextCheckUnknownReason.BOTH_UNKNOWN),
            image.contextCheck,
        )
        assertEquals(
            setOf(AiConfirmationReason.IMAGE_OR_VISION_CONTENT),
            image.confirmationReasons,
        )

        val imageWithText = built(
            AiRequestPreviewBuilder.build(
                request(
                    scopes = listOf(
                        AiContentScope(
                            kind = AiContentScopeKind.SELECTED_TEXT,
                            itemCount = 1,
                            textCharacters = 400,
                        ),
                        AiContentScope(
                            kind = AiContentScopeKind.VISION_CONTENT,
                            itemCount = 1,
                            imageCount = 1,
                            imageBytes = 512L,
                        ),
                    ),
                    contextLimit = AiContextLimit.Known(1_000),
                ),
                AiUsageGuardrailSettings(),
            ),
        )
        assertEquals(
            AiContextCheck.NotChecked(AiContextCheckUnknownReason.IMAGE_CONTENT_UNESTIMATED),
            imageWithText.contextCheck,
        )
        assertEquals(
            setOf(AiConfirmationReason.IMAGE_OR_VISION_CONTENT),
            imageWithText.confirmationReasons,
        )
        assertEquals(
            listOf(AiContentScopeKind.SELECTED_TEXT, AiContentScopeKind.VISION_CONTENT),
            imageWithText.scopes.map { it.kind },
        )
    }

    @Test
    fun `large context and large output require confirmation`() {
        val largeContext = built(
            AiRequestPreviewBuilder.build(
                request(
                    scopes = listOf(
                        AiContentScope(
                            kind = AiContentScopeKind.SELECTED_TEXT,
                            itemCount = 1,
                            textCharacters = 128_000,
                        ),
                    ),
                ),
                AiUsageGuardrailSettings(),
            ),
        )
        assertTrue(AiConfirmationReason.LARGE_CONTEXT in largeContext.confirmationReasons)

        val nearLargeContext = built(
            AiRequestPreviewBuilder.build(
                request(
                    scopes = listOf(
                        AiContentScope(
                            kind = AiContentScopeKind.SELECTED_TEXT,
                            itemCount = 1,
                            textCharacters = 120_000,
                        ),
                    ),
                ),
                AiUsageGuardrailSettings(),
            ),
        )
        assertFalse(AiConfirmationReason.LARGE_CONTEXT in nearLargeContext.confirmationReasons)

        val largeOutputSettings = AiUsageGuardrailSettings(maxOutputTokens = 10_000)
        val largeOutput = built(
            AiRequestPreviewBuilder.build(
                request(
                    scopes = listOf(
                        AiContentScope(
                            kind = AiContentScopeKind.SELECTED_TEXT,
                            itemCount = 1,
                            textCharacters = 10,
                        ),
                    ),
                ),
                largeOutputSettings,
            ),
        )
        assertEquals(10_000, largeOutput.maxOutputTokens)
        assertEquals(
            setOf(AiConfirmationReason.LARGE_OUTPUT),
            largeOutput.confirmationReasons,
        )

        val smallerRequestedOutput = built(
            AiRequestPreviewBuilder.build(
                request(
                    scopes = listOf(
                        AiContentScope(
                            kind = AiContentScopeKind.SELECTED_TEXT,
                            itemCount = 1,
                            textCharacters = 10,
                        ),
                    ),
                    requestedOutputTokens = 2_048,
                ),
                largeOutputSettings,
            ),
        )
        assertEquals(2_048, smallerRequestedOutput.maxOutputTokens)
        assertTrue(smallerRequestedOutput.confirmationReasons.isEmpty())

        val exceeded = AiRequestPreviewBuilder.build(
            request(
                scopes = listOf(
                    AiContentScope(
                        kind = AiContentScopeKind.SELECTED_TEXT,
                        itemCount = 1,
                        textCharacters = 10,
                    ),
                ),
                requestedOutputTokens = 4_096,
            ),
            AiUsageGuardrailSettings(maxOutputTokens = 2_048),
        )
        assertTrue(exceeded is AiRequestPreviewResult.Failed)
        assertEquals(
            AiPreviewFailureReason.OUTPUT_TOKEN_LIMIT_EXCEEDED,
            (exceeded as AiRequestPreviewResult.Failed).reason,
        )
    }

    @Test
    fun `maximum output token bounds are enforced`() {
        assertEquals(2_048, AiUsageGuardrailSettings().maxOutputTokens)
        assertEquals(
            1,
            AiUsageGuardrailSettings(maxOutputTokens = 1).maxOutputTokens,
        )
        assertEquals(
            AiUsageGuardrailSettings.MAX_OUTPUT_TOKENS,
            AiUsageGuardrailSettings(maxOutputTokens = AiUsageGuardrailSettings.MAX_OUTPUT_TOKENS)
                .maxOutputTokens,
        )
        listOf(0, -1, AiUsageGuardrailSettings.MAX_OUTPUT_TOKENS + 1).forEach { invalid ->
            assertTrue(
                "Expected rejection for $invalid",
                runCatching { AiUsageGuardrailSettings(maxOutputTokens = invalid) }
                    .exceptionOrNull() is IllegalArgumentException,
            )
        }
        listOf(0, -1, AiUsageGuardrailSettings.MAX_REQUEST_BUDGET + 1).forEach { invalid ->
            assertTrue(
                runCatching { AiUsageGuardrailSettings(sessionRequestBudget = invalid) }
                    .exceptionOrNull() is IllegalArgumentException,
            )
            assertTrue(
                runCatching { AiUsageGuardrailSettings(dailyRequestBudget = invalid) }
                    .exceptionOrNull() is IllegalArgumentException,
            )
        }
        assertTrue(
            runCatching {
                request(
                    scopes = listOf(
                        AiContentScope(
                            kind = AiContentScopeKind.SELECTED_TEXT,
                            itemCount = 1,
                            textCharacters = 10,
                        ),
                    ),
                    requestedOutputTokens = 0,
                )
            }.exceptionOrNull() is IllegalArgumentException,
        )
        assertTrue(
            runCatching {
                request(
                    scopes = listOf(
                        AiContentScope(
                            kind = AiContentScopeKind.SELECTED_TEXT,
                            itemCount = 1,
                            textCharacters = 10,
                        ),
                    ),
                    requestedOutputTokens = AiGenerationParameters.MAX_OUTPUT_TOKENS + 1,
                )
            }.exceptionOrNull() is IllegalArgumentException,
        )
    }

    @Test
    fun `preview builder rejects empty duplicate and oversized content`() {
        val empty = AiRequestPreviewBuilder.build(
            request(scopes = emptyList()),
            AiUsageGuardrailSettings(),
        )
        assertTrue(empty is AiRequestPreviewResult.Failed)
        assertEquals(
            AiPreviewFailureReason.NO_CONTENT_SCOPE,
            (empty as AiRequestPreviewResult.Failed).reason,
        )

        val duplicate = AiRequestPreviewBuilder.build(
            request(
                scopes = listOf(
                    AiContentScope(
                        AiContentScopeKind.SELECTED_TEXT,
                        itemCount = 1,
                        textCharacters = 10,
                    ),
                    AiContentScope(
                        AiContentScopeKind.SELECTED_TEXT,
                        itemCount = 1,
                        textCharacters = 20,
                    ),
                ),
            ),
            AiUsageGuardrailSettings(),
        )
        assertTrue(duplicate is AiRequestPreviewResult.Failed)
        assertEquals(
            AiPreviewFailureReason.DUPLICATE_SCOPE_KIND,
            (duplicate as AiRequestPreviewResult.Failed).reason,
        )

        val repeated = (1..AiRequestPreview.MAX_SCOPES + 1).map {
            AiContentScope(
                AiContentScopeKind.SELECTED_TEXT,
                itemCount = 1,
                textCharacters = 10,
            )
        }
        val tooManyScopes = AiRequestPreviewBuilder.build(
            request(scopes = repeated),
            AiUsageGuardrailSettings(),
        )
        assertTrue(tooManyScopes is AiRequestPreviewResult.Failed)
        assertEquals(
            AiPreviewFailureReason.SCOPE_LIMIT_EXCEEDED,
            (tooManyScopes as AiRequestPreviewResult.Failed).reason,
        )

        val tooLarge = AiRequestPreviewBuilder.build(
            request(
                scopes = listOf(
                    AiContentScope(
                        AiContentScopeKind.SELECTED_TEXT,
                        itemCount = 1,
                        textCharacters = 4_500_000,
                    ),
                    AiContentScope(
                        AiContentScopeKind.CURRENT_PAGE,
                        itemCount = 1,
                        textCharacters = 4_500_000,
                    ),
                ),
            ),
            AiUsageGuardrailSettings(),
        )
        assertTrue(tooLarge is AiRequestPreviewResult.Failed)
        assertEquals(
            AiPreviewFailureReason.CONTENT_TOO_LARGE,
            (tooLarge as AiRequestPreviewResult.Failed).reason,
        )
    }

    private fun built(result: AiRequestPreviewResult): AiRequestPreview {
        assertTrue("Expected built preview but was $result", result is AiRequestPreviewResult.Built)
        return (result as AiRequestPreviewResult.Built).preview
    }

    private fun request(
        scopes: List<AiContentScope>,
        promptCharacters: Int = 0,
        contextLimit: AiContextLimit = AiContextLimit.Unknown,
        requestedOutputTokens: Int? = null,
    ) = AiRequestPreviewRequest(
        taskKind = AiTaskKind.REWRITE,
        providerId = AiProviderId("openai"),
        modelId = AiModelId("gpt-4o"),
        credentialId = ApiKeyCredentialId("cred-1"),
        credentialLabel = "My key",
        scopes = scopes,
        promptCharacters = promptCharacters,
        contextLimit = contextLimit,
        requestedOutputTokens = requestedOutputTokens,
    )
}
