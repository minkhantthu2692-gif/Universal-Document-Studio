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

## Implementation status (P0.9)
No AI client, provider adapter, model catalog, key vault or usage guardrail exists yet; AI is entirely unimplemented and optional. Phase 5 owns this specification.
