package com.universaldocumentstudio.app.domain.ai

/**
 * Product policy thresholds for request confirmation.
 *
 * These are explicit policy constants, not provider tokenizer claims: large-context detection
 * uses the generic [AiContextEstimate] heuristic and character counts, and large-output
 * detection uses the requested output-token maximum.
 */
object AiUsageGuardrailPolicy {
    const val LARGE_CONTEXT_ESTIMATED_TOKENS: Long = 32_000L
    const val LARGE_CONTEXT_CHARACTERS: Long = 128_000L
    const val LARGE_OUTPUT_TOKENS: Int = 8_000
}

/**
 * User-configurable usage guardrails persisted app-privately.
 *
 * [maxOutputTokens] bounds every request built with these settings. Session and daily request
 * budgets are optional: `null` means no user-set budget. Positive budgets are bounded so persisted
 * and in-memory values stay sane.
 */
data class AiUsageGuardrailSettings(
    val maxOutputTokens: Int = DEFAULT_MAX_OUTPUT_TOKENS,
    val sessionRequestBudget: Int? = null,
    val dailyRequestBudget: Int? = null,
) {
    init {
        require(maxOutputTokens in 1..MAX_OUTPUT_TOKENS) {
            "maxOutputTokens must be 1-$MAX_OUTPUT_TOKENS"
        }
        require(sessionRequestBudget == null || sessionRequestBudget in 1..MAX_REQUEST_BUDGET) {
            "sessionRequestBudget must be null or 1-$MAX_REQUEST_BUDGET"
        }
        require(dailyRequestBudget == null || dailyRequestBudget in 1..MAX_REQUEST_BUDGET) {
            "dailyRequestBudget must be null or 1-$MAX_REQUEST_BUDGET"
        }
    }

    companion object {
        const val DEFAULT_MAX_OUTPUT_TOKENS: Int = 2_048
        const val MAX_OUTPUT_TOKENS: Int = AiGenerationParameters.MAX_OUTPUT_TOKENS
        const val MAX_REQUEST_BUDGET: Int = 10_000
    }
}

/**
 * Immutable request counters used to enforce session and daily budgets.
 *
 * [dailyRequests] applies only to [dailyEpochDay]; a different current epoch day resets the
 * daily count without mutating stored counters. Counts are bounded to avoid overflow.
 */
data class AiRequestUsageCounters(
    val sessionRequests: Int = 0,
    val dailyRequests: Int = 0,
    val dailyEpochDay: Long = 0L,
) {
    init {
        require(sessionRequests in 0..MAX_COUNT) { "sessionRequests must be 0-$MAX_COUNT" }
        require(dailyRequests in 0..MAX_COUNT) { "dailyRequests must be 0-$MAX_COUNT" }
        require(dailyEpochDay in 0..MAX_EPOCH_DAY) {
            "dailyEpochDay must be 0-$MAX_EPOCH_DAY"
        }
    }

    companion object {
        const val MAX_COUNT: Int = 1_000_000
        const val MAX_EPOCH_DAY: Long = 100_000_000L
    }
}

/** Why a request budget is exhausted. */
enum class AiBudgetExhaustionReason {
    SESSION_BUDGET_EXHAUSTED,
    DAILY_BUDGET_EXHAUSTED,
}

/**
 * Result of checking request counters against configured budgets.
 *
 * [Available] reports remaining requests per budget, or `null` when that budget is not set.
 */
sealed interface AiBudgetCheck {
    data class Available(
        val sessionRemaining: Int?,
        val dailyRemaining: Int?,
    ) : AiBudgetCheck

    data class Exhausted(val reason: AiBudgetExhaustionReason) : AiBudgetCheck
}

/**
 * Pure budget validation and consumption helpers.
 *
 * Callers must call [recordRequest] only after a request is approved. Day rollover is driven by
 * the caller-supplied [currentEpochDay].
 */
object AiBudgetGuard {
    fun check(
        settings: AiUsageGuardrailSettings,
        counters: AiRequestUsageCounters,
        currentEpochDay: Long,
    ): AiBudgetCheck {
        require(currentEpochDay in 0..AiRequestUsageCounters.MAX_EPOCH_DAY) {
            "currentEpochDay must be 0-${AiRequestUsageCounters.MAX_EPOCH_DAY}"
        }
        val dailyUsed = effectiveDailyRequests(counters, currentEpochDay)
        val sessionRemaining = settings.sessionRequestBudget?.let { budget ->
            (budget - counters.sessionRequests).coerceAtLeast(0)
        }
        val dailyRemaining = settings.dailyRequestBudget?.let { budget ->
            (budget - dailyUsed).coerceAtLeast(0)
        }
        val sessionBudget = settings.sessionRequestBudget
        if (sessionBudget != null && counters.sessionRequests >= sessionBudget) {
            return AiBudgetCheck.Exhausted(AiBudgetExhaustionReason.SESSION_BUDGET_EXHAUSTED)
        }
        val dailyBudget = settings.dailyRequestBudget
        if (dailyBudget != null && dailyUsed >= dailyBudget) {
            return AiBudgetCheck.Exhausted(AiBudgetExhaustionReason.DAILY_BUDGET_EXHAUSTED)
        }
        return AiBudgetCheck.Available(
            sessionRemaining = sessionRemaining,
            dailyRemaining = dailyRemaining,
        )
    }

    fun recordRequest(
        counters: AiRequestUsageCounters,
        currentEpochDay: Long,
    ): AiRequestUsageCounters {
        require(currentEpochDay in 0..AiRequestUsageCounters.MAX_EPOCH_DAY) {
            "currentEpochDay must be 0-${AiRequestUsageCounters.MAX_EPOCH_DAY}"
        }
        val dailyUsed = effectiveDailyRequests(counters, currentEpochDay)
        return AiRequestUsageCounters(
            sessionRequests = (counters.sessionRequests.toLong() + 1L)
                .coerceAtMost(AiRequestUsageCounters.MAX_COUNT.toLong())
                .toInt(),
            dailyRequests = (dailyUsed.toLong() + 1L)
                .coerceAtMost(AiRequestUsageCounters.MAX_COUNT.toLong())
                .toInt(),
            dailyEpochDay = currentEpochDay,
        )
    }

    /** Returns the daily count that applies to [currentEpochDay], resetting on day rollover. */
    fun effectiveDailyRequests(
        counters: AiRequestUsageCounters,
        currentEpochDay: Long,
    ): Int = if (counters.dailyEpochDay == currentEpochDay) counters.dailyRequests else 0
}

/** Typed reasons a request is rejected by usage guardrails. */
enum class AiGuardrailRejectionReason {
    SESSION_BUDGET_EXHAUSTED,
    DAILY_BUDGET_EXHAUSTED,
    CONTEXT_LIMIT_EXCEEDED,
    OUTPUT_TOKEN_LIMIT_EXCEEDED,
}

/**
 * Typed outcome of evaluating a request preview against guardrails.
 *
 * Evaluation order is deterministic: configured output-token limit, context limit, request
 * budgets, then explicit confirmation. Confirmation can only be requested after hard rejections
 * have been ruled out, and [Rejected] never allows a transfer.
 */
sealed interface AiGuardrailDecision {
    val preview: AiRequestPreview
    val budget: AiBudgetCheck

    data class Approved(
        override val preview: AiRequestPreview,
        override val budget: AiBudgetCheck.Available,
    ) : AiGuardrailDecision

    data class ConfirmationRequired(
        override val preview: AiRequestPreview,
        val requiredReasons: Set<AiConfirmationReason>,
        val confirmedReasons: Set<AiConfirmationReason>,
        override val budget: AiBudgetCheck.Available,
    ) : AiGuardrailDecision {
        init {
            require(requiredReasons.isNotEmpty()) {
                "ConfirmationRequired requires at least one confirmation reason"
            }
            require(!confirmedReasons.containsAll(requiredReasons)) {
                "ConfirmationRequired requires at least one missing confirmation"
            }
        }
    }

    data class Rejected(
        override val preview: AiRequestPreview,
        val reason: AiGuardrailRejectionReason,
        val message: String,
        override val budget: AiBudgetCheck,
    ) : AiGuardrailDecision {
        init {
            requireGuardrailMessage(message)
        }
    }
}

/** Typed reason a guardrail setting read or write fails. */
enum class AiGuardrailFailureReason {
    STORAGE_FAILURE,
}

/** Typed outcome of reading stored usage guardrail settings. */
sealed interface AiUsageGuardrailStateResult {
    data class Loaded(val settings: AiUsageGuardrailSettings) : AiUsageGuardrailStateResult

    data class Failed(
        val reason: AiGuardrailFailureReason,
        val message: String,
    ) : AiUsageGuardrailStateResult {
        init {
            requireGuardrailMessage(message)
        }
    }
}

/** Typed outcome of changing stored usage guardrail settings. */
sealed interface AiUsageGuardrailUpdateResult {
    data class Updated(val settings: AiUsageGuardrailSettings) : AiUsageGuardrailUpdateResult

    data class Failed(
        val reason: AiGuardrailFailureReason,
        val message: String,
    ) : AiUsageGuardrailUpdateResult {
        init {
            requireGuardrailMessage(message)
        }
    }
}

/**
 * Persistence boundary for usage guardrail settings.
 *
 * [read] returns default settings when nothing is stored and `null` when stored data cannot be
 * read (corrupt, oversized, unsupported version or invalid fields), so callers fail closed.
 * [write] atomically replaces stored settings and returns `false` on failure without modifying the
 * existing file.
 */
interface AiUsageGuardrailStore {
    suspend fun read(): AiUsageGuardrailSettings?

    suspend fun write(settings: AiUsageGuardrailSettings): Boolean
}

/**
 * Provider-reported token usage helper.
 *
 * When a provider reports neither count, usage stays [AiTokenUsage.Unknown]; nothing is ever
 * estimated or fabricated. Partial reported counts remain partial and total only when both exist.
 */
object AiUsageReporting {
    fun fromProvider(inputTokens: Long?, outputTokens: Long?): AiTokenUsage {
        if (inputTokens == null && outputTokens == null) return AiTokenUsage.Unknown
        return AiTokenUsage.Reported(
            inputTokens = inputTokens,
            outputTokens = outputTokens,
        )
    }
}

internal fun requireGuardrailMessage(message: String) {
    require(message.isNotBlank() && message.length <= AiProviderError.MAX_MESSAGE_LENGTH) {
        "message must be 1-${AiProviderError.MAX_MESSAGE_LENGTH} characters"
    }
    require(message.none { it.isISOControl() }) {
        "message must not contain control characters"
    }
}
