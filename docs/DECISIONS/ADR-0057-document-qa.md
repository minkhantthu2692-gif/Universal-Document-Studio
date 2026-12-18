# ADR-0057: Document Q&A over explicit excerpts

## Status
Completed (2026-12-18). Implemented as P5.9.

## Context
P5.1-P5.8 provide the encrypted key vault, provider adapter contract, model catalog,
per-provider keys, global/task routing, health metadata, request preview, usage
guardrails and selected-text writing/translation tools. Document Q&A is the next
optional AI task. It must use the exact configured `DOCUMENT_QA` route, send only
explicitly supplied and previewed document content, require confirmation when
policy demands it, reveal keys only after approval, avoid silent provider/model
switching or retries, and never fabricate citations or mutate the document.
The repository has no retrieval index, chunker or document-IR Q&A integration yet;
callers must supply bounded excerpts with stable identifiers and optional pages.

## Decision
Add a Compose-free `domain.ai` layer over the existing contracts with no concrete
provider, network client, retrieval index, persistence, UI or dependency.

### Models (`AiDocumentQaModels.kt`)
- `AiDocumentExcerptId` is a bounded 1..64 character printable ASCII token
  (`[A-Za-z0-9][A-Za-z0-9._-]*`) used only for citation references.
- `AiDocumentExcerpt(excerptId, text, pageNumber?)` keeps non-blank text up to
  50,000 characters verbatim and an optional 0-based page number up to 1,000,000;
  its `toString` reports only metadata.
- `AiDocumentQaRequest(question, excerpts)` requires a non-blank question up to
  4,000 characters, 1..50 excerpts with unique IDs and at most 200,000 total
  excerpt characters. Question and excerpt text are preserved verbatim; no
  document/page is loaded implicitly and no retrieval is performed. `toString`
  reports only counts and sorted unique page numbers.
- `AiDocumentQaCitation(excerptId, pageNumber?)` is a validated reference back to a
  supplied excerpt; it never carries excerpt text.
- `AiDocumentQaResponseFailureReason` distinguishes malformed JSON, empty answer,
  oversized answer, too many citations, duplicate citations and unknown citations.
- `AiDocumentQaPreviewResult` is `Ready`, `NotConfigured` or typed `Failed`
  (`ROUTING_FAILURE`, `GUARDRAIL_STORAGE_FAILURE`, `PREVIEW_FAILURE`,
  `PROVIDER_UNSUPPORTED`, `CREDENTIAL_REVEAL_FAILURE`).
- `AiDocumentQaResult` is `Completed` (answer, validated citations, preview, actual
  responding provider/model, finish reason, usage, updated counters and
  `routeMatched`), `ConfirmationRequired`, `Rejected`, `NotConfigured`, pre-call
  `Failed`, post-attempt `ProviderFailed`, `Unsupported` and `InvalidResponse`.
  `Completed.toString()` omits the answer text.

### Coordinator (`AiDocumentQaService.kt`)
- `preview(request)` resolves the exact task route (task override first, then
  global default), loads guardrail settings, verifies the registered adapter
  advertises both `TEXT` and `STRUCTURED_OUTPUT`, and builds a P5.7 preview using a
  single `EXCERPTS` scope (item count, total excerpt characters and sorted unique
  page numbers). Prompt characters include the fixed system instruction, the
  question and message formatting overhead, but not excerpt text, so preview
  totals equal all text sent. No credential is revealed, no budget is consumed and
  no provider is called.
- Document Q&A requires structured output for citation validation. The service
  enforces `STRUCTURED_OUTPUT` before confirmation/reveal and returns
  `PROVIDER_UNSUPPORTED` for text-only adapters; the existing routing contract is
  unchanged. There is no fallback or silent provider/model switch.
- `execute(request, counters, currentEpochDay, confirmedReasons)` applies the P5.7
  guardrails after preparation. `NotConfigured`, pre-call `Failed`,
  `ConfirmationRequired` and `Rejected` perform no reveal, consumption or call.
  Only `Approved` reveals the exact credential, verifies provider ownership,
  consumes one request and makes one `AiProviderAdapter.generate` call with a
  strict JSON-schema response format (`answer`, `citations`) and the preview's
  maximum output tokens. No retry, streaming or substitution exists.
- The system instruction requires answers grounded only in the supplied excerpts,
  supplied IDs only as citations, explicit acknowledgement when excerpts are
  insufficient, and the structured JSON object. The user message preserves the
  question and excerpts verbatim with IDs and optional pages.
- Responses are parsed with strict JSON (unknown fields, missing required fields
  and leniency rejected). The answer must be non-blank and at most 20,000
  characters. Citations must be unique, no more numerous than supplied excerpts
  and present in the supplied ID set; on success they are mapped in excerpt order
  to `AiDocumentQaCitation` values with source pages. Any violation returns
  `InvalidResponse` without exposing the rejected answer. Local validation checks
  structure and citation membership only; it cannot prove semantic entailment, so
  answers remain suggestions for human review and are never applied to documents.
- `Completed`, `ProviderFailed`, `Unsupported` and `InvalidResponse` carry updated
  counters because an approved attempt was consumed. Because a provider may return
  an invalid response after a paid call, that attempt is still counted. Cancellation
  propagates from routing, guardrails, vault and the provider call.

### Scope boundaries and limitations
- Callers own excerpt selection, page metadata, usage counters and the current
  epoch day. There is no retrieval/chunking/index, document-IR integration,
  persistence of prompts/answers/usage, network client, concrete provider, UI,
  dependency, Room/IR schema change, retry policy, timeout tuning or cost
  calculation.
- No prompt-injection boundary exists for untrusted excerpt/question text; the
  structured schema and citation membership checks constrain shape, not model
  faithfulness. Human review is required before relying on an answer.
- No device/emulator verification is needed because no transport or UI exists.

### Test coverage
Host-JVM tests with fake adapters/vault/routing/guardrail stores cover ID and
excerpt bounds, verbatim preservation, request/result redaction, preview metadata
and prompt accounting without side effects, unconfigured routing,
text-only-provider rejection, successful structured call/message/schema/citation
mapping and counter consumption, large-context confirmation, guardrail and routing
failures, credential reveal failures/mismatch, strict invalid-response rejection
with consumed counters, post-attempt provider failure/unsupported outcomes,
provider/model mismatch exposure and cancellation propagation.
