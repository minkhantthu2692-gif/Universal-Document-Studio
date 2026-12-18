package com.universaldocumentstudio.app.domain.ai

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Compose-free coordinator for request preview and usage guardrails.
 *
 * Settings are read and written through [store] with a mutex; corrupt storage fails closed
 * instead of overwriting settings. Preview construction and guardrail evaluation are pure and
 * synchronous, and never perform network I/O or fabricate provider limits, usage or cost.
 */
class AiUsageGuardrailService(
    private val store: AiUsageGuardrailStore,
) {
    private val mutex = Mutex()

    /** Reads stored settings; missing storage yields defaults and unreadable storage fails closed. */
    suspend fun settings(): AiUsageGuardrailStateResult = mutex.withLock {
        store.read()?.let { AiUsageGuardrailStateResult.Loaded(it) }
            ?: AiUsageGuardrailStateResult.Failed(
                AiGuardrailFailureReason.STORAGE_FAILURE,
                UNREADABLE_MESSAGE,
            )
    }

    /**
     * Replaces stored settings after validation by [AiUsageGuardrailSettings]. Writing the same
     * settings is a successful no-op without storage writes; unreadable storage fails closed.
     */
    suspend fun updateSettings(
        settings: AiUsageGuardrailSettings,
    ): AiUsageGuardrailUpdateResult = mutex.withLock {
        val current = store.read() ?: return@withLock unreadableResult()
        if (current == settings) return@withLock AiUsageGuardrailUpdateResult.Updated(current)
        persist(settings)
    }

    /** Restores default settings; resetting already-default settings is a no-op. */
    suspend fun resetSettings(): AiUsageGuardrailUpdateResult = mutex.withLock {
        val defaults = AiUsageGuardrailSettings()
        val current = store.read() ?: return@withLock unreadableResult()
        if (current == defaults) return@withLock AiUsageGuardrailUpdateResult.Updated(current)
        persist(defaults)
    }

    /** Builds a validated, privacy-safe preview from [request] and [settings]. */
    fun buildPreview(
        request: AiRequestPreviewRequest,
        settings: AiUsageGuardrailSettings,
    ): AiRequestPreviewResult = AiRequestPreviewBuilder.build(request, settings)

    /**
     * Evaluates [preview] against [settings], request [counters] for [currentEpochDay] and the
     * user's [confirmedReasons].
     *
     * Rejections take precedence in this order: configured output-token limit, context limit,
     * session/daily request budget. Then every required confirmation reason must be present in
     * [confirmedReasons]; otherwise a typed [AiGuardrailDecision.ConfirmationRequired] is returned
     * without consuming budget.
     */
    fun evaluate(
        preview: AiRequestPreview,
        settings: AiUsageGuardrailSettings,
        counters: AiRequestUsageCounters,
        currentEpochDay: Long,
        confirmedReasons: Set<AiConfirmationReason> = emptySet(),
    ): AiGuardrailDecision {
        val budget = AiBudgetGuard.check(settings, counters, currentEpochDay)
        if (preview.maxOutputTokens > settings.maxOutputTokens) {
            return AiGuardrailDecision.Rejected(
                preview = preview,
                reason = AiGuardrailRejectionReason.OUTPUT_TOKEN_LIMIT_EXCEEDED,
                message = "Requested output tokens exceed the configured maximum",
                budget = budget,
            )
        }
        if (preview.contextCheck is AiContextCheck.ExceedsLimit) {
            return AiGuardrailDecision.Rejected(
                preview = preview,
                reason = AiGuardrailRejectionReason.CONTEXT_LIMIT_EXCEEDED,
                message = "Estimated input context exceeds the provider context limit",
                budget = budget,
            )
        }
        if (budget is AiBudgetCheck.Exhausted) {
            return AiGuardrailDecision.Rejected(
                preview = preview,
                reason = when (budget.reason) {
                    AiBudgetExhaustionReason.SESSION_BUDGET_EXHAUSTED ->
                        AiGuardrailRejectionReason.SESSION_BUDGET_EXHAUSTED
                    AiBudgetExhaustionReason.DAILY_BUDGET_EXHAUSTED ->
                        AiGuardrailRejectionReason.DAILY_BUDGET_EXHAUSTED
                },
                message = when (budget.reason) {
                    AiBudgetExhaustionReason.SESSION_BUDGET_EXHAUSTED ->
                        "Session request budget is exhausted"
                    AiBudgetExhaustionReason.DAILY_BUDGET_EXHAUSTED ->
                        "Daily request budget is exhausted"
                },
                budget = budget,
            )
        }
        val available = budget as AiBudgetCheck.Available
        val required = preview.confirmationReasons
        if (!confirmedReasons.containsAll(required)) {
            return AiGuardrailDecision.ConfirmationRequired(
                preview = preview,
                requiredReasons = required,
                confirmedReasons = confirmedReasons,
                budget = available,
            )
        }
        return AiGuardrailDecision.Approved(preview = preview, budget = available)
    }

    /**
     * Returns counters with one request consumed only when [decision] is
     * [AiGuardrailDecision.Approved]; rejected and confirmation-pending decisions leave counters
     * unchanged.
     */
    fun consumeApproved(
        decision: AiGuardrailDecision,
        counters: AiRequestUsageCounters,
        currentEpochDay: Long,
    ): AiRequestUsageCounters =
        if (decision is AiGuardrailDecision.Approved) {
            AiBudgetGuard.recordRequest(counters, currentEpochDay)
        } else {
            counters
        }

    private suspend fun persist(settings: AiUsageGuardrailSettings): AiUsageGuardrailUpdateResult =
        if (store.write(settings)) {
            AiUsageGuardrailUpdateResult.Updated(settings)
        } else {
            AiUsageGuardrailUpdateResult.Failed(
                AiGuardrailFailureReason.STORAGE_FAILURE,
                WRITE_FAILURE_MESSAGE,
            )
        }

    private fun unreadableResult(): AiUsageGuardrailUpdateResult =
        AiUsageGuardrailUpdateResult.Failed(
            AiGuardrailFailureReason.STORAGE_FAILURE,
            UNREADABLE_MESSAGE,
        )

    private companion object {
        const val UNREADABLE_MESSAGE: String = "Usage guardrail settings are unreadable"
        const val WRITE_FAILURE_MESSAGE: String = "Could not save usage guardrail settings"
    }
}
