# ADR-0052: Multiple keys per provider with per-provider default selection (P5.4)

- Status: Accepted
- Date: 2026-12-18
- Related: ADR-0049, ADR-0050, ADR-0051, `docs/specs/AI_BYOK.md`, `docs/SECURITY_PRIVACY.md`, `docs/ARCHITECTURE.md`

## Context

Phase 5 is optional BYOK AI, and AI setup must never be required for import,
extraction, editing or export. P5.1 already stores several independent
credential records per provider in the encrypted vault, but each record only
carried id, provider, label and timestamps. `docs/specs/AI_BYOK.md` requires
multiple keys per provider with user labels and an active/default selection;
the baseline also requires the app never to switch provider or model silently
and never to log or persist plaintext keys. Health status and last-tested time
(P5.6), global defaults and task overrides (P5.5), usage guardrails (P5.7),
health checks, network code and AI UI (UI.10) are later tasks.

## Decision

1. **Default selection is credential metadata.** `ApiKeyCredential` gains
   `selectedAsDefault: Boolean = false`. At most one credential per provider
   may be selected, and no credential is selected automatically. The vault
   contract (`ApiKeyVault`) adds `selectDefault(credentialId)`,
   `clearDefault(providerId)` and `rename(credentialId, userLabel)` with typed
   outcomes (`ApiKeyDefaultResult`: `Updated`, `NotFound`, `Failed`;
   `ApiKeyRenameResult`: `Renamed`, `InvalidLabel`, `NotFound`, `Failed`).
   Selection and renaming never read, decrypt, replace or re-seal a secret.

2. **Atomic, non-silent selection.** `FileApiKeyVault.selectDefault` marks the
   credential selected and clears any previous default for the same provider in
   one atomic index write; other providers are unchanged. `clearDefault`
   unselects only that provider's default. Selecting the current default,
   clearing an absent default, or renaming to the current label is a successful
   no-op with no file write. Neither selection nor clearing modifies credential
   timestamps. Deleting the default credential leaves the provider without a
   default and never promotes another key; saving an updated credential keeps
   its default flag only while it stays with the same provider, and a new
   credential starts unselected.

3. **Label rename without the secret.** `rename` trims and validates the label
   with the existing printable 1-80 character rule, preserves creation time,
   secret blob and default flag, and moves `updatedAtEpochMillis` forward to
   the current clock (never backwards). Invalid labels are rejected before any
   storage access; a negative clock fails with `STORAGE_FAILURE`; a corrupt
   index fails closed for selection, clearing and rename without modifying any
   stored file. Write failures return typed `Failed(STORAGE_FAILURE, ...)`
   results and keep the previous in-memory and on-disk state.

4. **Version 2 index with version 1 read compatibility.** `ApiKeyVaultCodec`
   writes `"version": 2` and stores `selectedAsDefault` on each record. It also
   accepts version 1 indexes from P5.1, where the missing field decodes as
   `false`, and rewrites them as version 2 on the next change. Decoding fails
   closed (returns `null`) for blank, malformed, missing-version, unknown-
   version, duplicate-id, invalid-field, unsafe-blob-name or
   more-than-one-default-per-provider data, so a corrupt index still blocks
   writes instead of losing credentials. Unknown fields stay tolerated.

5. **Still no health status.** `lastTestedAt` and health status
   (`unknown`/`valid`/`invalid`/`rate-limited`/`unavailable`) are not added as
   placeholder fields; P5.6 adds them when a real lightweight test produces
   them.

6. **Tests and out of scope.** Host-JVM tests (`ApiKeyVaultModelsTest` 7,
   `ApiKeyVaultCodecTest` 7, `FileApiKeyVaultTest` 29) cover default metadata,
   v1/v2 codec behavior, duplicate-default rejection, single-default-per-
   provider selection and switching, no-op selection/clearing, provider
   isolation, restart persistence, rename semantics and failure cases, delete
   without promotion, provider-change default clearing, corrupt-index
   fail-closed behavior, write failure retention and v1 upgrade. No health
   check, network client, concrete provider adapter, global defaults/task
   overrides, usage guardrail, request preview, retry policy, UI, dependency,
   Room or Document IR schema change. Nothing calls the vault from a UI or
   feature, so AI remains absent from the working app.

## Consequences

- Later Phase 5 tasks and UI.10 can present a provider's keys, let the user
  label, rename, select or clear the provider default, and resolve the chosen
  credential explicitly without a hidden fallback.
- Selection is scoped per provider only; global default provider/model/
  credential resolution and task overrides remain P5.5.
- Existing version 1 vault files remain readable; devices with a corrupt or
  unsupported index still fail closed for every mutation until storage is
  repaired.
