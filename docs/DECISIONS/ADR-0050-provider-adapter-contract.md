# ADR-0050: Provider adapter contract (P5.2)

- Status: Accepted
- Date: 2026-12-18
- Related: ADR-0001, ADR-0049, `docs/specs/AI_BYOK.md`, `docs/SECURITY_PRIVACY.md`, `docs/ARCHITECTURE.md`

## Context

Phase 5 is optional BYOK AI, and AI setup must never be required for import,
extraction, editing or export. P5.1 supplies the encrypted credential store.
P5.2 defines the provider-neutral boundary between future AI features and
concrete provider clients: capability-based routing with explicit user choice,
no silent switching, bounded request content, typed results/errors and no
hard-coded model catalog. Dynamic model discovery (P5.3), multiple-key
selection (P5.4), global defaults and task overrides (P5.5), health diagnostics
(P5.6), usage guardrails and request preview (P5.7) and AI features/UI
(P5.8-P5.10, UI.10) remain later tasks. No network client, concrete provider
adapter, dependency, schema or UI belongs in P5.2.

## Decision

1. **Capability model and explicit routing.** `domain.ai.AiCapability` defines
   `TEXT`, `VISION`, `STRUCTURED_OUTPUT` and `STREAMING`. Every generation
   adapter must advertise `TEXT`. `AiGenerationRequest.requiredCapabilities()`
   derives `TEXT`, plus `VISION` when any image part is present and
   `STRUCTURED_OUTPUT` for a JSON-schema response format; `STREAMING` is added
   only by a streaming call. `missingCapabilities` and
   `missingStreamingCapabilities` helpers report unsupported requirements.
   Callers supply the exact provider, model and credential; adapters must not
   substitute another provider or model, and the registry never falls back to a
   different provider.

2. **Bounded provider-neutral request content.** `AiModelId` accepts 1-200
   printable ASCII characters without spaces and is never trimmed, so a
   user-entered identifier is used exactly as given. Messages use `SYSTEM`,
   `USER` and `ASSISTANT` roles and at least one part. Text parts are non-empty
   and at most 4,000,000 characters. Image parts allow only PNG, JPEG, WebP or
   GIF, are non-empty and at most 16 MiB, copy bytes on construction and on
   `copyBytes()`, and report only MIME type and size in `toString`. A request
   allows 1-512 messages, at most 8,000,000 total text characters and 32 MiB
   total image bytes. `maxOutputTokens` is 1-100,000, optional `temperature`
   is finite and 0.0-2.0, and `timeoutMillis` is 1,000-600,000 ms (default
   60,000). `AiResponseFormat` is plain text or `JsonSchema` with a bounded
   schema name, a 64 KiB maximum and a schema that must parse as a JSON object;
   the schema text is kept verbatim.

3. **Credential reference at call time with redaction.** `AiProviderAuth`
   carries the credential id, provider id and an `ApiKeySecret` obtained from
   the vault for that call. It is never persisted by the adapter contract and
   its `toString()` (and therefore `AiGenerationRequest.toString()`) is
   redacted as `secret=***`. Error messages are bounded to 300 control-free
   characters and must never contain secrets.

4. **Typed responses, usage, errors and streams.** `AiGenerationResponse`
   reports the answering provider and model, verbatim bounded text (at most
   4,000,000 characters), a finish reason (`STOP`, `LENGTH`, `CONTENT_FILTER`,
   `OTHER`) and token usage. `AiTokenUsage` is explicitly `Unknown` or
   `Reported` with optional non-negative input/output counts; `totalTokens` is
   computed only when both are present. A different actual model is shown in
   the response rather than hidden. `AiGenerationResult` is `Success`,
   `Unsupported(missingCapabilities)` or `Failure(AiProviderError)`;
   `AiProviderErrorKind` separates invalid request, capability, authentication,
   rate limit, quota, model availability, context limit, content filter,
   network, timeout, outage, invalid response and unknown. Cancellation is not
   a failure kind: adapters propagate `CancellationException`; an elapsed
   timeout maps to `TIMEOUT`. `AiStreamEvent` is `TextDelta`, then exactly one
   terminal `Completed`, `Failed` or `Unsupported`.

5. **Replaceable adapter interface and immutable registry.**
   `AiProviderAdapter` exposes `descriptor`, `suspend generate` and `stream`.
   `AiProviderRegistry` takes an iterable of adapters, rejects duplicate
   provider ids, resolves only the exact requested provider id, returns
   descriptors sorted by id and answers capability queries without
   considering other providers. An empty registry is valid. No provider,
   display name, endpoint or model list is built in.

6. **Tests use fake adapters only.** Host-JVM `AiProviderModelsTest` (11) and
   `AiProviderRegistryTest` (6) cover model/descriptor validation, message and
   image bounds and byte copies, parameter/timeout/content limits, derived
   capabilities and missing-capability helpers, JSON-schema validation,
   auth/request redaction, token usage, error bounds, response/result/stream
   invariants, exact registry lookup with no fallback, duplicate rejection,
   capability queries, fake adapter success/unsupported/failure/stream
   passthrough and coroutine cancellation propagation. No network or device
   test is needed because no transport exists.

7. **Out of scope.** No network client, concrete provider adapter, HTTP/SSE
   handling, base-URL configuration, built-in model catalog, discovery,
   health check, key selection/default, usage guardrail, request preview,
   retry policy, UI, dependency, Room schema or IR schema change. Nothing calls
   the contract yet, so AI remains absent from the working app.

## Consequences

- Later Phase 5 tasks and AI features can share one provider-neutral request,
  result and capability contract without coupling UI or document code to a
  provider SDK.
- Capability checks, usage and errors are contract-level only until a real
  adapter exists; real provider behavior, TLS/transport policy, streaming and
  JSON-schema compliance remain unverified.
- Endpoint configuration (including custom OpenAI-compatible base URLs) and
  provider-specific authentication formats are deliberately deferred until the
  first concrete adapter task, where network security can be decided with the
  transport.
- Request-size limits are contract bounds, not the user-facing usage policy;
  context preflight, budgets, confirmation and redacted request history belong
  to P5.7.
