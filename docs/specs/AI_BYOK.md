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
