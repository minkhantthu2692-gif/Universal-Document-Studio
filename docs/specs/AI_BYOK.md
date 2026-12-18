# Optional BYOK AI System Specification

## Product rule
AI is optional. Without provider configuration, document import, extraction, editing and export remain fully usable.

## Provider architecture
- Provider registry and adapter interface.
- Dynamic model discovery via provider API when available.
- If discovery is unsupported, allow user-entered model ID and clearly label it.
- Model catalog cache includes fetchedAt, provider, API version and expiry.
- Search, capability filters, recently used, favorites and refresh.
- Do not hard-code model lists.

## Multiple keys per provider
Each credential record:
- credentialId
- providerId
- userLabel
- encryptedSecretReference
- createdAt / updatedAt
- lastTestedAt
- status: unknown / valid / invalid / rate-limited / unavailable
- selectedAsDefault

Never persist plaintext keys or log secrets.

## Configuration levels
- Global default provider + model + credential.
- Task-level overrides: rewrite, grammar, translation, document Q&A, vision, figure/table/chart tasks.
- Task override takes precedence; otherwise global default.
- No silent provider/model switching.
- Display provider, model, credential label and estimated request scope before paid/network work.

## Health and status
Distinguish:
- network reachability
- authentication result
- model catalog availability
- model capability
- quota/rate-limit response
- provider outage
A successful lightweight test is not a guarantee that all model tasks or quotas will work.

## Usage protection
- User-set per-request input/output limits.
- Context-size preflight.
- Selected-content-only default.
- Explicit full-document scope confirmation.
- Daily/session request limits.
- Confirmation for large/vision requests.
- Cancellation and timeout.
- Bounded retry; never automatically repeat uncertain billable requests.
- Request history with redacted metadata.
- Cost estimate only where provider pricing/usage data is reliable; otherwise label unknown.

## Request privacy
Show exactly what is sent: selected text, selected image, page, excerpt or full document. Require user confirmation for document content transfer. Allow prompt preview and local redaction.

## Backup
Credentials are excluded from normal app backup. Optional encrypted credential export requires explicit opt-in, passphrase and restore verification. Do not store passphrases.

## Implementation status (P5.1)
The encrypted key vault is implemented as a Compose-free domain contract (`domain.ai.ApiKeyVault`) and an app-private file store (`data.ai.FileApiKeyVault`) whose secrets are sealed with Android Keystore-backed AES-256-GCM (`data.ai.AndroidKeystoreSecretCipher`). Credential metadata contains only id, provider id, user label and timestamps; health status, last-tested time and default selection are not stored until P5.4/P5.6, and multiple credential records per provider are structurally supported. Secrets are validated as printable ASCII without spaces, never logged, exported or included in backup. Host-JVM tests passed 30/30; the real Keystore instrumented test compiled but has not run on a device. No AI client, provider adapter, model catalog, health check, usage guardrail, backup/restore or AI settings UI exists yet; AI is entirely optional and unimplemented in the working app (ADR-0049).

## Implementation status (P5.2)
The provider adapter boundary is implemented as a Compose-free `domain.ai` contract: `AiCapability` (`TEXT`, `VISION`, `STRUCTURED_OUTPUT`, `STREAMING`), `AiModelId`, `AiProviderDescriptor` (display name, capabilities, model-discovery flag), bounded message/text/image parts, `AiResponseFormat` (plain text or validated JSON-schema object), generation parameters/request/response, explicit `AiTokenUsage` (`Unknown` or `Reported`), typed provider error kinds, `AiGenerationResult` and `AiStreamEvent`. `AiProviderAuth` carries the credential id, provider id and call-time `ApiKeySecret` with a redacted `toString`; requests bound message count, total text/image bytes and timeout, and derive required capabilities from content. The replaceable `AiProviderAdapter` exposes `descriptor`, `generate` and `stream` with missing-capability helpers, and the immutable `AiProviderRegistry` resolves only the exact provider id, rejects duplicates and provides no fallback or built-in provider/model list. No network client, concrete provider adapter, model discovery/catalog, health check, multiple-key selection, defaults/overrides, usage guardrail, request preview, retry policy or AI UI exists yet; nothing calls the contract, so AI remains absent from the working app. Host-JVM tests with fake adapters passed 17/17 (ADR-0050).

## Implementation status (P5.3)
Dynamic model catalog discovery is implemented as a Compose-free `domain.ai` contract and an app-private `data.ai.FileAiModelCatalogStore` cache. An adapter that sets `supportsModelDiscovery` implements the optional `AiModelDiscoverySource` boundary and returns provider-reported models, an optional API version, `Unsupported` or a typed provider failure. `AiModelCatalogService` resolves only the exact registered provider, requests the exact credential, stamps snapshots with an injectable clock and bounded cache TTL (24 hours default, 1 ms to 30 days allowed), and keeps the previous snapshot and metadata on unsupported, failed or cancelled refresh; a cache write failure returns the fresh snapshot with `cached = false`. Snapshots carry provider id, API version, unique discovered models up to 2,000 and fetched/expiry timestamps; expiry is informational and nothing refreshes silently. Model capabilities stay `null` when not declared and are never inferred; `AiCatalogModel.userEntered` creates a clearly labelled manual entry with unknown capabilities for providers without discovery or unlisted models. Per-provider state bounds user-entered models (100), favorites (500) and recently used IDs (50), and `query` supports trimmed case-insensitive model ID/display-name search, capability filtering that excludes unknown/user-entered capabilities, and favorites-then-recent-then-ID ordering. `FileAiModelCatalogStore` keeps versioned `catalog.json` under app-private `files/ai-model-catalog` with synced temp-file atomic writes, a 2 MiB bound and fail-closed empty state for corrupt or unsupported files; it stores no credentials or document content. No network client, provider-specific endpoint parsing, concrete adapter, health/status check, key selection/default, global defaults/task overrides, usage guardrail, request preview, retry policy or AI UI exists yet; nothing calls the service, so AI remains absent from the working app. Host-JVM tests passed 20/20 (ADR-0051).

## Implementation status (P5.4)
Multiple keys per provider are managed through the existing `domain.ai.ApiKeyVault` contract and `data.ai.FileApiKeyVault`. Each non-secret `ApiKeyCredential` carries `selectedAsDefault` and at most one credential per provider can be selected; no key is selected automatically. `selectDefault(credentialId)` marks the key and clears the previous default for the same provider in one atomic index write, `clearDefault(providerId)` unselects that provider's default, and both are no-op successes when the requested state already holds, without changing credential timestamps. `rename(credentialId, userLabel)` trims and validates the label and advances `updatedAtEpochMillis` without reading, decrypting or re-sealing the secret and without changing creation time, the default flag or any other provider's keys. Deleting a default leaves the provider without a default and promotes nothing; updating a credential keeps its default flag only while it stays with the same provider, and a new key starts unselected. The index is version 2, still reads version 1 files (decoded with no defaults) and rewrites them on the next change; duplicate defaults per provider, duplicate ids or invalid fields fail closed. `lastTestedAt` and health status (`unknown`/`valid`/`invalid`/`rate-limited`/`unavailable`) are still not stored: P5.6 adds them when a real lightweight test exists. No network client, provider adapter, health check, global defaults/task overrides, usage guardrail, request preview, retry policy or AI UI exists yet; nothing calls the vault from a UI or feature, so AI remains absent from the working app. Host-JVM tests passed 43/43 (ADR-0052).

## Implementation status (P5.6)
The vault now stores explicit, non-inferred health metadata: `UNKNOWN`, `VALID`, `INVALID`, `RATE_LIMITED` or `UNAVAILABLE`, plus a nullable `lastTestedAtEpochMillis`. `updateHealth(...)` records a caller-provided test outcome atomically in the version 3 index; it does not decrypt or reveal the secret, perform network I/O or run a provider probe. `UNKNOWN` requires no timestamp and clears prior test state; every real status requires a non-negative timestamp. Repeated state is a no-op, renaming preserves health, replacing a credential resets stale health to unknown, corrupt/unsupported indexes fail closed, and write failures preserve previous state. Legacy v1/v2 indexes remain readable. No concrete health client, usage guardrail, request preview, UI or AI feature is implemented yet.

## Implementation status (P5.7)
Usage guardrails and request preview are implemented as a Compose-free `domain.ai` layer and an app-private `data.ai.FileAiUsageGuardrailStore`. `AiContentScope` describes selected text, selected element, current page, excerpts, full document, image or vision content using only counts, image byte sizes and bounded sorted page numbers; `AiScopeSummary`/`AiRequestPreview` format deterministic privacy-safe summaries that never contain document text, prompt text, image bytes or secrets. `AiContextEstimator` provides only a labeled character-based heuristic (`ceil(characters / 4)`); image-only content yields `AiContextEstimate.Unknown` and image tokens are explicitly unestimated. `AiContextLimit` is caller-supplied `Known` or `Unknown`; `AiContextPreflight` returns `WithinLimit`, `ExceedsLimit` or explicit `NotChecked` reasons instead of assuming an unknown limit fits. `AiRequestPreviewBuilder` rejects empty/duplicate/oversized scopes and output requests above the configured maximum with typed failures. `AiUsageGuardrailSettings` bounds maximum output tokens (1..100,000; default 2,048) and optional session/daily request budgets (1..10,000 each, `null` means unset); `AiBudgetGuard` validates and consumes counters with day rollover. `AiUsageGuardrailService` evaluates deterministically (output limit, context limit, budget, then confirmations), returns typed `Approved`/`ConfirmationRequired`/`Rejected` decisions, consumes budget only for approved requests, fails closed on unreadable settings and propagates cancellation. Confirmation is required for full-document scope, image/vision content, large context (`>= 32,000` estimated tokens or `>= 128,000` characters) and large output (`> 8,000` tokens); thresholds are policy constants, not provider claims. `AiUsageReporting.fromProvider` returns `AiTokenUsage.Unknown` when the provider reports no counts and preserves partial counts without estimating or calculating cost. `FileAiUsageGuardrailStore` keeps versioned `guardrails.json` under app-private `files/ai-usage-guardrails/` with a 16 KiB bound, synced temp-file atomic writes, unknown-field tolerance and fail-closed decode for corrupt/unsupported/invalid/oversized files; it stores no credentials, secrets or document content. No network client, concrete provider adapter, endpoint parsing, health probe, AI settings UI, Compose UI, Room/IR schema change, cloud dependency, full-document automatic sending, silent provider/model switching, retry policy or cost calculation is implemented; preview/guardrail data is not yet wired to UI.10 or provider calls. Host-JVM tests passed 25/25 (ADR-0055).

## Implementation status (P5.8)
Writing and translation tools are implemented as a Compose-free `domain.ai` layer over the existing routing, vault, request-preview, guardrail and provider-adapter contracts. `AiWritingTool` maps `REWRITE`, `GRAMMAR` and `TRANSLATION` to the matching `AiTaskKind`. Requests cover selected text only: `AiWritingToolRequest.Rewrite(sourceText, tone)` (tones `PRESERVE`, `FORMAL`, `CASUAL`, `CONCISE`, `CLEARER`), `Grammar(sourceText)` and `Translation(sourceText, targetLanguage, sourceLanguage?)` with bounded trimmed `AiLanguageLabel` values. Source text is preserved verbatim after non-blank/200,000-character validation, language labels are at most 50 characters without control characters, and request `toString` implementations never include document text. `AiWritingToolService.preview(request)` resolves the exact route (task override first, then global default), reads guardrail settings and returns the metadata-only `SELECTED_TEXT` preview (provider, model, credential id/label, prompt/scope character counts, unknown provider context limit, configured maximum output tokens and policy confirmation reasons) without revealing a credential, consuming budget or calling a provider. `execute(request, counters, currentEpochDay, confirmedReasons)` returns typed `NotConfigured`, `Failed`, `ConfirmationRequired` or `Rejected` outcomes before any credential reveal, budget consumption or provider call; only an approved decision looks up the exact registered adapter, reveals the exact credential, verifies provider ownership, consumes one request and makes one `AiProviderAdapter.generate` call with deterministic system instructions (rewrite/grammar/translate) and the selected text as the user message. There is no retry, streaming, fallback or silent provider/model substitution. `Completed` returns the suggestion verbatim for user review (never applied automatically), the actual responding provider/model with `routeMatched`, finish reason, provider-reported or `Unknown` usage and updated counters; `ProviderFailed`/`Unsupported` also return updated counters because an approved attempt was consumed; pre-call failures leave counters unchanged and use fixed credential-failure messages. Cancellation propagates. No network client, concrete provider, streaming/chat UI, Compose UI, persistence, Room/IR schema change, cloud dependency, retry policy, cost calculation, full-document sending, Q&A, figure/table/chart assistance or document edit application is implemented. Host-JVM tests passed 17/17 (ADR-0056).
