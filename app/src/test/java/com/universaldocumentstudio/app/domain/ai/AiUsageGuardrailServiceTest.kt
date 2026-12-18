package com.universaldocumentstudio.app.domain.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiUsageGuardrailServiceTest {

    @Test
    fun `settings updates reset and no-op writes behave predictably`() = runTest {
        val store = FakeGuardrailStore()
        val service = AiUsageGuardrailService(store)
        val defaults = AiUsageGuardrailSettings()

        assertEquals(
            AiUsageGuardrailStateResult.Loaded(defaults),
            service.settings(),
        )
        val custom = AiUsageGuardrailSettings(
            maxOutputTokens = 4_096,
            sessionRequestBudget = 5,
            dailyRequestBudget = 20,
        )
        assertEquals(
            AiUsageGuardrailUpdateResult.Updated(custom),
            service.updateSettings(custom),
        )
        assertEquals(custom, store.stored)
        assertEquals(1, store.writes)

        assertEquals(
            AiUsageGuardrailUpdateResult.Updated(custom),
            service.updateSettings(custom),
        )
        assertEquals(1, store.writes)

        assertEquals(
            AiUsageGuardrailUpdateResult.Updated(defaults),
            service.resetSettings(),
        )
        assertEquals(defaults, store.stored)
        assertEquals(2, store.writes)
        assertEquals(
            AiUsageGuardrailUpdateResult.Updated(defaults),
            service.resetSettings(),
        )
        assertEquals(2, store.writes)
    }

    @Test
    fun `unreadable storage fails closed and write failures preserve state`() = runTest {
        val unreadable = FakeGuardrailStore(stored = null)
        val unreadableService = AiUsageGuardrailService(unreadable)
        assertTrue(unreadableService.settings() is AiUsageGuardrailStateResult.Failed)
        val custom = AiUsageGuardrailSettings(maxOutputTokens = 4_096)
        assertTrue(unreadableService.updateSettings(custom) is AiUsageGuardrailUpdateResult.Failed)
        assertTrue(unreadableService.resetSettings() is AiUsageGuardrailUpdateResult.Failed)
        assertEquals(0, unreadable.writes)

        val original = AiUsageGuardrailSettings(
            maxOutputTokens = 1_024,
            sessionRequestBudget = 3,
        )
        val failing = FakeGuardrailStore(stored = original, failWrite = true)
        val failingService = AiUsageGuardrailService(failing)
        assertTrue(failingService.updateSettings(custom) is AiUsageGuardrailUpdateResult.Failed)
        assertEquals(original, failing.stored)
        assertEquals(AiUsageGuardrailStateResult.Loaded(original), failingService.settings())
        assertTrue(failingService.resetSettings() is AiUsageGuardrailUpdateResult.Failed)
        assertEquals(original, failing.stored)
    }

    @Test
    fun `cancellation propagates through settings operations`() = runTest {
        val readCancelled = FakeGuardrailStore(cancelRead = true)
        val readService = AiUsageGuardrailService(readCancelled)
        assertTrue(
            runCatching { readService.settings() }.exceptionOrNull() is CancellationException,
        )
        assertTrue(
            runCatching {
                readService.updateSettings(AiUsageGuardrailSettings(maxOutputTokens = 100))
            }.exceptionOrNull() is CancellationException,
        )
        assertEquals(0, readCancelled.writes)

        val writeCancelled = FakeGuardrailStore(cancelWrite = true)
        val writeService = AiUsageGuardrailService(writeCancelled)
        assertTrue(
            runCatching {
                writeService.updateSettings(AiUsageGuardrailSettings(maxOutputTokens = 100))
            }.exceptionOrNull() is CancellationException,
        )
    }

    @Test
    fun `evaluate approves small requests and only approved decisions consume budget`() = runTest {
        val settings = AiUsageGuardrailSettings(sessionRequestBudget = 2, dailyRequestBudget = 2)
        val preview = preview(settings)
        val service = AiUsageGuardrailService(FakeGuardrailStore(stored = settings))
        val day = 20_000L
        val counters = AiRequestUsageCounters(sessionRequests = 0, dailyRequests = 0, dailyEpochDay = day)

        val approved = service.evaluate(preview, settings, counters, day)
        assertTrue(approved is AiGuardrailDecision.Approved)
        assertEquals(
            AiBudgetCheck.Available(sessionRemaining = 2, dailyRemaining = 2),
            approved.budget,
        )
        val consumed = service.consumeApproved(approved, counters, day)
        assertEquals(
            AiRequestUsageCounters(sessionRequests = 1, dailyRequests = 1, dailyEpochDay = day),
            consumed,
        )

        val confirmationPreview = preview(
            settings = settings,
            scopes = listOf(
                AiContentScope(
                    kind = AiContentScopeKind.FULL_DOCUMENT,
                    itemCount = 2,
                    textCharacters = 100,
                ),
            ),
        )
        val confirmation = service.evaluate(confirmationPreview, settings, counters, day)
        assertTrue(confirmation is AiGuardrailDecision.ConfirmationRequired)
        assertEquals(counters, service.consumeApproved(confirmation, counters, day))

        val exhausted = service.evaluate(
            preview,
            settings,
            counters.copy(sessionRequests = 2),
            day,
        )
        assertTrue(exhausted is AiGuardrailDecision.Rejected)
        assertEquals(counters.copy(sessionRequests = 2), service.consumeApproved(exhausted, counters.copy(sessionRequests = 2), day))
    }

    @Test
    fun `confirmation is required for privacy sensitive and large requests`() = runTest {
        val settings = AiUsageGuardrailSettings()
        val service = AiUsageGuardrailService(FakeGuardrailStore(stored = settings))
        val day = 1L
        val counters = AiRequestUsageCounters()

        val fullDocumentAndImage = preview(
            settings = settings,
            scopes = listOf(
                AiContentScope(
                    kind = AiContentScopeKind.FULL_DOCUMENT,
                    itemCount = 3,
                    textCharacters = 300,
                    pageNumbers = listOf(0, 1, 2),
                ),
                AiContentScope(
                    kind = AiContentScopeKind.IMAGE,
                    itemCount = 1,
                    imageCount = 1,
                    imageBytes = 2_048L,
                ),
            ),
        )
        val required = setOf(
            AiConfirmationReason.FULL_DOCUMENT_SCOPE,
            AiConfirmationReason.IMAGE_OR_VISION_CONTENT,
        )
        assertEquals(required, fullDocumentAndImage.confirmationReasons)

        val pending = service.evaluate(fullDocumentAndImage, settings, counters, day)
        assertTrue(pending is AiGuardrailDecision.ConfirmationRequired)
        val pendingDecision = pending as AiGuardrailDecision.ConfirmationRequired
        assertEquals(required, pendingDecision.requiredReasons)
        assertTrue(pendingDecision.confirmedReasons.isEmpty())

        val partial = service.evaluate(
            fullDocumentAndImage,
            settings,
            counters,
            day,
            confirmedReasons = setOf(AiConfirmationReason.FULL_DOCUMENT_SCOPE),
        )
        assertTrue(partial is AiGuardrailDecision.ConfirmationRequired)

        val confirmed = service.evaluate(
            fullDocumentAndImage,
            settings,
            counters,
            day,
            confirmedReasons = required,
        )
        assertTrue(confirmed is AiGuardrailDecision.Approved)

        val largeOutputSettings = AiUsageGuardrailSettings(maxOutputTokens = 10_000)
        val largeOutput = preview(largeOutputSettings)
        assertEquals(
            setOf(AiConfirmationReason.LARGE_OUTPUT),
            largeOutput.confirmationReasons,
        )
        assertTrue(
            service.evaluate(
                largeOutput,
                largeOutputSettings,
                counters,
                day,
                confirmedReasons = setOf(AiConfirmationReason.LARGE_OUTPUT),
            ) is AiGuardrailDecision.Approved,
        )
        assertTrue(
            service.evaluate(
                largeOutput,
                largeOutputSettings,
                counters,
                day,
            ) is AiGuardrailDecision.ConfirmationRequired,
        )
    }

    @Test
    fun `session and daily budgets validate deplete and reset on day rollover`() = runTest {
        val settings = AiUsageGuardrailSettings(sessionRequestBudget = 2, dailyRequestBudget = 3)
        val service = AiUsageGuardrailService(FakeGuardrailStore(stored = settings))
        val preview = preview(settings)
        val day = 100L

        var counters = AiRequestUsageCounters(sessionRequests = 1, dailyRequests = 2, dailyEpochDay = day)
        assertEquals(
            AiBudgetCheck.Available(sessionRemaining = 1, dailyRemaining = 1),
            AiBudgetGuard.check(settings, counters, day),
        )
        assertTrue(service.evaluate(preview, settings, counters, day) is AiGuardrailDecision.Approved)

        val sessionExhausted = service.evaluate(
            preview,
            settings,
            counters.copy(sessionRequests = 2),
            day,
        )
        assertTrue(sessionExhausted is AiGuardrailDecision.Rejected)
        assertEquals(
            AiGuardrailRejectionReason.SESSION_BUDGET_EXHAUSTED,
            (sessionExhausted as AiGuardrailDecision.Rejected).reason,
        )
        assertEquals(
            AiBudgetCheck.Exhausted(AiBudgetExhaustionReason.SESSION_BUDGET_EXHAUSTED),
            sessionExhausted.budget,
        )

        val dailyExhausted = service.evaluate(
            preview,
            settings,
            counters.copy(dailyRequests = 3),
            day,
        )
        assertTrue(dailyExhausted is AiGuardrailDecision.Rejected)
        assertEquals(
            AiGuardrailRejectionReason.DAILY_BUDGET_EXHAUSTED,
            (dailyExhausted as AiGuardrailDecision.Rejected).reason,
        )

        val bothExhausted = service.evaluate(
            preview,
            settings,
            counters.copy(sessionRequests = 2, dailyRequests = 3),
            day,
        )
        assertEquals(
            AiGuardrailRejectionReason.SESSION_BUDGET_EXHAUSTED,
            (bothExhausted as AiGuardrailDecision.Rejected).reason,
        )

        val yesterday = counters.copy(dailyRequests = 3, dailyEpochDay = day - 1)
        assertEquals(
            AiBudgetCheck.Available(sessionRemaining = 1, dailyRemaining = 3),
            AiBudgetGuard.check(settings, yesterday, day),
        )
        val rolled = service.consumeApproved(
            AiGuardrailDecision.Approved(
                preview = preview,
                budget = AiBudgetCheck.Available(1, 3),
            ),
            yesterday,
            day,
        )
        assertEquals(
            AiRequestUsageCounters(sessionRequests = 2, dailyRequests = 1, dailyEpochDay = day),
            rolled,
        )

        counters = AiRequestUsageCounters()
        val singleBudgetSettings = AiUsageGuardrailSettings(
            sessionRequestBudget = 1,
            dailyRequestBudget = 1,
        )
        val first = service.evaluate(preview, singleBudgetSettings, counters, day)
        assertTrue(first is AiGuardrailDecision.Approved)
        counters = service.consumeApproved(first, counters, day)
        assertEquals(AiRequestUsageCounters(1, 1, day), counters)
        val second = service.evaluate(preview, singleBudgetSettings, counters, day)
        assertTrue(second is AiGuardrailDecision.Rejected)

        assertEquals(
            AiBudgetCheck.Available(sessionRemaining = null, dailyRemaining = null),
            AiBudgetGuard.check(AiUsageGuardrailSettings(), AiRequestUsageCounters(), day),
        )
        assertEquals(
            AiRequestUsageCounters(sessionRequests = 1, dailyRequests = 1, dailyEpochDay = day),
            AiBudgetGuard.recordRequest(AiRequestUsageCounters(sessionRequests = 0, dailyRequests = 0, dailyEpochDay = day - 1), day),
        )
        assertTrue(
            runCatching { AiBudgetGuard.recordRequest(AiRequestUsageCounters(), -1) }
                .exceptionOrNull() is IllegalArgumentException,
        )
    }

    @Test
    fun `context and output rejections take precedence and unknown limits stay explicit`() = runTest {
        val settings = AiUsageGuardrailSettings()
        val service = AiUsageGuardrailService(FakeGuardrailStore(stored = settings))
        val counters = AiRequestUsageCounters()

        val overContext = preview(
            settings = settings,
            scopes = listOf(
                AiContentScope(
                    kind = AiContentScopeKind.FULL_DOCUMENT,
                    itemCount = 1,
                    textCharacters = 5_000,
                ),
            ),
            contextLimit = AiContextLimit.Known(10),
        )
        assertEquals(
            AiContextCheck.ExceedsLimit(1_250, 10),
            overContext.contextCheck,
        )
        val contextRejected = service.evaluate(overContext, settings, counters, 1L)
        assertTrue(contextRejected is AiGuardrailDecision.Rejected)
        assertEquals(
            AiGuardrailRejectionReason.CONTEXT_LIMIT_EXCEEDED,
            (contextRejected as AiGuardrailDecision.Rejected).reason,
        )
        assertEquals(counters, service.consumeApproved(contextRejected, counters, 1L))

        val builtWithLargerOutput = preview(
            settings = AiUsageGuardrailSettings(maxOutputTokens = 4_096),
        )
        val outputRejected = service.evaluate(
            builtWithLargerOutput,
            AiUsageGuardrailSettings(maxOutputTokens = 2_048),
            counters,
            1L,
        )
        assertTrue(outputRejected is AiGuardrailDecision.Rejected)
        assertEquals(
            AiGuardrailRejectionReason.OUTPUT_TOKEN_LIMIT_EXCEEDED,
            (outputRejected as AiGuardrailDecision.Rejected).reason,
        )

        val unknownLimit = preview(settings)
        assertEquals(
            AiContextCheck.NotChecked(AiContextCheckUnknownReason.CONTEXT_LIMIT_UNKNOWN),
            unknownLimit.contextCheck,
        )
        val approvedWithUnknown = service.evaluate(unknownLimit, settings, counters, 1L)
        assertTrue(approvedWithUnknown is AiGuardrailDecision.Approved)
    }

    @Test
    fun `provider usage reports only supplied counts and never fabricates`() {
        assertEquals(
            AiTokenUsage.Unknown,
            AiUsageReporting.fromProvider(null, null),
        )
        val inputOnly = AiUsageReporting.fromProvider(123L, null)
        assertEquals(AiTokenUsage.Reported(inputTokens = 123L, outputTokens = null), inputOnly)
        assertEquals(null, (inputOnly as AiTokenUsage.Reported).totalTokens)

        val outputOnly = AiUsageReporting.fromProvider(null, 45L)
        assertEquals(AiTokenUsage.Reported(inputTokens = null, outputTokens = 45L), outputOnly)
        assertEquals(null, (outputOnly as AiTokenUsage.Reported).totalTokens)

        val both = AiUsageReporting.fromProvider(100L, 50L)
        assertEquals(AiTokenUsage.Reported(inputTokens = 100L, outputTokens = 50L), both)
        assertEquals(150L, (both as AiTokenUsage.Reported).totalTokens)

        assertTrue(
            runCatching { AiUsageReporting.fromProvider(-1L, 5L) }
                .exceptionOrNull() is IllegalArgumentException,
        )
        assertTrue(
            runCatching {
                AiUsageReporting.fromProvider(AiTokenUsage.Reported.MAX_TOKENS + 1, null)
            }.exceptionOrNull() is IllegalArgumentException,
        )
    }

    @Test
    fun `failure result messages are bounded and printable`() {
        val creators: List<(String) -> Any> = listOf(
            { message -> AiRequestPreviewResult.Failed(AiPreviewFailureReason.NO_CONTENT_SCOPE, message) },
            { message ->
                AiGuardrailDecision.Rejected(
                    preview = preview(AiUsageGuardrailSettings()),
                    reason = AiGuardrailRejectionReason.CONTEXT_LIMIT_EXCEEDED,
                    message = message,
                    budget = AiBudgetCheck.Available(null, null),
                )
            },
            { message -> AiUsageGuardrailStateResult.Failed(AiGuardrailFailureReason.STORAGE_FAILURE, message) },
            { message -> AiUsageGuardrailUpdateResult.Failed(AiGuardrailFailureReason.STORAGE_FAILURE, message) },
        )
        listOf(
            "",
            "   ",
            "a".repeat(AiProviderError.MAX_MESSAGE_LENGTH + 1),
            "bad\nmessage",
        ).forEach { invalid ->
            creators.forEach { create ->
                assertTrue(runCatching { create(invalid) }.exceptionOrNull() is IllegalArgumentException)
            }
        }
        creators.forEach { create -> create("valid message") }

        val validPreview = preview(AiUsageGuardrailSettings())
        assertTrue(
            runCatching {
                AiGuardrailDecision.ConfirmationRequired(
                    preview = validPreview,
                    requiredReasons = emptySet(),
                    confirmedReasons = emptySet(),
                    budget = AiBudgetCheck.Available(null, null),
                )
            }.exceptionOrNull() is IllegalArgumentException,
        )
        assertTrue(
            runCatching {
                AiGuardrailDecision.ConfirmationRequired(
                    preview = validPreview,
                    requiredReasons = setOf(AiConfirmationReason.LARGE_CONTEXT),
                    confirmedReasons = setOf(AiConfirmationReason.LARGE_CONTEXT),
                    budget = AiBudgetCheck.Available(null, null),
                )
            }.exceptionOrNull() is IllegalArgumentException,
        )
    }

    private fun preview(
        settings: AiUsageGuardrailSettings,
        scopes: List<AiContentScope> = listOf(
            AiContentScope(
                kind = AiContentScopeKind.SELECTED_TEXT,
                itemCount = 1,
                textCharacters = 40,
            ),
        ),
        promptCharacters: Int = 0,
        contextLimit: AiContextLimit = AiContextLimit.Unknown,
    ): AiRequestPreview {
        val result = AiRequestPreviewBuilder.build(
            AiRequestPreviewRequest(
                taskKind = AiTaskKind.REWRITE,
                providerId = AiProviderId("openai"),
                modelId = AiModelId("gpt-4o"),
                credentialId = ApiKeyCredentialId("cred-1"),
                credentialLabel = "My key",
                scopes = scopes,
                promptCharacters = promptCharacters,
                contextLimit = contextLimit,
            ),
            settings,
        )
        assertTrue("Expected preview but was $result", result is AiRequestPreviewResult.Built)
        return (result as AiRequestPreviewResult.Built).preview
    }

    private class FakeGuardrailStore(
        var stored: AiUsageGuardrailSettings? = AiUsageGuardrailSettings(),
        var failWrite: Boolean = false,
        var cancelRead: Boolean = false,
        var cancelWrite: Boolean = false,
    ) : AiUsageGuardrailStore {
        var writes: Int = 0

        override suspend fun read(): AiUsageGuardrailSettings? {
            if (cancelRead) throw CancellationException("cancelled")
            return stored
        }

        override suspend fun write(settings: AiUsageGuardrailSettings): Boolean {
            writes++
            if (cancelWrite) throw CancellationException("cancelled")
            if (failWrite) return false
            stored = settings
            return true
        }
    }
}
