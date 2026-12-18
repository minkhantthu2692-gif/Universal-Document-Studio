# ADR-0056: Writing and translation tools

## Status
Completed (2026-12-18). Implemented as P5.8.

## Context
P5.1-P5.7 provide the encrypted key vault, provider adapter boundary, model catalog,
per-provider keys, global/task routing, health metadata, request preview and usage
guardrails. The first user-facing AI tasks are selected-text rewriting, grammar
correction and translation. They must use the exact configured provider/model/key,
show the privacy-safe preview before paid or network work, require explicit
confirmation when policy demands it, reveal the stored secret only after approval,
never retry or switch providers/models silently, and never apply a suggestion to
the document automatically.

## Decision
Add a Compose-free `domain.ai` writing/translation layer over the existing
contracts with no concrete provider, network client, persistence, UI or
dependency.

### Models (`AiWritingToolModels.kt`)
- `AiWritingTool` maps `REWRITE`, `GRAMMAR` and `TRANSLATION` to the matching
  `AiTaskKind` so existing global/task routing applies unchanged.
- `AiWritingToolRequest` covers `Rewrite(sourceText, tone)` with `PRESERVE`,
  `FORMAL`, `CASUAL`, `CONCISE` and `CLEARER` tones, `Grammar(sourceText)`, and
  `Translation(sourceText, targetLanguage, sourceLanguage?)`.
- Source text is kept verbatim after validation: non-blank and at most 200,000
  characters. `AiLanguageLabel` is a bounded trimmed 1..50 character label with
  no control characters; non-ASCII labels are allowed and no language catalog is
  built in. Request `toString` implementations report counts and metadata but
  never document text.
- Requests cover selected text only; they never imply full-document or image
  transfer.
- `AiWritingToolPreviewResult` reports a ready preview, unconfigured tool or
  typed preview failure without revealing credentials, consuming budget or
  calling a provider.
- `AiWritingToolResult` has typed outcomes: `Completed` (suggestion verbatim,
  actual responding provider/model, finish reason, usage, updated counters and
  `routeMatched`), `ConfirmationRequired`, `Rejected`, `NotConfigured`, pre-call
  `Failed`, post-attempt `ProviderFailed`, and post-attempt `Unsupported`.
  `Completed.toString()` omits suggestion text.

### Coordinator (`AiWritingToolService.kt`)
- `preview(request)` resolves the exact route (`task override` first, then
  global default), reads guardrail settings and builds the P5.7
  `SELECTED_TEXT` preview. Prompt text is the deterministic fixed system
  instruction; the selected source text is the user message and is counted in
  the preview scope, never in the prompt-character count. Provider context
  limit stays `Unknown`; requested output tokens use the configured guardrail
  maximum. No credential is revealed and no budget is consumed.
- `execute(request, counters, currentEpochDay, confirmedReasons)` returns
  `NotConfigured`, typed `Failed`, `ConfirmationRequired` or `Rejected` before
  any credential reveal, budget consumption or provider call. Confirmations
  come from the policy preview (for example `LARGE_CONTEXT` at 128,000 selected
  characters or `LARGE_OUTPUT` above 8,000 tokens).
- Only an `Approved` guardrail decision proceeds: the service looks up the exact
  registered adapter, reveals the exact credential through `ApiKeyVault`, checks
  that the revealed credential still belongs to the routed provider, consumes one
  request, and makes one `AiProviderAdapter.generate` call with `TEXT` text
  format and the preview's maximum output tokens. There is no retry, streaming,
  fallback or provider/model substitution.
- `Completed` and `ProviderFailed`/`Unsupported` carry the updated counters
  because the approved attempt was consumed. Pre-call outcomes leave counters
  unchanged. Cancellation propagates from routing, guardrail, vault and provider
  boundaries instead of being swallowed.
- Provider error details remain typed; vault failure messages are fixed generic
  text so secret material or vault internals are not echoed. The suggestion is
  returned for user review only and is never applied automatically.

### Scope boundaries
No network client, concrete provider adapter, streaming chat UI, Compose UI,
request-history persistence, new storage format, Room/IR schema change, cloud
dependency, retry policy, cost calculation, full-document sending, Q&A,
figure/table/chart assistance or document edit application is added. Callers
supply usage counters and the current epoch day; no counter persistence is
introduced here.

### Test coverage
Host-JVM tests cover tool-to-task mapping, language-label and source-text
validation, verbatim text preservation, redacted request/result strings, tool
prompt construction, preview metadata without reveal or calls, exact route and
task override selection, confirmation before reveal, guardrail rejection and
unreadable-settings fail-closed behavior, routing and vault reveal failures,
provider mismatch reporting, provider failure/unsupported typed outcomes with
counter consumption, and cancellation propagation.
