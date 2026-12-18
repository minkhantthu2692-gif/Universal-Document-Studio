# ADR-0058: Figure, table and chart AI assistance

## Status
Completed (2026-12-18). Implemented as P5.10.

## Context
P5.1-P5.9 provide the encrypted key vault, provider adapter contract, model catalog,
per-provider keys, global/task routing, health metadata, request preview, usage
guardrails, selected-text writing/translation tools and document Q&A. The remaining
optional AI task in Phase 5 is assistance for a selected figure, table or chart.
It must use the exact configured task route, operate only on explicitly supplied
selected-element content, require confirmation when policy demands it, reveal keys
only after approval, avoid silent provider/model switching or retries, and return
reviewable suggestions without modifying the document. The repository has no AI
editor integration or image/table/chart extraction pipeline connected yet, so
callers must supply the selected element image and/or bounded text context.

## Decision
Add a Compose-free `domain.ai` layer over the existing contracts with no concrete
provider, network client, document-IR integration, persistence, UI or dependency.

### Models (`AiElementAssistanceModels.kt`)
- `AiElementAssistanceTool` maps `FIGURE`, `TABLE` and `CHART` to
  `AiTaskKind.FIGURE_ASSISTANCE`, `TABLE_ASSISTANCE` and `CHART_ASSISTANCE`.
- `AiElementAssistanceRequest(tool, image?, contextText?)` accepts a selected
  element `AiInputPart.Image` within existing image limits and/or verbatim
  `contextText` up to 50,000 characters. Figure requests require an image; every
  request requires an image or non-blank context text. `toString` reports only the
  tool, image MIME type/size and context character count, never content or bytes.
  `requiredCapabilities()` returns `TEXT` and `STRUCTURED_OUTPUT`, plus `VISION`
  when an image is attached.
- `AiElementAssistanceSuggestion(text)` is a non-blank 1..1,000 character
  suggestion with an `toString` that reports only its length.
- `AiElementAssistanceFailureReason` distinguishes routing, guardrail storage,
  preview, provider capability and credential reveal failures.
- `AiElementAssistanceResponseFailureReason` distinguishes malformed JSON, empty
  summary, oversized summary, too many suggestions, empty suggestion, oversized
  suggestion and duplicate suggestion.
- `AiElementAssistancePreviewResult` is `Ready`, `NotConfigured` or typed `Failed`.
- `AiElementAssistanceResult` is `Completed` (summary up to 4,000 characters,
  0..5 unique suggestions, preview, actual responding provider/model, finish
  reason, usage, updated counters and `routeMatched`), `ConfirmationRequired`,
  `Rejected`, `NotConfigured`, pre-call `Failed`, post-attempt `ProviderFailed`,
  `Unsupported` and `InvalidResponse`. `Completed.toString()` omits summary and
  suggestion text.

### Coordinator (`AiElementAssistanceService.kt`)
- `preview(request)` resolves the exact task route for the tool (task override
  first, then global default), loads guardrail settings, verifies the registered
  adapter advertises every required capability, and builds a P5.7 preview with
  metadata-only scopes: `SELECTED_ELEMENT` (item count 1, context characters) when
  text is supplied, plus `IMAGE` (item count/image count 1, image bytes) when an
  image is supplied. Prompt characters account for the deterministic system
  instruction and message formatting separately from context text, and preview
  totals equal all text sent. Attachment of any image supports the existing
  `IMAGE_OR_VISION_CONTENT` confirmation. No credential is revealed, no budget is
  consumed and no provider is called.
- Figure, table and chart assistance require `TEXT` and `STRUCTURED_OUTPUT` for
  strict JSON replies, and image requests additionally require `VISION`. The
  service enforces these capabilities before confirmation/reveal and returns
  `PROVIDER_UNSUPPORTED` with the missing capability names for unsupported
  adapters; the routing contract is unchanged and there is no fallback or silent
  provider/model switch.
- `execute(request, counters, currentEpochDay, confirmedReasons)` applies P5.7
  guardrails after preparation. `NotConfigured`, pre-call `Failed`,
  `ConfirmationRequired` and `Rejected` perform no reveal, consumption or call.
  Only `Approved` reveals the exact credential, verifies provider ownership,
  consumes one request and makes one `AiProviderAdapter.generate` call with a
  strict JSON-schema response format (`summary`, `suggestions`) and the preview's
  maximum output tokens. No retry, streaming or substitution exists.
- The deterministic system instruction differs per tool (figure descriptions/
  alt text/captions/accessibility, table structure/data-quality/captions, chart
  message/trend/accessibility/clarity) and requires using only visible or supplied
  information, stating uncertainty instead of inventing details, producing at
  most five proposals for human review only, and returning only the structured
  JSON object. The user message preserves context text verbatim and attaches the
  optional image.
- Responses are parsed with strict JSON (unknown fields, missing required fields
  and leniency rejected). The summary must be non-blank and at most 4,000
  characters. Zero to five suggestions are allowed; each must be non-blank, at
  most 1,000 characters and unique. Any violation returns `InvalidResponse`
  without surfacing the rejected content. Summaries and suggestions are review
  material only and are never applied to the document.
- `Completed`, `ProviderFailed`, `Unsupported` and `InvalidResponse` carry updated
  counters because an approved attempt was consumed. Cancellation propagates from
  routing, guardrails, vault and the provider call.

### Scope boundaries and limitations
- Callers own element selection, image bytes, text context, usage counters and the
  current epoch day. There is no document-IR integration, extraction or image
  processing, persistence of prompts/responses/usage, network client, concrete
  provider, UI, dependency, Room/IR schema change, retry policy, timeout tuning or
  cost calculation.
- No prompt-injection boundary exists for untrusted element text or image content;
  the schema and local bounds constrain shape, not model accuracy or faithfulness.
  Human review is required before relying on or applying any suggestion.
- No device/emulator verification is needed because no transport or UI exists.

### Test coverage
Host-JVM tests with fake adapters/vault/routing/guardrail stores cover tool-to-task
mapping and capability derivation, request validation/verbatim preservation,
request/suggestion/result redaction and invariants, unconfigured routing, preview
scopes/capabilities/prompt accounting without side effects, text-only and
image-bearing successful structured calls with exact route/messages/schema,
figure image confirmation then completion, missing capability rejection before
reveal/confirmation/call, guardrail and routing failures, credential reveal
failures/mismatch, strict invalid-response rejection with consumed counters,
post-attempt provider failure/unsupported outcomes, provider/model mismatch
exposure and cancellation propagation.
