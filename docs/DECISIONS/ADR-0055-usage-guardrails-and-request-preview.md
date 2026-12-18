# ADR-0055: Usage guardrails and request preview

## Status
Completed (2026-12-18). Implemented as P5.7.

## Context
P5.1-P5.6 provide the encrypted key vault, provider adapter contract, dynamic
model catalog, per-provider default keys, global/task routing and health/status
metadata. Before any provider transfer, callers need a Compose-free, honest
preview of what content would be sent, generic preflight context checks and
user-configurable usage limits. The app must not fabricate token counts,
provider limits, costs or health, and must not persist document text or secrets
in guardrail settings.

## Decision
Add a Compose-free `domain.ai` request preview and usage guardrail layer plus an
app-private `data.ai` file store for settings.

### Request preview (`AiRequestPreviewModels.kt`)
- `AiContentScopeKind` covers selected text, selected element, current page,
  excerpts, full document, image and vision content.
- `AiContentScope` stores only counts, image byte sizes and bounded sorted page
  numbers; it never stores document text, prompt text, image bytes or secrets.
- `AiScopeSummary` formats deterministic metadata-only summaries for later
  UI.10/provider surfaces.
- `AiContextEstimator` provides a documented character-based heuristic
  (`ceil(characters / 4)`) labeled as generic and never provider-specific. It
  returns `AiContextEstimate.Unknown` for image-only content and marks
  `imageContentUnestimated` when image tokens cannot be approximated.
- `AiContextLimit` is caller-supplied (`Known` or `Unknown`). `AiContextPreflight`
  returns `WithinLimit`, `ExceedsLimit` or explicit `NotChecked` reasons
  (`ESTIMATE_UNKNOWN`, `CONTEXT_LIMIT_UNKNOWN`, `BOTH_UNKNOWN`,
  `IMAGE_CONTENT_UNESTIMATED`) instead of pretending an unknown limit fits.
- `AiRequestPreviewBuilder` validates scopes, enforces content/output bounds,
  canonicalizes scope order and reports typed `AiRequestPreviewResult.Failed`
  reasons including `NO_CONTENT_SCOPE` for empty previews.
- `AiConfirmationReason` flags `FULL_DOCUMENT_SCOPE`, `IMAGE_OR_VISION_CONTENT`,
  `LARGE_CONTEXT` and `LARGE_OUTPUT`. Thresholds are product policy constants
  in `AiUsageGuardrailPolicy`, not provider claims.

### Usage guardrails (`AiUsageGuardrailModels.kt`, `AiUsageGuardrailService.kt`)
- `AiUsageGuardrailSettings` bounds `maxOutputTokens` to 1..100,000 (default
  2,048) and optional session/daily request budgets to 1..10,000 (`null` means
  no user-set budget).
- `AiRequestUsageCounters` + `AiBudgetGuard` validate and consume budgets with
  explicit day rollover; `AiBudgetCheck` reports remaining or exhausted state.
- `AiUsageGuardrailService` reads/writes settings through `AiUsageGuardrailStore`
  under a mutex, fails closed on unreadable settings, treats equal writes and
  resets as no-ops, and propagates `CancellationException`.
- `evaluate(...)` applies deterministic precedence: output-token limit, context
  limit, session/daily budget, then required confirmations. `Rejected` carries a
  typed reason, `ConfirmationRequired` lists missing reasons, and only
  `Approved` decisions consume budget via `consumeApproved(...)`.
- `AiUsageReporting.fromProvider(inputTokens, outputTokens)` returns
  `AiTokenUsage.Unknown` when nothing was reported and preserves partial counts
  without estimating or fabricating totals. No cost is calculated.

### Persistence (`AiUsageGuardrailCodec.kt`, `FileAiUsageGuardrailStore.kt`)
- Versioned JSON `guardrails.json` under app-private
  `files/ai-usage-guardrails/`; only `maxOutputTokens`, session/daily budgets
  and version are stored.
- Decoding fails closed (`null`) for blank/malformed/missing/unsupported-version
  data, out-of-range values and wrong shapes; unknown JSON fields are tolerated.
- Writes use a synced temporary file plus atomic move (falling back to
  replace-existing when atomic move is unsupported); failures return `false`
  without modifying the prior file.
- A missing file reads as default settings; corrupt, oversized or unsupported
  files read as `null` and callers fail closed instead of overwriting them.

### Scope boundaries
No concrete provider network client, provider adapter, endpoint parsing, health
probe, AI settings UI, Compose UI, Room schema, Document IR schema, cloud
dependency, plaintext key storage/export, automatic full-document sending,
silent provider/model switching, retry policy or cost calculation is added.

### Test coverage
Focused host-JVM tests cover scope validation and privacy-safe formatting,
context estimate known/unknown states, output-token bounds, preview construction
and no-content rejection, confirmation logic, budget validation/depletion/day
rollover, usage reporting honesty, codec round trip/fail-closed/unknown-field
tolerance, store round trip/corruption/atomic write failure preserving prior
state, and cancellation propagation.
